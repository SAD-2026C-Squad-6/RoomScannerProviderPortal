package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.account.dto.ProfileResponse;
import shrinejar.roomscanner_accountservice.account.dto.UpdateProfileRequest;

interface AccountInternalApi {

    ProfileResponse getProfile(UUID accountId);

    ProfileResponse updateProfile(UUID accountId, UpdateProfileRequest request);

    ProfileResponse updateLogo(UUID accountId, byte[] image);
}
