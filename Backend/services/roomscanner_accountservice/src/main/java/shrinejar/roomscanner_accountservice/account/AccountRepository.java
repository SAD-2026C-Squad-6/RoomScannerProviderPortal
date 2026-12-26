package shrinejar.roomscanner_accountservice.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

@Repository
class AccountRepository {

    private final Map<Short, JdbcClient> shardClients;

    AccountRepository(@Qualifier("accountDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Set<Short> getShardIds() {
        return shardClients.keySet();
    }

    void insert(short shardId, AccountModel account) {
        clientFor(shardId)
            .sql("""
                INSERT INTO accounts (id, email, phone_dial_code, phone_number, country, company_name,
                                      address, password_hash, auth_provider, role, email_verified,
                                      provider_type, logo_storage_key,
                                      pms_starts_at, pms_ends_at, pms_checkout_ids, version)
                VALUES (:id, :email, :dialCode, :phoneNumber, :country, :companyName,
                        :address, :passwordHash, :authProvider, :role, :emailVerified,
                        :providerType, :logoStorageKey,
                        :pmsStartsAt, :pmsEndsAt, :pmsCheckoutIds, :version)
                """)
            .param("id", account.id())
            .param("email", account.email())
            .param("dialCode", account.phoneDialCode())
            .param("phoneNumber", account.phoneNumber())
            .param("country", account.country())
            .param("companyName", account.companyName())
            .param("address", account.address())
            // Null for SSO accounts, so the SQL type is given explicitly
            .param("passwordHash", account.passwordHash(), Types.VARCHAR)
            .param("authProvider", account.authProvider().name())
            .param("role", account.role().name())
            .param("emailVerified", account.emailVerified())
            // Both null for a new account
            .param("providerType", account.providerType() == null ? null : account.providerType().name(), Types.VARCHAR)
            .param("logoStorageKey", account.logoStorageKey(), Types.VARCHAR)
            // Only a moved account can already have a subscription
            .param("pmsStartsAt", toSqlTime(account.pmsSubscription().startsAt()), Types.TIMESTAMP_WITH_TIMEZONE)
            .param("pmsEndsAt", toSqlTime(account.pmsSubscription().endsAt()), Types.TIMESTAMP_WITH_TIMEZONE)
            .param("pmsCheckoutIds", account.pmsSubscription().checkoutIds().toArray(new String[0]))
            .param("version", account.version())
            .update();
    }

    Optional<AccountModel> findById(short shardId, UUID accountId) {
        return clientFor(shardId)
            .sql("""
                SELECT id, email, phone_dial_code, phone_number, country, company_name,
                       address, password_hash, auth_provider, role, email_verified,
                       provider_type, logo_storage_key,
                       pms_starts_at, pms_ends_at, pms_checkout_ids, version
                FROM accounts
                WHERE id = :id
                """)
            .param("id", accountId)
            .query(AccountRepository::mapAccount)
            .optional();
    }

    // Returns false when the shard does not hold the account
    boolean updateEmailVerified(short shardId, UUID accountId) {
        int updatedRows = clientFor(shardId)
            .sql("UPDATE accounts SET email_verified = TRUE WHERE id = :id")
            .param("id", accountId)
            .update();
        return updatedRows == 1;
    }

    // Returns false when the version is no longer the one that was read
    boolean updateProfile(short shardId, AccountModel account) {
        int updatedRows = clientFor(shardId)
            .sql("""
                UPDATE accounts
                SET phone_dial_code = :dialCode, phone_number = :phoneNumber, country = :country,
                    company_name = :companyName, address = :address, provider_type = :providerType,
                    version = version + 1
                WHERE id = :id AND version = :version
                """)
            .param("dialCode", account.phoneDialCode())
            .param("phoneNumber", account.phoneNumber())
            .param("country", account.country())
            .param("companyName", account.companyName())
            .param("address", account.address())
            .param("providerType", account.providerType() == null ? null : account.providerType().name(), Types.VARCHAR)
            .param("id", account.id())
            .param("version", account.version())
            .update();
        return updatedRows == 1;
    }

    // Returns false when the version is no longer the one that was read
    boolean updateLogo(short shardId, UUID accountId, long version, String logoStorageKey) {
        int updatedRows = clientFor(shardId)
            .sql("UPDATE accounts SET logo_storage_key = :logoStorageKey, version = version + 1 WHERE id = :id AND version = :version")
            .param("logoStorageKey", logoStorageKey)
            .param("id", accountId)
            .param("version", version)
            .update();
        return updatedRows == 1;
    }

    // A payment made during the subscription adds its year at the end. The version goes up, so an edit or a move that
    // read the account before the payment fails instead of losing it.
    // Returns false when the payment was already counted or the shard does not hold the account
    boolean addPmsYear(short shardId, UUID accountId, String checkoutId, Instant paidAt) {
        int updatedRows = clientFor(shardId)
            .sql("""
                UPDATE accounts
                SET pms_starts_at = CASE WHEN pms_ends_at > :paidAt THEN pms_starts_at ELSE :paidAt END,
                    pms_ends_at = GREATEST(pms_ends_at, :paidAt) + INTERVAL '1 year',
                    pms_checkout_ids = array_append(pms_checkout_ids, :checkoutId),
                    version = version + 1
                WHERE id = :id AND NOT (:checkoutId = ANY(pms_checkout_ids))
                """)
            .param("paidAt", toSqlTime(paidAt), Types.TIMESTAMP_WITH_TIMEZONE)
            .param("checkoutId", checkoutId)
            .param("id", accountId)
            .update();
        return updatedRows == 1;
    }

    // Returns false when the version is no longer the one that was read
    boolean delete(short shardId, UUID accountId, long version) {
        int deletedRows = clientFor(shardId)
            .sql("DELETE FROM accounts WHERE id = :id AND version = :version")
            .param("id", accountId)
            .param("version", version)
            .update();
        return deletedRows == 1;
    }

    // Removes what an unfinished move left behind. Only for a shard the directory does not point to
    void deleteLeftover(short shardId, UUID accountId) {
        clientFor(shardId)
            .sql("DELETE FROM accounts WHERE id = :id")
            .param("id", accountId)
            .update();
    }

    // Accounts whose latest version the Catalogue has not received.
    // Those without a provider type are left out, because the Catalogue requires one
    List<AccountModel> findUnpublished(short shardId, int limit) {
        return clientFor(shardId)
            .sql("""
                SELECT id, email, phone_dial_code, phone_number, country, company_name,
                       address, password_hash, auth_provider, role, email_verified,
                       provider_type, logo_storage_key,
                       pms_starts_at, pms_ends_at, pms_checkout_ids, version
                FROM accounts
                WHERE provider_type IS NOT NULL AND version > published_version
                LIMIT :limit
                """)
            .param("limit", limit)
            .query(AccountRepository::mapAccount)
            .list();
    }

    // An edit made while sending has a higher version, so it stays unpublished
    void markPublished(short shardId, UUID accountId, long version) {
        clientFor(shardId)
            .sql("UPDATE accounts SET published_version = :version WHERE id = :id AND published_version < :version")
            .param("version", version)
            .param("id", accountId)
            .update();
    }

    private static AccountModel mapAccount(ResultSet rs, int rowNumber) throws SQLException {
        String providerType = rs.getString("provider_type");
        return new AccountModel(
            rs.getObject("id", UUID.class),
            rs.getString("email"),
            rs.getString("phone_dial_code"),
            rs.getString("phone_number"),
            rs.getString("country"),
            rs.getString("company_name"),
            rs.getString("address"),
            rs.getString("password_hash"),
            AuthProvider.valueOf(rs.getString("auth_provider")),
            Role.valueOf(rs.getString("role")),
            rs.getBoolean("email_verified"),
            providerType == null ? null : ProviderType.valueOf(providerType),
            rs.getString("logo_storage_key"),
            new PmsSubscriptionModel(
                readTime(rs, "pms_starts_at"),
                readTime(rs, "pms_ends_at"),
                List.of((String[]) rs.getArray("pms_checkout_ids").getArray())),
            rs.getLong("version"));
    }

    private static Instant readTime(ResultSet rs, String column) throws SQLException {
        OffsetDateTime time = rs.getObject(column, OffsetDateTime.class);
        return time == null ? null : time.toInstant();
    }

    // The Postgres driver takes an OffsetDateTime but not an Instant
    private static OffsetDateTime toSqlTime(Instant time) {
        return time == null ? null : time.atOffset(ZoneOffset.UTC);
    }

    private JdbcClient clientFor(short shardId) {
        JdbcClient client = shardClients.get(shardId);
        if (client == null) {
            throw new IllegalStateException("No database configured for shard " + shardId);
        }
        return client;
    }
}
