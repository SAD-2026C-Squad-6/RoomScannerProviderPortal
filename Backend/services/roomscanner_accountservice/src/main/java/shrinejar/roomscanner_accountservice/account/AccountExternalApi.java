package shrinejar.roomscanner_accountservice.account;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.LoginAccount;
import shrinejar.roomscanner_accountservice.shared.dto.NewAccountRequest;

public interface AccountExternalApi {

    /** Throws a 409 {@link FieldErrorsException} that lists the identifiers another account already has. Pass null for one you don't have. */
    void checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber, String googleSubject);

    /** Creates the account and returns its id. Throws the same 409 when an identifier was taken in the meantime, and then nothing is stored. */
    UUID createAccount(NewAccountRequest request);

    /** Marks the account's email as verified, which allows password login. Returns false when there is no such account. */
    boolean activateAccount(UUID accountId);

    /** The account registered with this Google account, read from the directory and its shard and never from the cache; empty when there is none. */
    Optional<LoginAccount> findLoginAccountByGoogleSubject(String googleSubject);

    /** The account behind an id, for checking that it still exists; empty when it is gone. */
    Optional<LoginAccount> findLoginAccountById(UUID accountId);

    /** The account to log in to, found by its email (pass it in lower case); empty when there is none. */
    Optional<LoginAccount> findLoginAccountByEmail(String email);

    /** The account to log in to, found by its phone number (pass the number normalized like at registration); empty when there is none. */
    Optional<LoginAccount> findLoginAccountByPhone(String phoneDialCode, String phoneNumber);
}
