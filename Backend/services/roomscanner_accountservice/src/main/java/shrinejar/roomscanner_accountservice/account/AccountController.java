package shrinejar.roomscanner_accountservice.account;

import java.io.IOException;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import shrinejar.roomscanner_accountservice.account.dto.ProfileResponse;
import shrinejar.roomscanner_accountservice.account.dto.UpdateProfileRequest;

@RestController
@RequestMapping("/api/v1/account")
class AccountController {

    // Set by the API Gateway from the access token. A client's own value never gets through
    private static final String PROVIDER_ID_HEADER = "X-Provider-Id";

    private final AccountInternalApi accountInternalApi;

    AccountController(AccountInternalApi accountInternalApi) {
        this.accountInternalApi = accountInternalApi;
    }

    @GetMapping("/me")
    ProfileResponse getProfile(@RequestHeader(PROVIDER_ID_HEADER) UUID accountId) {
        return accountInternalApi.getProfile(accountId);
    }

    @PatchMapping("/me")
    ProfileResponse updateProfile(@RequestHeader(PROVIDER_ID_HEADER) UUID accountId, @RequestBody UpdateProfileRequest request) {
        return accountInternalApi.updateProfile(accountId, request);
    }

    @PutMapping("/me/logo")
    ProfileResponse updateLogo(@RequestHeader(PROVIDER_ID_HEADER) UUID accountId, @RequestParam("file") MultipartFile file) throws IOException {
        return accountInternalApi.updateLogo(accountId, file.getBytes());
    }
}
