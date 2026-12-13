package shrinejar.roomscanner_accountservice.account;

import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;

public interface AccountExternalApi {

    /** Throws FieldErrorsException (409) if the email or phone number belongs to another account. */
    void ensureIdentifiersFree(String email, String phoneDialCode, String phoneNumber);

    /** Throws the same 409 if another request claims the email or phone number first. */
    void createAccount(NewAccountRequest request);
}
