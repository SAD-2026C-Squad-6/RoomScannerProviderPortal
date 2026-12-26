package shrinejar.roomscanner_accountservice.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;

@Repository
class AccountDirectoryRepository {

    private static final String SELECT_ENTRY = """
        SELECT account_id, email, phone_dial_code, phone_number, shard_id, google_subject
        FROM account_directory
        """;

    private final JdbcClient directory;

    AccountDirectoryRepository(@Qualifier("directoryDBClient") JdbcClient directory) {
        this.directory = directory;
    }

    // A null identifier matches no row, so it is reported as not taken
    AccountIdentifierUsage checkIdentifierUsage(String email, String dialCode, String phoneNumber, String googleSubject) {
        return directory
            .sql("""
                SELECT
                    EXISTS (SELECT 1 FROM account_directory WHERE email = :email) AS email_taken,
                    EXISTS (SELECT 1 FROM account_directory WHERE phone_dial_code = :dialCode AND phone_number = :phoneNumber) AS phone_taken,
                    EXISTS (SELECT 1 FROM account_directory WHERE google_subject = :googleSubject) AS google_subject_taken
                """)
            .param("email", email)
            .param("dialCode", dialCode, Types.VARCHAR)
            .param("phoneNumber", phoneNumber, Types.VARCHAR)
            .param("googleSubject", googleSubject, Types.VARCHAR)
            .query(AccountIdentifierUsage.class)
            .single();
    }

    // The lookups return the whole row, which says which shard holds the account
    Optional<AccountDirectoryEntryModel> findByEmail(String email) {
        return directory
            .sql(SELECT_ENTRY + "WHERE email = :email")
            .param("email", email)
            .query(AccountDirectoryRepository::mapEntry)
            .optional();
    }

    Optional<AccountDirectoryEntryModel> findByPhone(String dialCode, String phoneNumber) {
        return directory
            .sql(SELECT_ENTRY + "WHERE phone_dial_code = :dialCode AND phone_number = :phoneNumber")
            .param("dialCode", dialCode)
            .param("phoneNumber", phoneNumber)
            .query(AccountDirectoryRepository::mapEntry)
            .optional();
    }

    Optional<AccountDirectoryEntryModel> findById(UUID accountId) {
        return directory
            .sql(SELECT_ENTRY + "WHERE account_id = :accountId")
            .param("accountId", accountId)
            .query(AccountDirectoryRepository::mapEntry)
            .optional();
    }

    Optional<AccountDirectoryEntryModel> findByGoogleSubject(String googleSubject) {
        return directory
            .sql(SELECT_ENTRY + "WHERE google_subject = :googleSubject")
            .param("googleSubject", googleSubject)
            .query(AccountDirectoryRepository::mapEntry)
            .optional();
    }

    AccountIdentifierUsage insert(AccountDirectoryEntryModel entry) {
        try {
            directory
                .sql("""
                    INSERT INTO account_directory (account_id, email, phone_dial_code, phone_number, shard_id, google_subject)
                    VALUES (:accountId, :email, :dialCode, :phoneNumber, :shardId, :googleSubject)
                    """)
                .param("accountId", entry.id())
                .param("email", entry.email())
                .param("dialCode", entry.phoneDialCode())
                .param("phoneNumber", entry.phoneNumber())
                .param("shardId", entry.shardId())
                // Null for form accounts, so the SQL type is given explicitly
                .param("googleSubject", entry.googleSubject(), Types.VARCHAR)
                .update();

            return new AccountIdentifierUsage(false, false, false);
        } catch (DuplicateKeyException e) {
            // An identifier was taken between the uniqueness check and this insert.
            // The violated constraint's name tells which one clashed.
            String message = String.valueOf(e.getMostSpecificCause().getMessage());
            boolean emailTaken = message.contains("uq_account_directory_email");
            boolean phoneTaken = message.contains("uq_account_directory_phone");
            boolean googleSubjectTaken = message.contains("uq_account_directory_google_subject");

            if (!emailTaken && !phoneTaken && !googleSubjectTaken) {
                throw e;   // Not an identifier clash (e.g. primary key), let it surface
            }

            return new AccountIdentifierUsage(emailTaken, phoneTaken, googleSubjectTaken);
        }
    }

    // Removes a directory entry (used to undo a claim when the account could not be stored in its shard)
    void delete(UUID accountId) {
        directory
            .sql("DELETE FROM account_directory WHERE account_id = :accountId")
            .param("accountId", accountId)
            .update();
    }

    // Returns false when the stored number is no longer the old one.
    // Throws DuplicateKeyException when another account has the new number
    boolean updatePhone(UUID accountId, String oldDialCode, String oldNumber, String newDialCode, String newNumber) {
        int updatedRows = directory
            .sql("""
                UPDATE account_directory
                SET phone_dial_code = :newDialCode, phone_number = :newNumber
                WHERE account_id = :accountId AND phone_dial_code = :oldDialCode AND phone_number = :oldNumber
                """)
            .param("newDialCode", newDialCode)
            .param("newNumber", newNumber)
            .param("accountId", accountId)
            .param("oldDialCode", oldDialCode)
            .param("oldNumber", oldNumber)
            .update();
        return updatedRows == 1;
    }

    // Points the directory to another shard. Returns false when the shard or the phone number is no longer the old one.
    // Throws DuplicateKeyException when another account has the new number
    boolean updateShard(AccountDirectoryEntryModel old, String newDialCode, String newNumber, short newShardId) {
        int updatedRows = directory
            .sql("""
                UPDATE account_directory
                SET shard_id = :newShardId, phone_dial_code = :newDialCode, phone_number = :newNumber
                WHERE account_id = :accountId AND shard_id = :oldShardId
                    AND phone_dial_code = :oldDialCode AND phone_number = :oldNumber
                """)
            .param("newShardId", newShardId)
            .param("newDialCode", newDialCode)
            .param("newNumber", newNumber)
            .param("accountId", old.id())
            .param("oldShardId", old.shardId())
            .param("oldDialCode", old.phoneDialCode())
            .param("oldNumber", old.phoneNumber())
            .update();
        return updatedRows == 1;
    }

    private static AccountDirectoryEntryModel mapEntry(ResultSet rs, int rowNumber) throws SQLException {
        return new AccountDirectoryEntryModel(
            rs.getObject("account_id", UUID.class),
            rs.getString("email"),
            rs.getString("phone_dial_code"),
            rs.getString("phone_number"),
            rs.getShort("shard_id"),
            rs.getString("google_subject"));
    }
}
