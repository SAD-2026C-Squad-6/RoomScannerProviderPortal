package shrinejar.roomscanner_accountservice.account;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.dto.ProfileResponse;
import shrinejar.roomscanner_accountservice.account.dto.UpdateProfileRequest;
import shrinejar.roomscanner_accountservice.account.helper.ShardRouter;
import shrinejar.roomscanner_accountservice.account.lib.CloudinaryClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.LoginAccount;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;

@Service
class AccountService implements AccountExternalApi, AccountInternalApi {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountDirectoryRepository accountDirectoryRepository;
    private final AccountRepository accountRepository;
    private final AccountRouteCache accountRouteCache;
    private final CloudinaryClient cloudinaryClient;
    private final PasswordEncoder passwordEncoder;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    AccountService(
        AccountDirectoryRepository accountDirectoryRepository,
        AccountRepository accountRepository,
        AccountRouteCache accountRouteCache,
        CloudinaryClient cloudinaryClient,
        PasswordEncoder passwordEncoder,
        @Qualifier("accountDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers
    ) {
        this.accountDirectoryRepository = accountDirectoryRepository;
        this.accountRepository = accountRepository;
        this.accountRouteCache = accountRouteCache;
        this.cloudinaryClient = cloudinaryClient;
        this.passwordEncoder = passwordEncoder;
        this.shardTransactionManagers = shardTransactionManagers;
    }

    @Override
    public void checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber, String googleSubject) {
        throwIfTaken(accountDirectoryRepository.checkIdentifierUsage(email, phoneDialCode, phoneNumber, googleSubject));
    }

    @Override
    public Optional<LoginAccount> findLoginAccountByGoogleSubject(String googleSubject) {
        // Ask the directory itself, not the cache, so the answer is the latest
        Optional<AccountDirectoryEntryModel> entry = accountDirectoryRepository.findByGoogleSubject(googleSubject);
        if (entry.isEmpty()) {
            return Optional.empty();
        }

        // Read the account from its shard
        Optional<LoginAccount> account = toLoginAccount(readAccount(Optional.of(new AccountRoute(entry.get().id(), entry.get().shardId()))));
        if (account.isEmpty()) {
            return Optional.empty();
        }

        // Keep the route for the lookups that follow. Only a real account is cached, never a directory row without one
        try {
            accountRouteCache.save(entry.get());
        } catch (DataAccessException e) {
            log.warn("Redis is unavailable, so the route of account {} was not cached: {}", entry.get().id(), e.getMessage());
        }

        return account;
    }

    @Override
    public Optional<LoginAccount> findLoginAccountByEmail(String email) {
        return toLoginAccount(findAccountByEmail(email));
    }

    @Override
    public Optional<LoginAccount> findLoginAccountByPhone(String phoneDialCode, String phoneNumber) {
        return toLoginAccount(findAccountByPhone(phoneDialCode, phoneNumber));
    }

    @Override
    public Optional<LoginAccount> findLoginAccountById(UUID accountId) {
        return toLoginAccount(findAccountById(accountId));
    }

    @Override
    public UUID createAccount(NewAccountRequest request) {
        // Convert the request into an account model and assign a UUID
        AccountModel account = generateAccountModel(request);

        // Compute destination shard
        short shard = ShardRouter.getDestinationShard(account.country());

        // Claim the email and phone number in the directory
        throwIfTaken(
            accountDirectoryRepository.insert(
                new AccountDirectoryEntryModel(
                    account.id(),
                    account.email(),
                    account.phoneDialCode(),
                    account.phoneNumber(),
                    shard,
                    request.googleSubject())));

        // Insert account into the destination shard
        try {
            accountRepository.insert(shard, account);
        } catch (RuntimeException e) {
            // Shard insert failed, try to remove the directory entry
            try {
                accountDirectoryRepository.delete(account.id());
            } catch (RuntimeException cleanupFailure) {
                // The directory now holds an orphan entry that blocks this email/phone number
                log.error("Could not remove directory entry {} after a failed shard insert", account.id(), cleanupFailure);
            }

            // Rethrow the exception so the global handler turns it into a response
            throw e;
        }

        return account.id();
    }

