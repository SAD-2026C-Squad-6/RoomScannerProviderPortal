package shrinejar.roomscanner_accountservice.account;

import java.util.Map;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;

public interface AccountExternalApi {

    /** The identifiers that already belong to an account; empty when both are free. */
    Map<String, FieldError> checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber);

    /** Empty when the account was created; otherwise the identifiers taken in the meantime, and nothing is stored. */
    Map<String, FieldError> createAccount(NewAccountRequest request);
}
