package shrinejar.roomscanner_accountservice.account;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.dto.ProfileResponse;
import shrinejar.roomscanner_accountservice.account.dto.UpdateProfileRequest;
import shrinejar.roomscanner_accountservice.account.helper.ShardRouter;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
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
    private final PasswordEncoder passwordEncoder;

    AccountService(
        AccountDirectoryRepository accountDirectoryRepository,
        AccountRepository accountRepository,
        AccountRouteCache accountRouteCache,
        PasswordEncoder passwordEncoder
    ) {
        this.accountDirectoryRepository = accountDirectoryRepository;
        this.accountRepository = accountRepository;
        this.accountRouteCache = accountRouteCache;
        this.passwordEncoder = passwordEncoder;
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
        Optional<LoginAccount> account = readLoginAccount(Optional.of(new AccountRoute(entry.get().id(), entry.get().shardId())));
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
        return readLoginAccount(findRouteByEmail(email));
    }

    @Override
    public Optional<LoginAccount> findLoginAccountByPhone(String phoneDialCode, String phoneNumber) {
        return readLoginAccount(findRouteByPhone(phoneDialCode, phoneNumber));
    }

    @Override
    public Optional<LoginAccount> findLoginAccountById(UUID accountId) {
        return readLoginAccount(findRouteById(accountId));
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
        return accountRepository.updateEmailVerified(route.get().shardId(), accountId);
    }

    @Override
    public ProfileResponse getProfile(UUID accountId) {
        Optional<AccountModel> account = readAccount(findRouteById(accountId));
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
        Optional<AccountDirectoryEntryModel> entry = accountDirectoryRepository.findById(accountId);
        if (entry.isEmpty()) {
            throw accountGone();
        }
        Optional<AccountRoute> route = Optional.of(new AccountRoute(accountId, entry.get().shardId()));
        Optional<AccountModel> found = readAccount(route);
        if (found.isEmpty()) {
            throw accountGone();
        }
        AccountModel current = found.get();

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

        // Moving to another shard is not built yet (US-0704)
        if (ShardRouter.getDestinationShard(updated.country()) != entry.get().shardId()) {
            throw FieldErrorsException.invalid(List.of(
                new FieldError("country", "NOT_SUPPORTED", "Changing to this country is not supported yet")));
        }

        saveProfile(entry.get(), updated);

        // Read it back, so the answer is what was really saved
        Optional<AccountModel> saved = readAccount(route);
        if (saved.isEmpty()) {
            throw accountGone();
        }
        return buildProfileResponse(saved.get());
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

    // Reads the account from the one shard the route points to
    private Optional<AccountModel> readAccount(Optional<AccountRoute> route) {
        if (route.isEmpty()) {
            return Optional.empty();
        }

        Optional<AccountModel> account = accountRepository.findById(route.get().shardId(), route.get().accountId());
        if (account.isEmpty()) {
            // The directory knows an account that its shard does not hold
            log.warn("Account {} is in the directory but missing from shard {}", route.get().accountId(), route.get().shardId());
        }

        return account;
    }

    private Optional<LoginAccount> readLoginAccount(Optional<AccountRoute> route) {
        Optional<AccountModel> account = readAccount(route);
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
            null,   // logo URL: comes with the logo upload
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
            1);
    }
}