    @Override
    public boolean activateAccount(UUID accountId) {
        Optional<AccountRoute> route = findRouteById(accountId);
        if (route.isEmpty()) {
            return false;
        }
        if (accountRepository.updateEmailVerified(route.get().shardId(), accountId)) {
            return true;
        }

        // The account may have moved since the route was cached
        Optional<AccountRoute> latestRoute = remember(accountDirectoryRepository.findById(accountId));
        return latestRoute.isPresent() && accountRepository.updateEmailVerified(latestRoute.get().shardId(), accountId);
    }

    @Override
    public ProfileResponse getProfile(UUID accountId) {
        Optional<AccountModel> account = findAccountById(accountId);
        if (account.isEmpty()) {
            throw accountGone();
        }
        return buildProfileResponse(account.get());
    }

    @Override
    public ProfileResponse updateProfile(UUID accountId, UpdateProfileRequest request) {
        // The version is needed to notice an edit made in between
        if (request.version() == null) {
            throw FieldErrorsException.invalid(List.of(new FieldError("version", "REQUIRED", "Required")));
        }

        // Ask the directory itself, not the cache, so the shard and the phone number are the latest
        AccountDirectoryEntryModel entry = findEntryToEdit(accountId);
        AccountModel current = findAccountToEdit(entry);

        // The profile was changed after the provider loaded it
        if (current.version() != request.version()) {
            throw FieldErrorsException.outdated();
        }

        // Put the changes on top of the stored account. Nothing changed means nothing to save
        AccountModel updated = applyChanges(current, request);
        if (updated.equals(current)) {
            return buildProfileResponse(current);
        }

        // Validate the result with the same rules as registration
        validate(updated);

        // The country decides the shard, so changing it can mean moving the account
        short destination = ShardRouter.getDestinationShard(updated.country());
        if (destination == entry.shardId()) {
            saveProfile(entry, updated);
        } else {
            moveProfile(entry, updated, destination);
        }

        // Saving raised the version by one
        return buildProfileResponse(updated.withNextVersion());
    }

    @Override
    public ProfileResponse updateLogo(UUID accountId, byte[] image) {
        // Validate the file
        if (image.length == 0) {
            throw FieldErrorsException.invalid(List.of(new FieldError("file", "REQUIRED", "Required")));
        }
        if (!isJpegOrPng(image)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "The logo must be a JPEG or PNG image");
        }

        // Upload first: it is slow, and the account should be read right before it is saved
        String newKey = cloudinaryClient.uploadLogo(image);

        // Save the new key
        AccountDirectoryEntryModel entry = findEntryToEdit(accountId);
        AccountModel current = findAccountToEdit(entry);
        if (!accountRepository.updateLogo(entry.shardId(), accountId, current.version(), newKey)) {
            deleteUnusedLogo(newKey);
            throw FieldErrorsException.outdated();
        }

        // The profile already has the new logo, so the old one is no longer used
        if (current.logoStorageKey() != null) {
            deleteUnusedLogo(current.logoStorageKey());
        }

