package shrinejar.roomscanner_accountservice.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;

public interface AccountExternalApi {

    /** The identifiers that already belong to an account; empty when all are free. Pass null for one you don't have. */
    List<FieldError> checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber, String googleSubject);

    /** Empty when the account was created; otherwise the identifiers taken in the meantime, and nothing is stored. */
    List<FieldError> createAccount(NewAccountRequest request);

    /** The account registered with this Google account; empty when there is none. */
    Optional<UUID> findAccountIdByGoogleSubject(String googleSubject);
}
