# Audit: SSO register

| | |
|---|---|
| Endpoint | `POST /api/v1/auth/sso-register` |
| Service | Account Service |
| Checked against | Provider Portal SRS v1.3, section 2.1 (Ultimo) |
| Date | 22 December 2026 |
| Code version | `feature/account-login`, commit `e7ee350` plus the uncommitted changes of that day, with the form register and SSO sign-in fixes |

**Result:** the endpoint creates the right account in the right shard and meets the SRS. Only the API documentation was missing. The audit found five things to fix, all applied on 22 December 2026.

**Still open:** one test with a real Google login, real Redis and real PostgreSQL (see [How this was tested](#how-this-was-tested)).

## Fixes

- [x] **1. Report success when only the clean-up fails.** If Redis failed at the last step, the user got a 500 although the account existed.
- [x] **2. Protect Redis with a password.** Anyone who could write to Redis could create an account with any email.
- [x] **3. Do not say "another account" when an email or phone is taken.** After a double click, that account is the user's own. Only the wording changed.
- [x] **4. Report a missing registration token as `REQUIRED`.** It was reported as an expired sign-up.
- [x] **5. Write the API documentation for this endpoint.** Required by TW-M01 and TW-U04.

## How the flow works

```mermaid
sequenceDiagram
    actor User
    participant Auth as AuthController and AuthService
    participant Redis as Account Redis
    participant Account as AccountService
    participant Dir as Account Directory
    participant Shard as Country shard

    User->>Auth: POST /sso-register with the registration token
    Auth->>Auth: Clean up and check every field
    opt A field is missing or invalid
        Auth-->>User: 400 with the invalid fields, token kept
    end

    Auth->>Redis: Which Google user does this token belong to?
    opt Token is unknown, expired or used
        Auth-->>User: 400, sign in with Google again
    end
    Redis-->>Auth: Google user ID and email

    Auth->>Account: Are the email, phone and Google user free?
    Account->>Dir: Look up all three
    opt Already taken
        Auth-->>User: 409, token kept
    end

    Auth->>Account: Create the account without a password
    Account->>Dir: Claim the email, phone and Google user
    opt Another request claimed them first
        Auth-->>User: 409, token kept
    end
    Account->>Shard: Save the account
    opt The shard fails
        Account->>Dir: Remove the claim
        Auth-->>User: 500, token kept
    end

    Auth->>Redis: Delete the token
    Auth-->>User: 201 with an empty body
```

The same flow as method calls:

| Step | Call | Gives back |
|---|---|---|
| 1 | `AuthController.ssoRegister(SSORegisterForm)` | 201 with an empty body |
| 2 | `AuthService.ssoRegister(SSORegisterForm)` | Nothing, or throws |
| 3 | `normalize(SSORegisterForm)` and `validate(SSORegisterForm)` | The cleaned form, or throws the 400 |
| 4 | `AuthTokenCache.findSignUp(token)` | `Optional<GoogleIdentity>`, empty means 400 |
| 5 | `AccountService.checkAccountIdentifierAvailability(...)` | Nothing, or throws the 409 |
| 6 | `AccountService.createAccount(NewAccountRequest)` | Nothing, or throws the 409 |
| 7 | `AuthTokenCache.deleteSignUp(token)` | Nothing. A Redis failure here is only logged |

The email and the Google user ID always come from Redis, never from the request. The token is deleted last, so the user can correct a field and send the form again.

## Check against the SRS

| Requirement | Result | Notes |
|---|---|---|
| PP-REG-U01: one SSO provider for registration and login | Pass | Google. After registering, the same Google account signs in |
| PP-REG-U02: ask for the missing fields and save the profile | Backend passes | Phone, country, company name and address are required. The form itself belongs to the frontend, not built yet |
| PP-REG-U02: no local password | Pass | No password is stored, and the database refuses one for a Google account. See [Set aside](#set-aside) for the later endpoints |
| PP-REG-U02: no email validation | Pass | Saved as verified, because sign-in accepts only emails that Google has verified |
| PP-REG-U03: shard key and placement | Pass | VN, AU and other countries were each saved in their own shard, and the directory points to it |
| PP-REG-S01: only the listed fields, all required | Pass | Extra fields such as `email`, `role` and `password` are ignored |
| PP-REG-S02: reject duplicate email | Pass | Across form and Google accounts, and with requests at the same time |
| PP-REG-S04: country from a list | Backend passes | Accepts ISO country codes. Independent of the phone's dialing code |
| PP-REG-M03: phone rules | Pass | Same rules and stored form as form register |
| TW-M01, TW-U04: API documentation | Done for this endpoint | Fix 5 |

## Details of each fix

Each "Problem" describes the code before the fix. Line numbers are from that version too.

### 1. Report success when only the clean-up fails

**Problem.** Deleting the used token is the last step, after the account is saved. If Redis failed there, the whole request failed:

| | Before | After the fix |
|---|---|---|
| Answer | 500 "Please try again later" | 201 |
| The account | Saved | Saved |
| The user tries again | 409 "You already have an account" | Not needed |

The token does not have to be deleted. It expires by itself within 10 minutes, and until then it can only give a 409.

**Fix.** In [AuthService.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/auth/AuthService.java), line 109:

```diff
         // Removed only now, so a rejected phone number can be corrected and sent again
-        authTokenCache.deleteSignUp(form.registrationToken());
+        try {
+            authTokenCache.deleteSignUp(form.registrationToken());
+        } catch (DataAccessException e) {
+            // The account is saved, so this is still a success. The token expires by itself within 10 minutes
+            log.warn("Redis is unavailable, so a used registration token was not deleted: {}", e.getMessage());
+        }
```

Add the logger as the first field:

```java
private static final Logger log = LoggerFactory.getLogger(AuthService.class);
```

New imports: `org.slf4j.Logger`, `org.slf4j.LoggerFactory` and `org.springframework.dao.DataAccessException`.

`AccountService` already treats Redis the same way when it saves a route.

**Test added** in `AuthControllerTest` (new import: `org.springframework.dao.QueryTimeoutException`):

```java
@Test
void ssoRegisterSucceedsEvenWhenTheUsedTokenCannotBeDeleted() throws Exception {
    when(tokenCache.findSignUp("ticket")).thenReturn(Optional.of(LAN));
    doThrow(new QueryTimeoutException("Redis command timed out")).when(tokenCache).deleteSignUp("ticket");

    postJson("sso-register", validSSOForm()).andExpect(status().isCreated()).andExpect(content().string(""));
}
```

### 2. Protect Redis with a password

**Problem.** This endpoint trusts what it finds in Redis, because sign-in put it there after checking with Google. But `docker-compose.yml` opened Redis on port 6379 without a password. Unless a firewall blocked it, any computer on the same network could write to it.

In the test, a made-up identity was written straight into Redis:

1. `/sso-register` created an account for `owner@gmail.com`. Google was never asked.
2. When the real owner signed in with Google, they got a 409.

**Fix.** Redis now needs a password from `.env`, like the databases:

| File | Change |
|---|---|
| [docker-compose.yml](../../Backend/services/docker-compose.yml) | Redis starts with `--requirepass`. The Account Service and the health check get the same password |
| [application.properties](../../Backend/services/roomscanner_accountservice/src/main/resources/application.properties) | `spring.data.redis.password=${ACCOUNT_REDIS_PASS}` |
| `Backend/services/.env.example` | New line `ACCOUNT_REDIS_PASS=` |

**Every team member must add `ACCOUNT_REDIS_PASS` to their own `.env`.** Without it, Docker Compose stops with "Set ACCOUNT_REDIS_PASS in .env". When the service runs outside Docker, it needs the same variable.

There is no username to set, because Redis uses its built-in user `default`. The port stays open, as it does for the databases.

**Tested:** with the right password, every scenario works. With a wrong or empty one, sign-in fails with a 500, and the log gives the reason (`WRONGPASS` or `NOAUTH`).

### 3. Do not say "another account" when an email or phone is taken

**Problem.** Only one account is ever created, which is correct. But when a sign-up was sent twice, the second answer usually said "Email has been registered by another account" or "Phone number has been registered by another account". That account was the user's own.

**Decision:** change only the wording, not how taken identifiers are found.

**Fix.** Two messages in `throwIfTaken` in [AccountService.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/account/AccountService.java):

| Before | After |
|---|---|
| Email has been registered by another account | Email has already been registered |
| Phone number has been registered by another account | Phone number has already been registered |

Form register and SSO sign-in use the same messages, so they changed there too. The API documentation has the new text.

After a double click, the second request now gets one of these answers:

- "Email has already been registered"
- "You already have an account. Sign in with Google instead", plus "Phone number has already been registered"
- "Your sign-up has expired. Sign in with Google again", when the first request has already finished

### 4. Report a missing registration token as `REQUIRED`

**Problem.** Without a token, the endpoint asked Redis for the key `sso:registration:null` and answered "Your sign-up has expired". A mistake in the frontend then looked like an expired sign-up. `/sso-sign-in` already answers `REQUIRED` in the same case.

**Fix.** In [FieldFormatToolset.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/shared/helper/FieldFormatToolset.java), after `validateToken`:

```java
public static void validateRegistrationToken(String token, List<FieldError> errors) {
    missing(token, "registrationToken", errors);
}
```

In `AuthService`, it is called first in `validate(SSORegisterForm)`:

```java
FieldFormatToolset.validateRegistrationToken(form.registrationToken(), errors);
```

The form is now checked before Redis is asked, in the same order as in `formRegister` and `ssoSignIn`. The start of `ssoRegister` is now:

```java
// Normalize the form data
SSORegisterForm form = normalize(registerForm);

// Validate form data format
validate(form);

// The identity comes from what was stored at sign-in, never from the request
Optional<GoogleIdentity> stored = authTokenCache.findSignUp(form.registrationToken());
if (stored.isEmpty()) {
    throw rejected("registrationToken", "Your sign-up has expired. Sign in with Google again");
}
GoogleIdentity identity = stored.get();
```

**Side effect:** a user with an expired token and an invalid field hears about the field first.

**Test added** in `AuthControllerTest`:

```java
@ParameterizedTest
@NullAndEmptySource
@ValueSource(strings = "  ")
void ssoRegisterWithoutATokenIsRejectedBeforeRedisIsAsked(String token) throws Exception {
    Map<String, String> form = validSSOForm();
    form.put("registrationToken", token);

    postJson("sso-register", form)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.registrationToken.code").value("REQUIRED"));

    verifyNoInteractions(tokenCache, accountApi);
}
```

### 5. Write the API documentation for this endpoint

**Problem.** [InternalAPIListings.md](../../Backend/docs/InternalAPIListings.md) described form register and SSO sign-in, but not this endpoint.

**Fix.** The endpoint is now described there: request and response fields with their types, every status code, what the frontend must do, and example JSON.

## Set aside

**Password login must refuse Google accounts (PP-REG-U02).** They have no password hash. Check this again when password login and profile editing are built, so that neither can give a Google account a password.

**A directory row without an account.** If the service stops between the two writes, that Google user is told to sign in with Google, which then fails. The rare gap was already accepted in the form register audit.

**The user signs in again after registering.** This was decided earlier, so it is not listed as a problem. The API documentation tells the frontend about it.

**The Milestone 1 report uses other values.** Update them in the final report, or change the code:

| | Report | Code |
|---|---|---|
| Redis key for a Google sign-up | `sso-signup:{ticket}` | `sso:registration:{token}` |
| Where the Google user ID is stored | Provider Account and the directory | Only the directory |
| Rows in the directory | One per email, phone and Google user ID | One per account, with a column for each |

## How this was tested

- The packaged service ran in a separate copy, with four H2 databases, a stand-in for Redis and a stand-in for Google.
- **Accounts:** VN, AU and US accounts were compared in the directory and in all three shards, and a new account then signed in with Google.
- **Bad requests:** 14 token or body problems and 15 field problems. One registration token survived all 15 field problems and then created the account.
- **Changes after sign-in:** the email taken by a form account in the meantime, two tabs, and a Google email that changed.
- **At the same time:** 40 double clicks, 10 rounds of 8 requests with one token but different phones and countries, 8 users with one phone number, and 96 users, 16 at a time. There was never a second account for one user, and every directory row had its account in the right shard.
- **Outages:** a failing shard left nothing behind, and the same token worked afterwards. The same is true when Redis fails at the first step (500 after 2 s). With all databases stopped, the answer was a 500 after 5 s, and the token was kept.
- **After the fixes were applied,** all 144 tests in the project pass, including 4 new test cases. The scenarios above were repeated on the project's code, and only the answers that the fixes should change were different.
- **The new tests** fail on the old code, as they should.
- **The Redis password:** the stand-in for Redis refused every command without a login. Docker Compose reads the changed file correctly, and stops when the password is missing.
- **The example JSON** in the API documentation matched the real answers, including the two older examples with the new wording.

**Not covered:** a real Google login, real Redis and real PostgreSQL. Docker was not running.
