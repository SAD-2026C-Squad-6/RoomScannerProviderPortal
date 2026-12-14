package shrinejar.roomscanner_accountservice.account;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_accountservice.account.helper.ShardRouter;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;

@Service
class AccountService implements AccountExternalApi {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountDirectoryRepository accountDirectoryRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    AccountService(
        AccountDirectoryRepository accountDirectoryRepository,
        AccountRepository accountRepository,
        PasswordEncoder passwordEncoder
    ) {
        this.accountDirectoryRepository = accountDirectoryRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Map<String, FieldError> checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber, String googleSubject) {
        return takenErrors(accountDirectoryRepository.checkIdentifierUsage(email, phoneDialCode, phoneNumber, googleSubject));
    }

    @Override
    public Map<String, FieldError> createAccount(NewAccountRequest request) {
        // Convert the request into an account model and assign a UUID
        AccountModel account = generateAccountModel(request);

        // Compute destination shard
        short shard = ShardRouter.getDestinationShard(account.country());

        // Claim the email and phone number in the directory
        Map<String, FieldError> errors = takenErrors(
            accountDirectoryRepository.insert(
                new AccountDirectoryEntryModel(
                    account.id(),
                    account.email(),
                    account.phoneDialCode(),
                    account.phoneNumber(),
                    shard,
                    request.googleSubject())));
        if (!errors.isEmpty()) {
            return errors;
        }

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

        return errors;
    }

    private Map<String, FieldError> takenErrors(AccountIdentifierUsage usage) {
        Map<String, FieldError> errors = new LinkedHashMap<>();

        if (usage.emailTaken()) {
            errors.put("email", new FieldError("OCCUPIED", "Email has been registered by another account"));
        }
        if (usage.phoneTaken()) {
            errors.put("phoneNumber", new FieldError("OCCUPIED", "Phone number has been registered by another account"));
        }
        // Checked last, so it replaces the email message with more useful advice
        if (usage.googleSubjectTaken()) {
            errors.put("email", new FieldError("OCCUPIED", "You already have an account. Sign in with Google instead"));
        }

        return errors;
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
            request.emailVerified());
    }
}
