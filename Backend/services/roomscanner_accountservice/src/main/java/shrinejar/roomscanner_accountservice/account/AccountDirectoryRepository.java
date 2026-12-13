package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;

@Repository
class AccountDirectoryRepository {

    private final JdbcClient directory;

    AccountDirectoryRepository(@Qualifier("directoryDBClient") JdbcClient directory) {
        this.directory = directory;
    }

    AccountIdentifierUsage checkIdentifierUsage(String email, String dialCode, String phoneNumber) {
        return directory
            .sql("""
                SELECT
                    EXISTS (SELECT 1 FROM account_directory WHERE email = :email) AS email_taken,
                    EXISTS (SELECT 1 FROM account_directory WHERE phone_dial_code = :dialCode AND phone_number = :phoneNumber) AS phone_taken
                """)
            .param("email", email)
            .param("dialCode", dialCode)
            .param("phoneNumber", phoneNumber)
            .query(AccountIdentifierUsage.class)
            .single();
    }

    // Returns which identifiers were already taken; both false means the entry was inserted
    AccountIdentifierUsage insert(AccountDirectoryEntryModel entry) {
        try {
            directory
                .sql("""
                    INSERT INTO account_directory (account_id, email, phone_dial_code, phone_number, shard_id)
                    VALUES (:accountId, :email, :dialCode, :phoneNumber, :shardId)
                    """)
                .param("accountId", entry.id())
                .param("email", entry.email())
                .param("dialCode", entry.phoneDialCode())
                .param("phoneNumber", entry.phoneNumber())
                .param("shardId", entry.shardId())
                .update();

            return new AccountIdentifierUsage(false, false);
        } catch (DuplicateKeyException e) {
            // The email/phone number were taken between the uniqueness check and this insert.
            // The violated constraint's name tells which one clashed.
            String message = String.valueOf(e.getMostSpecificCause().getMessage());
            boolean emailTaken = message.contains("uq_account_directory_email");
            boolean phoneTaken = message.contains("uq_account_directory_phone");

            if (!emailTaken && !phoneTaken) {
                throw e;   // Not an identifier clash (e.g. primary key), let it surface
            }

            return new AccountIdentifierUsage(emailTaken, phoneTaken);
        }
    }

    // Removes a directory entry (used to undo a claim when the account could not be stored in its shard)
    void delete(UUID accountId) {
        directory
            .sql("DELETE FROM account_directory WHERE account_id = :accountId")
            .param("accountId", accountId)
            .update();
    }
}
