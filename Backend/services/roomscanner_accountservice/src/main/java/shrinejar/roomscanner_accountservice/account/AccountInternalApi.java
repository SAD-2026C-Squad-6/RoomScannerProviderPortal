package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

import shrinejar.roomscanner_accountservice.account.dto.ProfileResponse;

interface AccountInternalApi {

    ProfileResponse getProfile(UUID accountId);
}
