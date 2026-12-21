# Audit: form register

| | |
|---|---|
| Endpoint | `POST /api/v1/auth/form-register` |
| Service | Account Service |
| Checked against | Provider Portal SRS v1.3, section 2.1 (Ultimo) |
| Date | 21 December 2026 |
| Code version | `feature/account-login`, commit `e7ee350` plus the uncommitted changes of that day |

**Result:** the field rules, duplicate checks and shard placement meet the SRS. The audit found five problems and one refactor. All six were applied on 21 December 2026.

**Still open:** the activation email, planned as a separate flow, and one test on real PostgreSQL (see [How this was tested](#how-this-was-tested)).

## Fixes

- [x] **1. Remove the two unique rules from the shard schema.** A lost database reply can block a user from registering.
- [x] **2. Rename the folder `backend` to `Backend`.** Do this before the next commit, or the code splits into two folders on Linux.
- [x] **3. Reject company names and addresses that only look filled in.** Small.
- [x] **4. Show all password rules in one message.** Optional.
- [x] **5. Write the API documentation for this endpoint.** Required by TW-M01 and TW-U04.
- [x] **6. Simplify how errors are returned.** Refactor of `AuthService` and `AccountService`. It also covers SSO sign-in and SSO register.

## How the flow works

```mermaid
sequenceDiagram
    actor User
    participant Auth as AuthController and AuthService
    participant Account as AccountService
    participant Dir as Account Directory
    participant Shard as Country shard

    User->>Auth: POST /form-register
    Auth->>Auth: Clean up and check every field
    opt A field is invalid
        Auth-->>User: 400 with the invalid fields
    end

    Auth->>Account: Are the email and phone free?
    Account->>Dir: Look up both
    Dir-->>Account: Free or taken
    opt Already taken
        Auth-->>User: 409 with the taken fields
    end

    Auth->>Account: Create the account
    Account->>Account: Create the id, hash the password, pick the shard
    Account->>Dir: Claim the email and phone
    opt Another request claimed them first
        Auth-->>User: 409 with the taken fields
    end

    Account->>Shard: Save the account
    alt The shard fails
        Account->>Dir: Remove the claim
        Auth-->>User: 500
    else Saved
        Auth-->>User: 201 with an empty body
    end
```

1. **Clean up:** spaces around the values are removed, the email becomes lowercase, and the phone number gets one standard form.
2. **Check the fields:** any problem returns 400.
3. **Check the directory:** a quick look, so that most duplicates get a clear 409 early.
4. **Claim in the directory:** the directory's unique rules make this atomic. If two requests arrive together, only one can win.
5. **Save in the shard:** VN goes to shard 1, AU to shard 2, every other country to shard 0.
6. **Clean up on failure:** if the shard fails, the claim is removed so the user can try again. If that also fails, an error is logged with the account id.

## Check against the SRS

| Requirement | Result | Notes |
|---|---|---|
| PP-REG-S01: only the listed fields, all required | Pass | Text that only looks filled in is now rejected (fix 3). Extra fields such as `role` are ignored |
| PP-REG-S02: reject duplicate email | Pass | Works across shards and letter case. 8 identical requests at once created 1 account |
| PP-REG-S03: activation email, no password login before activation | **Not built** | Separate flow, see [Set aside](#set-aside) |
| PP-REG-S04: country from a list | Backend passes | Accepts ISO country codes. The list in the form belongs to the frontend, not built yet |
| PP-REG-M01: password rules | Pass | The error message lists all the rules (fix 4) |
| PP-REG-M02: email rules | Pass | `john.doe@example.com` is rejected because the SRS does not allow a dot before the `@` |
| PP-REG-M03: phone rules, same form for login | Pass | Stricter than the SRS: the number must really exist for that dialing code |
| PP-REG-U03: shard key and placement | Pass | The shard key is the country of residence |
| TW-M01, TW-U04: API documentation | Done for this endpoint | Fix 5. The other endpoints still need theirs |

PP-REG-U01 and U02 are about SSO, so they belong to the SSO audit.

## Details of each fix

Each "Problem" describes the code before the fix. Line numbers are from that version too.

### 1. Remove the two unique rules from the shard schema

**Problem.** An error from the shard does not always mean the account was not saved. The shard can save the row and then lose the connection before it answers:

```mermaid
sequenceDiagram
    participant Account as AccountService
    participant Dir as Account Directory
    participant Shard as Country shard

    Account->>Dir: Claim the email and phone
    Account->>Shard: Save the account
    Shard->>Shard: Row saved
    Shard--xAccount: Reply lost
    Account->>Dir: Remove the claim (works)
    Note over Dir,Shard: Directory is empty,<br/>but the shard still has the row
    Account->>Dir: The user tries again: claim works
    Account->>Shard: Save the account
    Shard-->>Account: Rejected, the email is already in this shard
    Note over Account: 500 on every try
```

This is rare, but the user cannot register with a country of that shard until someone deletes the row by hand. The directory already decides which emails and phones are taken, so the shard does not need the same rules.

**Fix.** In [V1__Account_table_creation.sql](../../Backend/services/roomscanner_accountservice/src/main/resources/db/migration/account_shards/V1__Account_table_creation.sql), delete lines 14 and 15:

```sql
    CONSTRAINT uq_accounts_email UNIQUE (email),
    CONSTRAINT uq_accounts_phone UNIQUE (phone_dial_code, phone_number),
```

**Wipe the databases after this change.** Flyway stops the service when a migration that already ran has changed. `up --build`, `restart` and `watch` keep the old data, so run this from the `services` folder:

```bash
docker compose down
docker compose up --build
```

**Tested:** the retry returns 201 and later tries return 409. A leftover row can stay in the shard, but nothing points to it.

Keep the order as it is: the directory first, then the shard.

### 2. Rename the folder `backend` to `Backend`

**Problem.** Git tracks the folder as `Backend`, but on this Mac it is named `backend`. New files would be added under `backend/`. macOS treats both names as one folder, but Linux does not, so the service would not compile for anyone using Linux.

**Fix.** Run from the project root:

```bash
mv backend backend_tmp && mv backend_tmp Backend
```

Then run `git status` and check that the new files are listed under `Backend/`.

### 3. Reject company names and addresses that only look filled in

**Problem.** A company name or address made only of non-breaking or zero-width spaces returns 201. Line breaks are accepted too, which matters if the name is later used in an email.

**Fix.** Two changes in [FieldFormatToolset.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/shared/helper/FieldFormatToolset.java).

`isBlank` (line 55):

```java
public static boolean isBlank(String value) {
    // Non-breaking and zero-width spaces look empty, but String.isBlank() does not count them
    return value == null || value.codePoints().allMatch(c ->
        Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT);
}
```

`validateText` (line 164), replace `if (value.contains("\0")) {` and its comment with:

```java
if (value.chars().anyMatch(Character::isISOControl)) {
    // Line breaks, tabs and NUL (the database cannot store NUL)
```

**Decision:** this also blocks an address with more than one line. If the address box should allow that later, use the second change for the company name only.

### 4. Show all password rules in one message

**Problem.** The password `abc` only gets the length message. The user finds the other rules on the next try.

**Fix.** In `validatePassword` (line 126 of the same file), use one message for both errors and keep the two codes:

```java
private static final String PASSWORD_RULES =
    "Password must have at least 8 characters (at most 72 bytes), a number, an uppercase letter and a special character";
```

Do not add two errors for the same field. The response keeps one error per field, so the second would replace the first.

### 5. Write the API documentation for this endpoint

**Problem.** `InternalAPIListings.md` is empty, but the 400 message for unreadable JSON tells clients to see the API documentation. TW-M01 asks for the request and response fields with their types, and TW-U04 also asks for example JSON.

**Fix.** The endpoint is now described in [InternalAPIListings.md](../../Backend/docs/InternalAPIListings.md): request and response fields with their types, every status code, and example JSON.

### 6. Simplify how errors are returned (refactor)

**Problem.** `AccountService` returns a list of errors, so every caller has to check the list and throw. The same block appears 8 times in `AuthService`, in form register, SSO sign-in and SSO register.

**Rules after the change**

- Whoever finds the problem throws it. A method that returns normally has succeeded.
- Only `FieldError` is used for field problems inside the service.
- Only `GlobalExceptionHandler` turns the list into the response map (field name → code and message). It already does this, so it does not change.
- `FieldFormatToolset` and `FieldError` do not change either. The validators still add to one list, so one response shows every invalid field.

**What the client sees does not change.** The status codes and messages stay the same.

#### `AuthService`

`formRegister`:

```java
// Normalize the form data
AccountRegisterForm form = normalize(registerForm);

// Validate form data format
validate(form);

// Grace check on account identifier availability
accountExternalApi.checkAccountIdentifierAvailability(form.email(), form.phoneDialCode(), form.phoneNumber(), null);

// Proceed to create account
accountExternalApi.createAccount(toNewAccountRequest(form));
```

`ssoSignIn`, two places:

```diff
-        List<FieldError> errors;
         // Validate the request data
-        errors = validate(request);
-        if (!errors.isEmpty()) {
-            throw FieldErrorsException.invalid(errors);
-        }
+        validate(request);
```

```diff
         // A new user: check that no account uses this email yet
-        errors = accountExternalApi.checkAccountIdentifierAvailability(userIdentity.email(), null, null, userIdentity.subject());
-        if (!errors.isEmpty()) {
-            throw FieldErrorsException.conflict(errors);
-        }
+        accountExternalApi.checkAccountIdentifierAvailability(userIdentity.email(), null, null, userIdentity.subject());
```

`ssoRegister`, from `normalize` to the end. The sign-up token is still deleted only after the account is created:

```java
SSORegisterForm form = normalize(registerForm);
validate(form);

accountExternalApi.checkAccountIdentifierAvailability(identity.email(), form.phoneDialCode(), form.phoneNumber(), identity.subject());
accountExternalApi.createAccount(toNewAccountRequest(form, identity));

// Removed only now, so a rejected phone number can be corrected and sent again
authTokenCache.deleteSignUp(form.registrationToken());
```

The validators. The one for `SSORegisterForm` is new, and so is `throwIfInvalid`:

```java
// Request data format validators. Each one throws a 400 that lists every invalid field
private void validate(AccountRegisterForm form) {
    List<FieldError> errors = new ArrayList<>();

    FieldFormatToolset.validateEmail(form.email(), errors);
    validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);
    FieldFormatToolset.validatePassword(form.password(), errors);
    FieldFormatToolset.validateRepeatPassword(form.password(), form.repeatPassword(), errors);

    throwIfInvalid(errors);
}

private void validate(SSORegisterForm form) {
    List<FieldError> errors = new ArrayList<>();

    validateProfile(form.phoneDialCode(), form.phoneNumber(), form.country(), form.companyName(), form.address(), errors);

    throwIfInvalid(errors);
}

private void validate(SSOSignInRequest request) {
    List<FieldError> errors = new ArrayList<>();

    FieldFormatToolset.validateToken(request.token(), errors);

    throwIfInvalid(errors);
}

private void throwIfInvalid(List<FieldError> errors) {
    if (!errors.isEmpty()) {
        throw FieldErrorsException.invalid(errors);
    }
}
```

#### `AccountExternalApi`

The return type no longer shows the 409, so the comments say it. Import `FieldErrorsException`, and remove the `List` and `FieldError` imports.

```java
/** Throws a 409 {@link FieldErrorsException} that lists the identifiers another account already has. Pass null for one you don't have. */
void checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber, String googleSubject);

/** Creates the account. Throws the same 409 when an identifier was taken in the meantime, and then nothing is stored. */
void createAccount(NewAccountRequest request);
```

#### `AccountService`

Import `FieldErrorsException`. Then change the two methods and turn `takenErrors` into `throwIfTaken`.

```java
@Override
public void checkAccountIdentifierAvailability(String email, String phoneDialCode, String phoneNumber, String googleSubject) {
    throwIfTaken(accountDirectoryRepository.checkIdentifierUsage(email, phoneDialCode, phoneNumber, googleSubject));
}
```

`createAccount`:

```diff
-    public List<FieldError> createAccount(NewAccountRequest request) {
+    public void createAccount(NewAccountRequest request) {
```

```diff
         // Claim the email and phone number in the directory
-        List<FieldError> errors = takenErrors(
+        throwIfTaken(
             accountDirectoryRepository.insert(
                 new AccountDirectoryEntryModel(
                     account.id(),
                     account.email(),
                     account.phoneDialCode(),
                     account.phoneNumber(),
                     shard,
                     request.googleSubject())));
-        if (!errors.isEmpty()) {
-            return errors;
-        }
```

Also remove `return errors;` at the end of the method. The `try`/`catch` around the shard insert stays as it is.

```java
// Throws a 409 that lists the identifiers another account already has
private void throwIfTaken(AccountIdentifierUsage usage) {
    List<FieldError> errors = new ArrayList<>();

    // For a known Google account, "sign in instead" is more useful than "email taken"
    if (usage.googleSubjectTaken()) {
        errors.add(new FieldError("email", "OCCUPIED", "You already have an account. Sign in with Google instead"));
    } else if (usage.emailTaken()) {
        errors.add(new FieldError("email", "OCCUPIED", "Email has been registered by another account"));
    }
    if (usage.phoneTaken()) {
        errors.add(new FieldError("phoneNumber", "OCCUPIED", "Phone number has been registered by another account"));
    }

    if (!errors.isEmpty()) {
        throw FieldErrorsException.conflict(errors);
    }
}
```

#### Tests to update

**`AccountServiceTest`, 4 tests.** Add this helper:

```java
// The fields listed in the 409 that the action throws
private static List<FieldError> conflictFrom(ThrowingCallable action) {
    FieldErrorsException conflict = catchThrowableOfType(FieldErrorsException.class, action);
    assertThat(conflict.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    return conflict.getErrors();
}
```

New imports: `Assertions.catchThrowableOfType` (static), `ThrowableAssert.ThrowingCallable`, `java.util.List`, `HttpStatus` and `FieldErrorsException`.

| Test | Change |
|---|---|
| `storesAccountInItsCountryShardWithHashedPassword` | Only call `service.createAccount(...)`, without `assertThat(...).isEmpty()` |
| `takenIdentifierStopsBeforeTheShard` | `assertThat(conflictFrom(() -> service.createAccount(...)))` |
| `availabilityNamesOnlyTheTakenIdentifiers` | `assertThat(conflictFrom(() -> service.checkAccountIdentifierAvailability(...)))` |
| `registeredGoogleAccountAdvisesGoogleSignIn` | Same as the row above |

**`AuthControllerTest`, 6 tests.** Replace the `emailTaken()` helper:

```java
private static FieldErrorsException taken(String field) {
    return FieldErrorsException.conflict(List.of(new FieldError(field, "OCCUPIED", "taken")));
}
```

New imports: `Mockito.doThrow` (static) and `FieldErrorsException`. A method that returns `void` cannot use `when(...)`, so use `doThrow(...)`:

| Test | New setup |
|---|---|
| `takenIdentifierIsAConflict` | `doThrow(taken("email")).when(accountApi).checkAccountIdentifierAvailability(any(), any(), any(), any());` |
| `ssoSignInWithAPasswordAccountsEmailIsRejected` | Same as the row above |
| `ssoRegisterKeepsTheTokenWhenThePhoneIsTaken` | Same, with `taken("phoneNumber")` |
| `identifierTakenDuringCreationIsAlsoAConflict` | `doThrow(taken("email")).when(accountApi).createAccount(any());` |
| `ssoRegisterKeepsTheTokenWhenCreationFindsAConflict` | Same as the row above |
| `unexpectedFailureDoesNotLeakItsMessage` | `doThrow(new IllegalStateException("secret internal detail")).when(accountApi).createAccount(any());` |

**Tested:** all 133 tests pass with these changes, and 39 form register checks gave the same results before and after.

## Set aside

**Activation email (PP-REG-S03).** To be built as a separate flow. Points to settle then:

- Only form accounts need it. PP-REG-U02 says SSO registration does not need email validation, and the code already saves SSO accounts as verified.
- How a user gets a new link when the old one expires.
- What happens to an account that is never activated. It keeps its email and phone, so nobody else can use them.

**The service stops between the two writes.** The email and phone stay claimed without an account, and nothing is logged. The user then gets a 409. The gap is only a few milliseconds, so it is accepted for this project.

## How this was tested

- The 133 tests that existed before the audit passed on the old code. After the fixes, 135 tests pass: 10 were updated for fix 6 and 2 were added for fixes 3 and 4.
- About 45 requests were sent through the real controller, service and database code in a separate copy. 39 of them were repeated after the fixes, and only the answers that the fixes should change were different.
- About 1,370 sample phone numbers from all regions were checked. Each one gave a single stored form.
- The lost reply in fix 1 was simulated by raising a connection error right after the row was saved. Before the fix, every retry returned 500. Now the first retry returns 201.
- The example JSON in the API documentation was sent to the endpoint and gave the documented answers.

**Not covered:** these checks used in-memory H2 databases, not PostgreSQL. Run `docker compose down`, start the real services again and register one account to confirm.
