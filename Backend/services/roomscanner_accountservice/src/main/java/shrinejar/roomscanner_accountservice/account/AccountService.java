package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.shard_router.ShardRouterExternalApi;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;

@Service
class AccountService implements AccountExternalApi {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountDirectoryRepository accountDirectoryRepository;
    private final AccountRepository accountRepository;
    private final ShardRouterExternalApi shardRouterExternalApi;

    AccountService(
        AccountDirectoryRepository accountDirectoryRepository,
        AccountRepository accountRepository,
        ShardRouterExternalApi shardRouterExternalApi
    ) {
        this.accountDirectoryRepository = accountDirectoryRepository;
        this.accountRepository = accountRepository;
        this.shardRouterExternalApi = shardRouterExternalApi;
    }

    @Override
    public void ensureIdentifiersFree(String email, String phoneDialCode, String phoneNumber) {
        rejectIfTaken(accountDirectoryRepository.checkIdentifierUsage(email, phoneDialCode, phoneNumber));
    }

    @Override
    public void createAccount(NewAccountRequest request) {
        AccountModel account = toAccountModel(request);
        short shard = shardRouterExternalApi.getDestinationShard(account.country());

        // Claim the email and phone number in the directory first
        rejectIfTaken(accountDirectoryRepository.insert(new AccountDirectoryEntryModel(
            account.id(), account.email(), account.phoneDialCode(), account.phoneNumber(), shard)));

        try {
            accountRepository.insert(shard, account);
        } catch (RuntimeException e) {
            releaseClaim(account.id(), e);
            throw e;   // The global exception handler turns it into a 503/500 response
        }
    }

    private void rejectIfTaken(AccountIdentifierUsage usage) {
        if (usage.emailTaken() || usage.phoneTaken()) {
            throw FieldErrorsException.occupied(usage.emailTaken(), usage.phoneTaken());
        }
    }

    // Undoes the directory claim after a failed shard insert
    private void releaseClaim(UUID accountId, RuntimeException cause) {
        try {
            accountDirectoryRepository.delete(accountId);
        } catch (RuntimeException cleanupFailure) {
            // The directory now holds an orphan entry that blocks this email/phone number
            log.error("Could not remove directory entry {} after a failed shard insert", accountId, cleanupFailure);
            cause.addSuppressed(cleanupFailure);
        }
    }

    private AccountModel toAccountModel(NewAccountRequest request) {
        return new AccountModel(
            UUID.randomUUID(),
            request.email(),
            request.phoneDialCode(),
            request.phoneNumber(),
            request.country(),
            request.companyName(),
            request.address(),
            request.passwordHash(),
            request.authProvider(),
            request.role(),
            request.emailVerified());
    }
}
