# Audit: refresh

| | |
|---|---|
| Endpoint | `POST /api/v1/auth/refresh` |
| Service | Account Service |
| Checked against | Provider Portal SRS v1.3, section 2.2 (Ultimo) |
| Date | 22 December 2026 |
| Code version | `feature/account-login`, commit `e7ee350` plus the uncommitted changes of that day, with the fixes of the other three audits |

**Result:** refreshing works and the new tokens hold what the SRS asks for. The problem was a short database failure, which logged the user out. The audit found three things. Numbers 1 and 3 were fixed on 22 December 2026. For number 2, the current behaviour was kept on purpose.

**Still open:** one test with a real Google login, real Redis, real PostgreSQL and a real browser (see [How this was tested](#how-this-was-tested)).

## Fixes

- [x] **1. Do not log the user out when a database fails for a moment.** The token was used up before the account was read.
- [x] **2. Decide whether a used token may work a little longer.** Decision: no, a refresh token works only once. No code change.
- [x] **3. Write the API documentation for this endpoint.** Required by TW-M01 and TW-U04.

## How the flow works

```mermaid
sequenceDiagram
    actor User
    participant Auth as AuthController and AuthService
    participant Redis as Account Redis
    participant Account as AccountService
    participant Shard as Country shard

    User->>Auth: POST /refresh with the refresh-token cookie
    opt No cookie
        Auth-->>User: 401
    end

    Auth->>Redis: Read the session of this token
    opt Unknown, expired or already used
        Auth-->>User: 401
    end
    Redis-->>Auth: Account ID and Google user ID

    Auth->>Account: Does this account still exist?
    Account->>Redis: Which shard holds it?
    Account->>Shard: Read the account
    opt The account is gone
        Auth-->>User: 401
    end

    Auth->>Redis: Use up the token (read and delete in one command)
    opt Another request used it first
        Auth-->>User: 401
    end

    Auth->>Auth: Create a new access token (15 minutes)
    Auth->>Redis: Save the session under a new refresh token (7 days)
    Auth-->>User: 200 with the access token, new refresh token in a cookie
```

The same flow as method calls:

| Step | Call | Gives back |
|---|---|---|
| 1 | `AuthController.refresh(cookie)` | `RefreshResponse` and the new cookie |
| 2 | `AuthService.refresh(refreshToken)` | `TokenPair`, or throws the 401 |
| 3 | `AuthTokenIssuer.findRefreshSession(token)` | `Optional<RefreshSession>`, empty means 401. The token stays usable |
| 4 | `AccountService.findLoginAccountById(accountId)` | `Optional<LoginAccount>`, empty means 401 |
| 5 | `AuthTokenIssuer.redeemRefreshToken(token)` | `Optional<RefreshSession>`, empty means 401. The token is used up |
| 6 | `AuthTokenIssuer.issueAccessToken(...)` and `issueRefreshToken(RefreshSession)` | The new tokens |

If the shard of an account is not in Redis, `AccountService` asks the Account Directory.

## Check against the SRS

| Requirement | Result | Notes |
|---|---|---|
| PP-LOGIN-U02: refresh without signing in again | Pass | A short database failure no longer ends the session (fix 1). A lost answer still does (fix 2) |
| PP-LOGIN-U02: short access token, longer refresh token | Pass | 15 minutes and 7 days |
| PP-LOGIN-U02: access tokens are JWE | Pass | A refreshed token is signed and encrypted like the first one |
| PP-LOGIN-U01: identity from the provider, user ID and role | Pass | The decrypted token holds the same `sub`, `role` and `googleSubject` as before the refresh |
| Evidence for 2.2.3: refresh works for local and SSO accounts | SSO passes | Password login is not built yet. A session written by hand for a form account worked too |
| PP-LOGIN-U03: go to the right shard, never scan | Pass | The rule is about login, but this flow follows it too |
| PP-LOGIN-U06: tell bad credentials from an outage | Pass | 401 and 500 |
| PP-LOGIN-M03: revoke on logout | Not built | See [Set aside](#set-aside) |
| BE-M05: return only what the frontend needs | Pass | The refresh token is only in the cookie |
| TW-M01, TW-U04: API documentation | Pass | Was missing (fix 3) |

Redis holds only a hash of each refresh token. A token in the cookie cannot be read by scripts on the page.

## Details of each fix

Each "Problem" describes the code before the fix.

### 1. Do not log the user out when a database fails for a moment

**Problem.** `refresh` first used up the token and only then read the account. If the database failed in between, the user got a 500, and the token was already gone:

| | Before | Now |
|---|---|---|
| The shard fails for a moment | 500 | 500 |
| The same token, once the shard works again | **401, must sign in again** | 200 |

During a longer database outage, everyone who refreshed in that time was logged out.

**Fix.** `refresh` in [AuthService.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/auth/AuthService.java) now finds the session without using up the token, reads the account, and only then uses up the token:

```java
@Override
public TokenPair refresh(String refreshToken) {
    // No cookie means there is nothing to refresh
    if (refreshToken == null || refreshToken.isBlank()) {
        throw sessionEnded();
    }

    // Look up the session, but keep the token for now: if reading the account fails, the user can try again
    Optional<RefreshSession> session = authTokenIssuer.findRefreshSession(refreshToken);
    if (session.isEmpty()) {
        throw sessionEnded();
    }

    // The account may have been deleted since the session began
    Optional<LoginAccount> account = accountExternalApi.findLoginAccountById(session.get().accountId());
    if (account.isEmpty()) {
        throw sessionEnded();
    }

    // Use up the token: it works only once, so only one of two simultaneous requests gets past this
    if (authTokenIssuer.redeemRefreshToken(refreshToken).isEmpty()) {
        throw sessionEnded();
    }

    // Issue the next pair
    return issueTokens(session.get());
}
```

The second check is needed. Two requests with the same token can both find the session, but only one can use up the token.

[AuthTokenIssuer.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/auth/AuthTokenIssuer.java) and [AuthTokenCache.java](../../Backend/services/roomscanner_accountservice/src/main/java/shrinejar/roomscanner_accountservice/auth/AuthTokenCache.java) each got a `findRefreshSession` method, which only reads. `redeemRefreshToken` and `takeRefreshSession` did not change.

**Tests added:** two in `AuthControllerTest`, and one in `AuthTokenCacheTest` which checks that finding a session does not delete it.

```java
// Two requests with the same token: both find the session, but only the first can use up the token
@Test
void refreshIsRejectedWhenAnotherRequestUsedTheTokenFirst() throws Exception {
    RefreshSession session = new RefreshSession(UUID.randomUUID(), "sub-lan");
    when(tokenIssuer.findRefreshSession("old-token")).thenReturn(Optional.of(session));
    when(accountApi.findLoginAccountById(session.accountId()))
        .thenReturn(Optional.of(new LoginAccount(session.accountId(), "lan@gmail.com", null, AuthProvider.GOOGLE, true)));
    when(tokenIssuer.redeemRefreshToken("old-token")).thenReturn(Optional.empty());

    mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "old-token")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.detail").value("Your session has ended. Please sign in again"))
        .andExpect(cookie().doesNotExist(REFRESH_COOKIE));

    verify(tokenIssuer, never()).issueAccessToken(any(), any());
    verify(tokenIssuer, never()).issueRefreshToken(any());
}

// The database is down for a moment: the user must not be logged out by that
@Test
void refreshKeepsTheTokenWhenTheAccountCannotBeRead() throws Exception {
    RefreshSession session = new RefreshSession(UUID.randomUUID(), "sub-lan");
    when(tokenIssuer.findRefreshSession("old-token")).thenReturn(Optional.of(session));
    when(accountApi.findLoginAccountById(session.accountId())).thenThrow(new QueryTimeoutException("database down"));

    mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(REFRESH_COOKIE, "old-token")))
        .andExpect(status().isInternalServerError());

    verify(tokenIssuer, never()).redeemRefreshToken(anyString());
}
```

**Tests changed:** the other refresh tests now set up `findRefreshSession` too. `refreshForADeletedAccountIsRejectedAndTheTokenStaysUsedUp` is now `refreshForADeletedAccountIsRejected`, because the token of a deleted account is no longer used up. It stays in Redis until it expires and is rejected every time.

### 2. Decide whether a used token may work a little longer

**Problem.** A token works exactly once, but the browser can need the old one again:

| What happens | Result |
|---|---|
| The answer never arrives, because the page is reloaded or the connection drops | 401, must sign in again |
| Two tabs refresh at the same time | One 200, one 401 |
| Redis fails after the token was used up and before the new one is saved | 500, then 401 |

**Decision (22 December 2026).** Keep single use. A used token stops working at once, also for someone who stole it. The cases above can therefore end in a new sign-in.

The alternative was to let a used token work for 30 more seconds. Okta offers the same and uses [30 seconds by default](https://developer.okta.com/docs/guides/refresh-tokens/main/). It was tried in a separate copy and solved all three cases.

**What the frontend must do because of this:**

- Send one refresh at a time, also across browser tabs, for example with `navigator.locks`. A waiting tab then uses the new cookie.
- Do not refresh on every page load, because reloading twice quickly can lose the answer.

### 3. Write the API documentation for this endpoint

**Problem.** [InternalAPIListings.md](../../Backend/docs/InternalAPIListings.md) described the other three endpoints, but not this one.

**Fix.** It now has the section "Refresh the session", with the request, the rules for the frontend, the responses and example JSON.

## Set aside

**Logout (PP-LOGIN-M03).** When it is built, it must delete the refresh session as well as revoke the access token. It must also clear the cookie with the same path (`/api/v1/auth`), or the browser keeps it.

**Moving an account to another shard (PP-PROFILE-U02).** The shard of each account is cached in Redis for 24 hours. In the test, a wrong entry made refresh answer 401 although the account existed. The profile edit must update that entry.

**The API Gateway.** It must let this endpoint through without a valid access token, because that token has usually expired. It must also pass the cookie on in both directions and keep the path, and allow credentials if the frontend runs on another origin.

**Where the cookie works.** Browsers accept it only over HTTPS or on `localhost`. A demo over plain HTTP on a network address, such as `http://192.168.1.5`, would not keep the user signed in. Older Safari versions [refuse it on `localhost` too](https://bugs.webkit.org/show_bug.cgi?id=231035).

**No longest session.** Every refresh gives 7 new days, so someone who comes back every week never has to sign in again. The SRS sets no limit.

**The Milestone 1 report** names the Redis key `refresh:{tokenId}`. In the code, that ID is the SHA-256 hash of the token.

## How this was tested

- The packaged service ran in a separate copy, with four H2 databases, a stand-in for Redis that requires the password and really lets keys expire, and a stand-in for Google.
- **Normal use:** a Google session refreshed 6 times in a row, a form account's session written by hand, and an expired session. Access tokens from sign-in and refresh were decrypted and compared.
- **Bad cookies:** missing, empty, unknown and very long values, an access token, a registration token and the hash of a valid token. None was accepted, and the valid token still worked afterwards.
- **At the same time:** 20 rounds with 2 requests and 20 rounds with 5 requests using one token, and 48 users with 3 refreshes each, 16 at a time.
- **Failures:** a lost answer, a failing shard, all databases stopped, Redis stopped, and Redis refusing to save. When Redis is stopped, the answer is a 500 after 2 s, and the token still works afterwards.
- **After the fixes were applied,** all 147 tests in the project pass, including 3 new ones. Each new test failed when the part it protects was removed. The scenarios above were repeated on the project's code. A failing database no longer ends the session, and one token still gives exactly one 200.
- **The example JSON** in the API documentation matches the real answers.

**Not covered:** a real Google login, real Redis, real PostgreSQL and a real browser. Docker was not running.