        return buildProfileResponse(current.withLogo(newKey).withNextVersion());
    }

    // The first bytes tell the real type. The file name and the content type can say anything
    private boolean isJpegOrPng(byte[] image) {
        String start = HexFormat.of().formatHex(image, 0, Math.min(image.length, 8));
        return start.startsWith("ffd8ff") || start.equals("89504e470d0a1a0a");
    }

    // An image that stays behind is harmless, so a failure is only logged
    private void deleteUnusedLogo(String storageKey) {
        try {
            cloudinaryClient.deleteLogo(storageKey);
        } catch (RuntimeException e) {
            log.warn("Could not delete the unused logo {}: {}", storageKey, e.toString());
        }
    }

    private AccountDirectoryEntryModel findEntryToEdit(UUID accountId) {
        Optional<AccountDirectoryEntryModel> entry = accountDirectoryRepository.findById(accountId);
        if (entry.isEmpty()) {
            throw accountGone();
        }
        return entry.get();
    }

    private AccountModel findAccountToEdit(AccountDirectoryEntryModel entry) {
        Optional<AccountModel> account = readAccount(Optional.of(new AccountRoute(entry.id(), entry.shardId())));
        if (account.isEmpty()) {
            // Another edit moved the account right after the directory was read
            throw FieldErrorsException.outdated();
        }
        return account.get();
    }

    // The phone number is stored in the directory and in the shard, so both are changed or neither
    private void saveProfile(AccountDirectoryEntryModel entry, AccountModel updated) {
        boolean phoneChanged = !updated.phoneDialCode().equals(entry.phoneDialCode())
            || !updated.phoneNumber().equals(entry.phoneNumber());

        // Claim the new phone number in the directory
        if (phoneChanged) {
            claimPhone(entry, updated);
        }

        boolean saved = false;
        try {
            // The old number must stop working for login, so the edit fails when Redis cannot be reached
            if (phoneChanged) {
                accountRouteCache.deletePhone(entry.phoneDialCode(), entry.phoneNumber());
            }
            saved = accountRepository.updateProfile(entry.shardId(), updated);
        } finally {
            if (!saved && phoneChanged) {
                releasePhone(entry, updated);
            }
        }

        // Another edit was saved between the version check and this one
        if (!saved) {
            throw FieldErrorsException.outdated();
        }
    }

    private void claimPhone(AccountDirectoryEntryModel entry, AccountModel updated) {
        boolean claimed;
        try {
            claimed = accountDirectoryRepository.updatePhone(entry.id(),
                entry.phoneDialCode(), entry.phoneNumber(), updated.phoneDialCode(), updated.phoneNumber());
        } catch (DuplicateKeyException e) {
            throw FieldErrorsException.conflict(List.of(
                new FieldError("phoneNumber", "OCCUPIED", "Phone number has already been registered")));
        }

        // Another edit changed the phone number first
        if (!claimed) {
            throw FieldErrorsException.outdated();
        }
    }

    // Gives the old number back after a failed save
    private void releasePhone(AccountDirectoryEntryModel entry, AccountModel updated) {
        try {
            accountDirectoryRepository.updatePhone(entry.id(),
                updated.phoneDialCode(), updated.phoneNumber(), entry.phoneDialCode(), entry.phoneNumber());
        } catch (RuntimeException e) {
            log.error("Could not restore the phone number of account {} in the directory", entry.id(), e);
        }
    }

    // Saves the edited account in another shard. The directory decides where the account lives, so the move happens
    // when the directory is updated. A crash before that leaves the account in the old shard, and after that in the new one
    private void moveProfile(AccountDirectoryEntryModel entry, AccountModel updated, short destination) {
        short source = entry.shardId();
        PlatformTransactionManager sourceManager = shardTransactionManagers.get(source);
        TransactionStatus sourceTransaction = sourceManager.getTransaction(new DefaultTransactionDefinition());

        boolean moved = false;
        try {
            // Other edits of this account now wait. Until the commit, logins still see the old row
            if (!accountRepository.delete(source, updated.id(), updated.version())) {
                throw FieldErrorsException.outdated();
            }

            // Nobody else can move the account now, so check that it was not moved just before
            Optional<AccountDirectoryEntryModel> latest = accountDirectoryRepository.findById(entry.id());
            if (latest.isEmpty() || !latest.get().equals(entry)) {
                throw FieldErrorsException.outdated();
            }

            // Copy the account, replacing what an unfinished move may have left there
            accountRepository.deleteLeftover(destination, updated.id());
            accountRepository.insert(destination, updated.withNextVersion());

            // From here on the account lives in the new shard
            switchShard(entry, updated, destination);
            moved = true;
        } finally {
            if (!moved) {
                rollBack(sourceManager, sourceTransaction, entry.id());
            }
        }

        // The account has moved, so a failure below must not fail the edit
        try {
            sourceManager.commit(sourceTransaction);
        } catch (RuntimeException e) {
            log.error("Account {} moved to shard {}, but its old row may still be in shard {}", entry.id(), destination, source, e);
        }
        try {
            accountRouteCache.delete(entry);
        } catch (DataAccessException e) {
            log.warn("Redis is unavailable, so the old route of account {} was not removed: {}", entry.id(), e.getMessage());
        }
    }

    // When the update times out, it may still have gone through. The copy is then kept, because it may be the one in use
    private void switchShard(AccountDirectoryEntryModel entry, AccountModel updated, short destination) {
        boolean switched;
        try {
            switched = accountDirectoryRepository.updateShard(entry, updated.phoneDialCode(), updated.phoneNumber(), destination);
        } catch (DuplicateKeyException e) {
            accountRepository.deleteLeftover(destination, entry.id());
            throw FieldErrorsException.conflict(List.of(
                new FieldError("phoneNumber", "OCCUPIED", "Phone number has already been registered")));
        }

        // Another edit changed the phone number first
        if (!switched) {
            accountRepository.deleteLeftover(destination, entry.id());
            throw FieldErrorsException.outdated();
        }
    }

    // The database also undoes the transaction itself when the connection is lost
    private void rollBack(PlatformTransactionManager manager, TransactionStatus transaction, UUID accountId) {
        try {
            manager.rollback(transaction);
        } catch (RuntimeException e) {
            log.error("Could not roll back the move of account {}", accountId, e);
        }
    }

    // A field that was not sent keeps its stored value
    private AccountModel applyChanges(AccountModel current, UpdateProfileRequest request) {
        String dialCode = request.phoneDialCode() == null ? current.phoneDialCode() : request.phoneDialCode().trim();
        String phoneNumber = request.phoneNumber() == null ? current.phoneNumber() : request.phoneNumber().trim();

        return new AccountModel(
            current.id(),
            current.email(),
            dialCode,
            FieldFormatToolset.normalizePhoneNumber(dialCode, phoneNumber),
            request.country() == null ? current.country() : FieldFormatToolset.upper(request.country().trim()),
            request.companyName() == null ? current.companyName() : request.companyName().trim(),
            request.address() == null ? current.address() : request.address().trim(),
            current.passwordHash(),
            current.authProvider(),
            current.role(),
            current.emailVerified(),
            request.providerType() == null ? current.providerType() : request.providerType(),
            current.logoStorageKey(),
            current.pmsSubscription(),
            current.version());
    }

    private void validate(AccountModel account) {
        List<FieldError> errors = new ArrayList<>();
        FieldFormatToolset.validateProfile(account.phoneDialCode(), account.phoneNumber(), account.country(),
            account.companyName(), account.address(), errors);
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }
    }

    private ResponseStatusException accountGone() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This account no longer exists");
    }

    // ---------- shard routing: the cache first, then the directory ----------

    Optional<AccountRoute> findRouteByEmail(String email) {
        Optional<AccountRoute> cached = accountRouteCache.findByEmail(email);
        if (cached.isPresent()) {
            return cached;
        }
        return remember(accountDirectoryRepository.findByEmail(email));
    }

    Optional<AccountRoute> findRouteByPhone(String dialCode, String phoneNumber) {
        Optional<AccountRoute> cached = accountRouteCache.findByPhone(dialCode, phoneNumber);
        if (cached.isPresent()) {
            return cached;
        }
        return remember(accountDirectoryRepository.findByPhone(dialCode, phoneNumber));
    }

    Optional<AccountRoute> findRouteById(UUID accountId) {
        Optional<AccountRoute> cached = accountRouteCache.findById(accountId);
        if (cached.isPresent()) {
            return cached;
        }
        return remember(accountDirectoryRepository.findById(accountId));
    }

    // Caches what the directory answered, so the next lookup by any of the three identifiers is a hit
    private Optional<AccountRoute> remember(Optional<AccountDirectoryEntryModel> entry) {
        if (entry.isEmpty()) {
            return Optional.empty();
        }

        // Caching only speeds up the next lookup, so a Redis failure is logged and the lookup carries on
        try {
            accountRouteCache.save(entry.get());
        } catch (DataAccessException e) {
            // Only the account id is logged, never the email or the phone number
            log.warn("Redis is unavailable, so the route of account {} was not cached: {}", entry.get().id(), e.getMessage());
        }

        return Optional.of(new AccountRoute(entry.get().id(), entry.get().shardId()));
    }

    private Optional<AccountModel> findAccountByEmail(String email) {
        Optional<AccountRoute> route = findRouteByEmail(email);
        Optional<AccountModel> account = readAccount(route);

        // The account may have moved since the route was cached
        if (route.isPresent() && account.isEmpty()) {
            account = readAccount(remember(accountDirectoryRepository.findByEmail(email)));
        }
        return account;
    }

    private Optional<AccountModel> findAccountByPhone(String dialCode, String phoneNumber) {
        Optional<AccountRoute> route = findRouteByPhone(dialCode, phoneNumber);
        Optional<AccountModel> account = readAccount(route);

        // The account may have moved since the route was cached
        if (route.isPresent() && account.isEmpty()) {
            account = readAccount(remember(accountDirectoryRepository.findByPhone(dialCode, phoneNumber)));
        }
        return account;
    }

    private Optional<AccountModel> findAccountById(UUID accountId) {
        Optional<AccountRoute> route = findRouteById(accountId);
        Optional<AccountModel> account = readAccount(route);

        // The account may have moved since the route was cached
        if (route.isPresent() && account.isEmpty()) {
            account = readAccount(remember(accountDirectoryRepository.findById(accountId)));
        }
        return account;
    }

    // Reads the account from the one shard the route points to
    private Optional<AccountModel> readAccount(Optional<AccountRoute> route) {
        if (route.isEmpty()) {
            return Optional.empty();
        }

        Optional<AccountModel> account = accountRepository.findById(route.get().shardId(), route.get().accountId());
        if (account.isEmpty()) {
            // An old cached route, or the directory knows an account that its shard does not hold
            log.warn("The route of account {} points to shard {}, which does not hold it", route.get().accountId(), route.get().shardId());
        }

        return account;
    }

    private Optional<LoginAccount> toLoginAccount(Optional<AccountModel> account) {
        if (account.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(buildLoginAccount(account.get()));
    }

    private LoginAccount buildLoginAccount(AccountModel account) {
        return new LoginAccount(
            account.id(),
            account.email(),
            account.passwordHash(),
            account.authProvider(),
            account.emailVerified());
    }

    private ProfileResponse buildProfileResponse(AccountModel account) {
        return new ProfileResponse(
            account.id(),
            account.email(),
            account.phoneDialCode(),
            account.phoneNumber(),
            account.country(),
            account.companyName(),
            account.address(),
            account.providerType(),
            cloudinaryClient.buildLogoUrl(account.logoStorageKey()),
            account.authProvider(),
            account.version());
    }

    // Throws a 409 that lists the identifiers another account already has
    private void throwIfTaken(AccountIdentifierUsage usage) {
        List<FieldError> errors = new ArrayList<>();

        // For a known Google account, "sign in instead" is more useful than "email taken"
        if (usage.googleSubjectTaken()) {
            errors.add(new FieldError("email", "OCCUPIED", "You already have an account. Sign in with Google instead"));
        } else if (usage.emailTaken()) {
            errors.add(new FieldError("email", "OCCUPIED", "Email has already been registered"));
        }
        if (usage.phoneTaken()) {
            errors.add(new FieldError("phoneNumber", "OCCUPIED", "Phone number has already been registered"));
        }

        if (!errors.isEmpty()) {
            throw FieldErrorsException.conflict(errors);
        }
    }

    private AccountModel generateAccountModel(NewAccountRequest request) {
        return new AccountModel(
            UUID.randomUUID(),
            request.email(),
            request.phoneDialCode(),
            request.phoneNumber(),
            request.country(),
            request.companyName(),
            request.address(),
            request.password() == null ? null : passwordEncoder.encode(request.password()),
            request.authProvider(),
            request.role(),
            request.emailVerified(),
            null,   // provider type: set later on the profile page
            null,   // logo: uploaded later
            PmsSubscriptionModel.NONE,
            1);
    }
}
