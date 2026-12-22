# Audit: SSO sign-in

| | |
|---|---|
| Endpoint | `POST /api/v1/auth/sso-sign-in` |
| Service | Account Service |
| Checked against | Provider Portal SRS v1.3, sections 2.1 and 2.2 (Ultimo) |
| Date | 21 December 2026 |
| Code version | `feature/account-login`, commit `e7ee350` plus the uncommitted changes of that day, with the form register fixes |

**Result:** signing in works and meets the SRS. The problems appeared when something the endpoint depends on failed: Redis, a database or Google. The audit led to three fixes, all applied on 21 December 2026.

**Still open:** one test with a real Google login, real Redis and real PostgreSQL (see [How this was tested](#how-this-was-tested)).

## Fixes

- [x] **1. Set time limits for Redis and the databases.** When Redis stopped, one sign-in hung for 2 minutes.
- [x] **2. Separate a bad token from a Google outage and from our own wrong settings.** Wrong settings looked like the user's mistake, and nothing was logged.
- [x] **3. Write the API documentation for this endpoint.** Required by TW-M01 and TW-U04.

## How the flow works

```mermaid
sequenceDiagram
    actor User
    participant Auth as AuthController and AuthService
    participant Google as Google
    participant Account as AccountService
    participant DB as Directory and shard
    participant Redis as Account Redis

    User->>Auth: POST /sso-sign-in with the token from Google
    opt Token is missing
        Auth-->>User: 400 REQUIRED
    end

    Auth->>Google: Redeem the token
    opt Google refuses it, or the identity cannot be trusted
        Auth-->>User: 400 INVALID_VALUE
    end
    Google-->>Auth: Google user ID and email

    Auth->>Account: Is there an account for this Google user ID?
    Account->>DB: Read the directory, then the one shard it names
    alt Account found
        Account->>Redis: Remember which shard holds it
        Auth->>Auth: Create the access token (15 minutes)
        Auth->>Redis: Save the refresh session (7 days)
        Auth-->>User: 200 LOGGED_IN, refresh token in a cookie
    else No account
        Auth->>Account: Is the email free?
        opt Email already used
            Auth-->>User: 409 OCCUPIED
        end
        Auth->>Redis: Save the Google identity (10 minutes)
        Auth-->>User: 200 REGISTRATION_REQUIRED with a registration token
    end
```

The same flow as method calls:

| Step | Call | Gives back |
|---|---|---|
| 1 | `AuthController.ssoSignIn(SSOSignInRequest)` | The response body and the cookie |
| 2 | `AuthService.ssoSignIn(SSOSignInRequest)` | `SSOSignInResult` |
| 3 | `validate(SSOSignInRequest)` | Nothing, or throws the 400 |
| 4 | `GoogleClient.redeemSSOToken(token)` | `Optional<GoogleIdentity>`, empty means 400 |
| 5 | `AccountService.findLoginAccountByGoogleSubject(subject)` | `Optional<LoginAccount>` |
| 6a | Found: `AuthTokenIssuer.issueAccessToken(...)` and `issueRefreshToken(RefreshSession)` | `TokenPair` |
| 6b | Not found: `AccountService.checkAccountIdentifierAvailability(...)` | Nothing, or throws the 409 |
| 7b | `AuthTokenIssuer.issueRegistrationToken(GoogleIdentity)` | The registration token |

## Check against the SRS

| Requirement | Result | Notes |
|---|---|---|
| PP-REG-U01: one SSO provider for registration and login | Pass | Google |
| PP-LOGIN-U01: return a JWE with identity from the provider, the user ID and the role | Pass | The decrypted token holds `sub` (user ID), `role` and `googleSubject` (Google's user ID) |
| PP-LOGIN-U02: short access token, longer refresh token | Pass | 15 minutes and 7 days. The refresh endpoint has its own audit |
| PP-LOGIN-U03: go to the right shard, never scan | Pass | The rule is about email and phone login, but this flow follows it too |
| PP-LOGIN-U06: fail fast, and tell bad credentials from an outage | Done in this service | Fixes 1 and 2. The circuit breaker itself belongs to the API Gateway, not built yet |
| PP-LOGIN-M03: revoke on logout | Not built | Each access token already has its own ID (`jti`), which logout can revoke |
| BE-M05: return only what the frontend needs | Pass | The refresh token is only in the cookie. The email is sent only to a new user |
| TW-M01, TW-U04: API documentation | Done for this endpoint | Fix 3 |

PP-REG-U02 (ask for the missing fields, no local password) belongs to the SSO register audit.

## Details of each fix

Each "Problem" describes the code before the fix. Line numbers are from that version too.

### 1. Set time limits for Redis and the databases

**Problem.** By default, every Redis command waits up to 60 seconds, and the connection pool waits 30 seconds for a database. A registered user needs Redis twice, so the two waits add up:

| What stopped | Before | After the fix |
|---|---|---|
| Redis, registered user | 500 after 120 s | 500 after 4 s |
| Redis, new user | 500 after 60 s | 500 after 2 s |
| Databases | 500 after 30 s | 500 after 5 s |

The request keeps one server thread busy while it waits. Tomcat has 200 by default, so enough waiting sign-ins would also block endpoints that do not use Redis, such as form register.

**Fix.** In [application.properties](../../Backend/services/roomscanner_accountservice/src/main/resources/application.properties), change line 25:

```properties
app.db.pool.connection-timeout-ms=5000
```

Then add these lines at the end of the file. Line 29 has no line break after it, so start on a new line:

```properties
# Fail fast when Redis is down; the default is to wait 60 seconds for every command
spring.data.redis.connect-timeout=2s
spring.data.redis.timeout=2s
```

The database limit applies to every endpoint, not only this one.

**Tested:** the times in the table were measured. After a short stop, sign-in worked again 2 seconds after Redis came back, without a restart. After a long stop it can take up to 30 seconds, because the service then tries to reconnect only that often.

### 2. Separate a bad token from a Google outage and from our own wrong settings

**Problem.** `GoogleClient` treats every 400 from Google as a bad token, and every other failure ends as a general 500:

| What happened | Before | After the fix |
|---|---|---|
| Token is wrong, expired or already used | 400, not logged | 400, Google's reason is logged |
| Our redirect address is wrong, or the client ID is empty | **400 "Please try again", not logged** | 500, logged |
| Our client secret or client ID is wrong | 500, logged | Same |
| Google is down, too slow or unreachable | **500** | 503 "Google sign-in is temporarily unavailable" |

The second row is easy to hit:

- The redirect address must be the same as the one the frontend used. It has two different defaults: `http://localhost:5173/...` in `application.properties` and `http://localhost/...` in `docker-compose.yml` and `.env.example`.
- `docker-compose.yml` starts the service even when `GOOGLE_CLIENT_ID` is empty.

In both cases every user is told to try again, and the log says nothing.

**Fix.** In [GoogleClient.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/auth/lib/GoogleClient.java), replace the `catch` block at line 65:

```java
} catch (HttpClientErrorException e) {
    // The token is wrong, expired or already used
    if (e.getResponseBodyAsString().contains("invalid_grant")) {
        log.warn("Google refused a sign-in token: {}", e.getMessage());
        return Optional.empty();
    }
    // Any other refusal means our own Google settings are wrong
    throw e;
} catch (RestClientException e) {
    // Google is down or too slow. A read timeout arrives here too
    log.warn("Google sign-in is unavailable: {}", e.toString());
    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is temporarily unavailable. Please try again later");
}
```

Add the logger as the first field. `Logger` and `LoggerFactory` are already imported:

```java
private static final Logger log = LoggerFactory.getLogger(GoogleClient.class);
```

New imports: `HttpStatus`, `RestClientException` and `ResponseStatusException`.

- **Keep the order of the two `catch` blocks.** `HttpClientErrorException` is a kind of `RestClientException`, so it must come first.
- **Do not catch only `ResourceAccessException`.** In the test, a slow answer from Google arrived as a plain `RestClientException`.
- **Google's reason is logged for a refused token too.** Some reports say Google can also answer `invalid_grant` when the redirect address is wrong. The log line then helps to find it.

**Tests to add** in `GoogleClientTest`:

```java
// Our redirect address or client id is wrong: trying again cannot help the user
@ParameterizedTest
@ValueSource(strings = { "redirect_uri_mismatch", "invalid_request" })
void wrongGoogleSettingsAreOurFaultSoTheyAreThrown(String error) {
    google.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
        .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"" + error + "\"}"));

    assertThatThrownBy(() -> client.redeemSSOToken("the-code"))
        .isInstanceOf(HttpClientErrorException.BadRequest.class);
}

@ParameterizedTest(name = "{0}")
@MethodSource("outages")
void aGoogleOutageIsServiceUnavailable(String name, ResponseCreator outage) {
    google.expect(requestTo(TOKEN_URL)).andRespond(outage);

    assertThatThrownBy(() -> client.redeemSSOToken("the-code"))
        .isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
}

static Stream<Arguments> outages() {
    return Stream.of(
        Arguments.of("Google answers 500", withStatus(HttpStatus.INTERNAL_SERVER_ERROR)),
        Arguments.of("Google answers 503", withStatus(HttpStatus.SERVICE_UNAVAILABLE)),
        Arguments.of("no connection or no answer in time", withException(new SocketTimeoutException("Read timed out"))));
}
```

New imports: `MockRestResponseCreators.withException` (static), `java.net.SocketTimeoutException`, `ValueSource`, `ResponseCreator` and `ResponseStatusException`.

The comment on `AuthController.ssoSignIn` also lists the new 503.

**Tested:** all 140 tests pass, 135 existing and 5 new. No existing test changed.

### 3. Write the API documentation for this endpoint

**Problem.** [InternalAPIListings.md](../../Backend/docs/InternalAPIListings.md) described only form register.

**Fix.** The endpoint is now described there: request and response fields with their types, every status code, the cookie, what the frontend must do first, and example JSON.

## Set aside

**The frontend must check `state`.** Without it, someone could sign a victim in to the wrong account. The backend cannot see this value, so it is written in the API documentation (fix 3). The frontend must also send each code only once. React's Strict Mode runs effects twice during development, which would send it twice, and one of the two requests would fail.

**The circuit breaker (PP-LOGIN-U06, BE-U08).** It belongs to the API Gateway. When it is built, a Google outage must not also stop password login.

**A directory row without an account.** If the service stopped between the two writes of a registration, that Google user gets a 409 that says "You already have an account. Sign in with Google instead", which they just did. The rare gap was already accepted in the form register audit. Here it is at least logged, with the account ID.

**Someone registers with another person's Gmail address.** Form accounts are not activated yet, so the real owner's Google sign-in gets a 409. The activation email flow has to decide when such an account loses the email.

**The Milestone 1 report uses other values.** Update them in the final report, or change the code:

| | Report | Code |
|---|---|---|
| Redis key for a Google sign-up | `sso-signup:{ticket}` | `sso:registration:{token}` |
| Cached shard routes | No expiry | 24 hours |
| Role | `PROVIDER` | `USER` |

## How this was tested

- The packaged service ran in a separate copy, with four H2 databases, a stand-in for Redis and a stand-in for Google. The stand-ins could be stopped, slowed down or made to answer with errors.
- **Sign-in cases:** new user, registered user, changed Google email, email used by another account, and a token used twice.
- **Bad requests:** 11 bodies with a missing, empty or badly formed token. None of them reached Google.
- **Untrusted identities:** wrong issuer, wrong audience, expired, email not verified, no email and no user ID. All were rejected with 400.
- **Load:** 64 sign-ins, 16 at a time, all returned 200 with 64 different access tokens.
- **The access token** was decrypted to check what it holds.
- **After the fixes were applied,** the outage cases were run again on the project's code, and the example JSON in the API documentation matched the real answers.
- **Google's real endpoint** was called twice with made-up values: an empty client ID gives 400 `invalid_request`, and an unknown one gives 401 `invalid_client`.

**Not covered:** a real Google login, real Redis and real PostgreSQL. Docker was not running, and a real login needs your Google credentials and a browser.
