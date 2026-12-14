package shrinejar.roomscanner_accountservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import shrinejar.roomscanner_accountservice.account.AccountExternalApi;
import shrinejar.roomscanner_accountservice.shared.GlobalExceptionHandler;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.Role;
import tools.jackson.databind.json.JsonMapper;

/** The endpoint with the real controller, service and exception handler; only the account module is faked. */
class AuthControllerTest {

    private static final String URL = "/api/v1/auth/form-register";

    // A mock returns an empty map by default, which means "nothing is taken"
    private final AccountExternalApi accountApi = mock(AccountExternalApi.class);

    private final MockMvc mvc = MockMvcBuilders
        .standaloneSetup(new AuthController(new AuthService(accountApi)))
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    @Test
    void validFormCreatesLocalAccount() throws Exception {
        register(validForm()).andExpect(status().isCreated()).andExpect(content().string(""));

        assertThat(createdAccount()).isEqualTo(new NewAccountRequest(
            "provider@example.com", "+84", "912345678", "VN", "Acme Stay", "1 Test Street",
            "Sample#Pass1", AuthProvider.LOCAL, Role.USER, false));
    }

    @Test
    void inputIsNormalizedBeforeItIsUsed() throws Exception {
        Map<String, String> form = validForm();
        form.put("email", "  Provider@Example.COM ");
        form.put("phoneDialCode", " +84 ");
        form.put("phoneNumber", " 0912345678 ");
        form.put("country", " vn ");
        form.put("companyName", "  Acme Stay ");
        form.put("password", " Sample#Pass1 ");
        form.put("repeatPassword", " Sample#Pass1 ");

        register(form).andExpect(status().isCreated());

        verify(accountApi).checkAccountIdentifierAvailability("provider@example.com", "+84", "912345678");
        NewAccountRequest account = createdAccount();
        assertThat(account.country()).isEqualTo("VN");
        assertThat(account.companyName()).isEqualTo("Acme Stay");
        assertThat(account.password()).isEqualTo(" Sample#Pass1 ");   // passwords are not trimmed
    }

    @Test
    void everyMissingFieldIsReported() throws Exception {
        register(Map.of())
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(8)))
            .andExpect(jsonPath("$.errors.email.code").value("REQUIRED"))
            .andExpect(jsonPath("$.errors.repeatPassword.code").value("REQUIRED"));

        verifyNoInteractions(accountApi);
    }

    @Test
    void invalidFieldsAreReportedTogether() throws Exception {
        Map<String, String> form = validForm();
        form.put("email", "not-an-email");
        form.put("phoneNumber", "123");
        form.put("repeatPassword", "Different#1");

        register(form)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", aMapWithSize(3)))
            .andExpect(jsonPath("$.errors.email.code").value("INVALID_FORMAT"))
            .andExpect(jsonPath("$.errors.phoneNumber.code").value("INVALID_VALUE"))
            .andExpect(jsonPath("$.errors.repeatPassword.code").value("MISMATCH"));

        verifyNoInteractions(accountApi);
    }

    @Test
    void takenIdentifierIsAConflict() throws Exception {
        when(accountApi.checkAccountIdentifierAvailability(any(), any(), any())).thenReturn(emailTaken());

        register(validForm())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.email.code").value("OCCUPIED"));

        verify(accountApi, never()).createAccount(any());
    }

    @Test
    void identifierTakenDuringCreationIsAlsoAConflict() throws Exception {
        when(accountApi.createAccount(any())).thenReturn(emailTaken());

        register(validForm())
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errors.email.code").value("OCCUPIED"));
    }

    @Test
    void brokenJsonIsABadRequest() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail", containsString("not valid JSON")));

        verifyNoInteractions(accountApi);
    }

    @Test
    void onlyPostIsAllowed() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void unexpectedFailureDoesNotLeakItsMessage() throws Exception {
        when(accountApi.createAccount(any())).thenThrow(new IllegalStateException("secret internal detail"));

        register(validForm())
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.detail").value("Internal server error occurred. Please try again later."));
    }

    private static Map<String, String> validForm() {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("email", "provider@example.com");
        form.put("phoneDialCode", "+84");
        form.put("phoneNumber", "0912345678");
        form.put("country", "VN");
        form.put("companyName", "Acme Stay");
        form.put("address", "1 Test Street");
        form.put("password", "Sample#Pass1");
        form.put("repeatPassword", "Sample#Pass1");
        return form;
    }

    private static Map<String, FieldError> emailTaken() {
        return Map.of("email", new FieldError("OCCUPIED", "taken"));
    }

    private ResultActions register(Map<String, String> form) throws Exception {
        return mvc.perform(post(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(JsonMapper.shared().writeValueAsString(form)));
    }

    private NewAccountRequest createdAccount() {
        ArgumentCaptor<NewAccountRequest> account = ArgumentCaptor.forClass(NewAccountRequest.class);
        verify(accountApi).createAccount(account.capture());
        return account.getValue();
    }
}
