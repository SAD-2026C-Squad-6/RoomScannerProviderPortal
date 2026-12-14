package shrinejar.roomscanner_accountservice.account;

import java.sql.Types;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_accountservice.account.model.AccountModel;

@Repository
class AccountRepository {

    private final Map<Short, JdbcClient> shardClients;

    AccountRepository(@Qualifier("accountDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    void insert(short shardId, AccountModel account) {
        clientFor(shardId)
            .sql("""
                INSERT INTO accounts (id, email, phone_dial_code, phone_number, country, company_name,
                                      address, password_hash, auth_provider, role, email_verified)
                VALUES (:id, :email, :dialCode, :phoneNumber, :country, :companyName,
                        :address, :passwordHash, :authProvider, :role, :emailVerified)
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
            .update();
    }

    private JdbcClient clientFor(short shardId) {
        JdbcClient client = shardClients.get(shardId);
        if (client == null) {
            throw new IllegalStateException("No database configured for shard " + shardId);
        }
        return client;
    }
}
