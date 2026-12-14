package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import shrinejar.roomscanner_accountservice.auth.dto.GoogleIdentity;
import tools.jackson.databind.json.JsonMapper;

/**
 * SSO sign-up through the whole application with a real Postgres and Redis. Only the call to Google is
 * replaced, because a real one needs a person to sign in. Run it with ./run-e2e.sh; a normal test run skips it.
 */
@EnabledIfEnvironmentVariable(named = "E2E_POSTGRES_PORT", matches = "\\d+")
@SpringBootTest
class SSORegistrationE2ETest {

    private static final String POSTGRES_USER = "postgres";
    private static final String POSTGRES_PASSWORD = "e2e";

    // Points the application at the throwaway containers, with one database per shard
    @DynamicPropertySource
    static void useThrowawayContainers(DynamicPropertyRegistry registry) throws Exception {
        createDatabases("e2e_directory", "e2e_shard_0", "e2e_shard_1", "e2e_shard_2");

        registry.add("app.db.username", () -> POSTGRES_USER);
        registry.add("app.db.password", () -> POSTGRES_PASSWORD);
        registry.add("app.db.directory-url", () -> url("e2e_directory"));
        registry.add("app.db.shard-urls[0]", () -> url("e2e_shard_0"));
        registry.add("app.db.shard-urls[1]", () -> url("e2e_shard_1"));
        registry.add("app.db.shard-urls[2]", () -> url("e2e_shard_2"));
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> System.getenv("E2E_REDIS_PORT"));
        registry.add("app.google.client-id", () -> "e2e-client-id");
    }

    @Autowired
    private WebApplicationContext context;

    @MockitoSpyBean
    private GoogleClient googleClient;   // the real bean is built; only redeeming a code is replaced

    private MockMvc mvc;

    @Test
    void newGoogleUserSignsUpAndIsStoredInTheirCountryShard() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        doReturn(Optional.empty()).when(googleClient).redeemSSOToken(anyString());
        doReturn(Optional.of(new GoogleIdentity("sub-lan", "lan.nguyen@gmail.com")))
            .when(googleClient).redeemSSOToken("good-code");

        send("sso-sign-in", Map.of("code", "bad-code")).andExpect(status().isBadRequest());

        String signIn = send("sso-sign-in", Map.of("code", "good-code"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("REGISTRATION_REQUIRED"))
            .andExpect(jsonPath("$.email").value("lan.nguyen@gmail.com"))
            .andReturn().getResponse().getContentAsString();
        String token = JsonMapper.shared().readTree(signIn).path("registrationToken").asString("");

        Map<String, String> form = new LinkedHashMap<>();
        form.put("registrationToken", token);
        form.put("phoneDialCode", "+84");
        form.put("phoneNumber", "12");
        form.put("country", "VN");
        form.put("companyName", "Lan Stay");
        form.put("address", "1 Le Loi");

        // A wrong phone number is rejected and the same token still works afterwards
        send("sso-register", form)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("INVALID_VALUE"));

        form.put("phoneNumber", "0912345678");
        form.put("email", "someone.else@gmail.com");   // must be ignored
        form.put("password", "Sample#Pass1");          // must be ignored
        send("sso-register", form).andExpect(status().isCreated());

        // The token works only once
        send("sso-register", form)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.registrationToken.code").value("INVALID_VALUE"));

        send("sso-sign-in", Map.of("code", "good-code"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.email.message").value("You already have an account. Sign in with Google instead"));

        Map<String, Object> entry = database("e2e_directory")
            .sql("SELECT email, phone_number, shard_id, google_subject FROM account_directory")
            .query().singleRow();
        assertThat(entry.get("email")).isEqualTo("lan.nguyen@gmail.com");
        assertThat(entry.get("phone_number")).isEqualTo("912345678");
        assertThat(((Number) entry.get("shard_id")).intValue()).isEqualTo(1);
        assertThat(entry.get("google_subject")).isEqualTo("sub-lan");

        Map<String, Object> account = database("e2e_shard_1")
            .sql("SELECT email, auth_provider, password_hash, role, email_verified FROM accounts")
            .query().singleRow();
        assertThat(account.get("email")).isEqualTo("lan.nguyen@gmail.com");
        assertThat(account.get("auth_provider")).isEqualTo("GOOGLE");
        assertThat(account.get("password_hash")).isNull();
        assertThat(account.get("role")).isEqualTo("USER");
        assertThat(account.get("email_verified")).isEqualTo(true);
    }

    private ResultActions send(String endpoint, Map<String, String> body) throws Exception {
        return mvc.perform(post("/api/v1/auth/" + endpoint)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JsonMapper.shared().writeValueAsString(body)));
    }

    private static String url(String database) {
        return "jdbc:postgresql://localhost:" + System.getenv("E2E_POSTGRES_PORT") + "/" + database;
    }

    private static JdbcClient database(String name) {
        return JdbcClient.create(new DriverManagerDataSource(url(name), POSTGRES_USER, POSTGRES_PASSWORD));
    }

    // Waits for the new Postgres container to accept connections, then creates the databases
    private static void createDatabases(String... names) throws Exception {
        for (int attempt = 1; ; attempt++) {
            try (var connection = DriverManager.getConnection(url("postgres"), POSTGRES_USER, POSTGRES_PASSWORD);
                    var statement = connection.createStatement()) {
                for (String name : names) {
                    statement.execute("CREATE DATABASE " + name);
                }
                return;
            } catch (SQLException e) {
                if (attempt == 60) {
                    throw e;
                }
                Thread.sleep(500);
            }
        }
    }
}
