# Internal API listings

## Account Service

### Register with a form

`POST /api/v1/auth/form-register`

Creates a provider account with an email and a password. The account starts not activated, and the service emails an activation link to the address (see [Activate an account](#activate-an-account)). Until the account is activated, password sign-in answers `403`.

**Request body** (`application/json`)

Every field is a required `string`.

| Field | Rule |
|---|---|
| `email` | Fewer than 255 characters, one `@`. Letters, digits, `-` and `_`, with dots only in the domain |
| `phoneDialCode` | `+` and 1 to 4 digits, such as `+84` |
| `phoneNumber` | 1 to 12 digits, a real number for that dialing code. The leading `0` is optional |
| `country` | Country of residence, a two-letter ISO code such as `VN` |
| `companyName` | At most 100 characters on one line |
| `address` | At most 255 characters on one line |
| `password` | At least 8 characters (at most 72 bytes), with a number, an uppercase letter and a special character |
| `repeatPassword` | Same as `password` |

```json
{
  "email": "lan@example.com",
  "phoneDialCode": "+84",
  "phoneNumber": "0912345678",
  "country": "VN",
  "companyName": "Lan Homestay",
  "address": "12 Le Loi, District 1",
  "password": "Example#1",
  "repeatPassword": "Example#1"
}
```

**Responses**

| Status | When | Body |
|---|---|---|
| `201 Created` | The account was created | Empty |
| `400 Bad Request` | A field is missing or invalid | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `409 Conflict` | The email or phone number is already registered | Error with `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

The email is sent after the answer. If it cannot be sent, the answer is still `201`, because the account is saved. The user can then ask for a new one (see [Ask for the activation email again](#ask-for-the-activation-email-again)).

**Error body** (`application/problem+json`)

| Field | Type | Meaning |
|---|---|---|
| `title` | `string` | Name of the status |
| `status` | `number` | HTTP status code |
| `detail` | `string` | What went wrong |
| `errors` | `object` | One entry per rejected field, with the field name as the key |
| `errors.<field>.code` | `string` | `REQUIRED`, `INVALID_LENGTH`, `INVALID_FORMAT`, `INVALID_VALUE`, `UNKNOWN_VALUE`, `MISMATCH` or `OCCUPIED` |
| `errors.<field>.message` | `string` | Text to show next to the field |

Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "companyName": {
      "code": "REQUIRED",
      "message": "Required"
    },
    "repeatPassword": {
      "code": "MISMATCH",
      "message": "Passwords do not match"
    }
  }
}
```

Example `409`:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "The email or phone number is already registered.",
  "errors": {
    "email": {
      "code": "OCCUPIED",
      "message": "Email has already been registered"
    }
  }
}
```

### Activate an account

`POST /api/v1/auth/activate`

Activates an account that registered with the form, so it can sign in with a password. The link in the activation email opens the frontend page `/activate?token=...`, and the page sends that token here. Opening the link alone does not activate the account, because some email programs open links by themselves.

Accounts that registered with Google are already activated.

**Request body** (`application/json`)

| Field | Type | Rule |
|---|---|---|
| `token` | `string` | Required. The `token` from the link in the activation email |

```json
{
  "token": "jSJ_95W5-m81-n_VrAag0FBBT1DS9eeKIVHU_nt8Ddk"
}
```

The link works for 24 hours. It can be used more than once in that time, so opening it twice is not an error. After it expires, the user can ask for a new one (see [Ask for the activation email again](#ask-for-the-activation-email-again)).

**Responses**

| Status | When | Body |
|---|---|---|
| `204 No Content` | The account is activated, or already was | Empty |
| `400 Bad Request` | The token is missing (`REQUIRED`), or it is unknown or has expired (`INVALID_VALUE`) | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

The error body is the same as for form register. Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "token": {
      "code": "INVALID_VALUE",
      "message": "This activation link is invalid or has expired"
    }
  }
}
```

### Ask for the activation email again

`POST /api/v1/auth/resend-activation`

Emails a new activation link to an account that registered with the form and is not activated yet. The email goes to the address the account has, so the user can identify the account by its email or by its phone number, as at sign-in.

**Request body** (`application/json`)

Send either the email or the phone number. When both are sent, the email is used.

| Field | Type | Rule |
|---|---|---|
| `email` | `string` | Required without a phone number. Upper and lower case are the same |
| `phoneDialCode` | `string` | Required without an email, such as `+84` |
| `phoneNumber` | `string` | Required without an email. The leading `0` is optional |

```json
{
  "email": "lan@example.com"
}
```

**When no email is sent**

The answer is `204` in all of these cases too, so the frontend can show one message, such as "If your account still needs activation, we've sent a new link":

- there is no such account, it registered with Google, or it is already activated;
- this account was sent an email less than a minute ago;
- this account was already sent 5 emails within 24 hours. The count starts again 24 hours after the first of them.

The email from registration does not count. Links sent earlier keep working until they expire. The frontend should disable its button for a minute after each request.

**Responses**

| Status | When | Body |
|---|---|---|
| `204 No Content` | The request was handled. A new email is sent if the account needs one | Empty |
| `400 Bad Request` | A field is missing or invalid | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server. Trying again is safe | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

The error body is the same as for form register. Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "phoneDialCode": {
      "code": "REQUIRED",
      "message": "Required"
    }
  }
}
```

### Sign in with a password

`POST /api/v1/auth/form-sign-in`

Signs in a provider who registered with the form. Google accounts have no password and sign in with Google.

**Request body** (`application/json`)

Send the password with either the email or the phone number. When both are sent, the email is used.

| Field | Type | Rule |
|---|---|---|
| `email` | `string` | Required without a phone number. Upper and lower case are the same |
| `phoneDialCode` | `string` | Required without an email, such as `+84` |
| `phoneNumber` | `string` | Required without an email. The leading `0` is optional |
| `password` | `string` | Required |

With the email:

```json
{
  "email": "lan@example.com",
  "password": "Sample#Pass1"
}
```

With the phone number:

```json
{
  "phoneDialCode": "+84",
  "phoneNumber": "0912345678",
  "password": "Sample#Pass1"
}
```

**The lock**

Five wrong passwords in a row lock the account for 15 minutes. Attempts with the email and with the phone number count together, and they are forgotten after 60 seconds without a new one. During the lock, even the right password is refused. The lock ends by itself, and trying again does not make it longer. Users who are already signed in stay signed in.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The user is signed in | `accessToken`. The `refresh-token` cookie is set |
| `400 Bad Request` | A field is missing or invalid | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `401 Unauthorized` | There is no such account, the password is wrong, or it is a Google account | Error without `errors` |
| `403 Forbidden` | The password is right, but the account is not activated | Error without `errors` |
| `429 Too Many Requests` | This was the fifth wrong password, or the account is locked | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

**Response body** (`200`, `application/json`)

| Field | Type | Meaning |
|---|---|---|
| `accessToken` | `string` | Valid for 15 minutes |

The cookie is the same as after a Google login.

Example `200`:

```json
{
  "accessToken": "eyJjdHkiOiJKV1QiLCJlbmMi..."
}
```

Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "email": {
      "code": "INVALID_FORMAT",
      "message": "Invalid email format"
    },
    "password": {
      "code": "REQUIRED",
      "message": "Required"
    }
  }
}
```

Example `401`:

```json
{
  "title": "Unauthorized",
  "status": 401,
  "detail": "The email, phone number or password is incorrect"
}
```

Example `403`:

```json
{
  "title": "Forbidden",
  "status": 403,
  "detail": "Your account is not activated yet. Please open the link in the activation email"
}
```

Example `429`:

```json
{
  "title": "Too Many Requests",
  "status": 429,
  "detail": "Too many failed sign-ins. This account is locked for now. Please try again later"
}
```

### Sign in with Google

`POST /api/v1/auth/sso-sign-in`

Signs in a provider with a Google account. A new Google user gets a registration token for the sign-up form instead.

**Request body** (`application/json`)

| Field | Type | Rule |
|---|---|---|
| `token` | `string` | Required. The one-time `code` that Google added to the redirect address |

```json
{
  "token": "4/0AbCdEf"
}
```

**Before calling this endpoint, the frontend must:**

- create a random `state` value, send it to Google, and check that the same value comes back;
- use the same redirect address as the Account Service (`GOOGLE_REDIRECT_URI`);
- send each `code` only once. It works a single time.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The Google account is registered | `status` is `LOGGED_IN`. The `refresh-token` cookie is set |
| `200 OK` | The Google account is new | `status` is `REGISTRATION_REQUIRED`. No cookie |
| `400 Bad Request` | The token is missing (`REQUIRED`) or Google rejects it (`INVALID_VALUE`) | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `409 Conflict` | Another account already uses the email (`OCCUPIED`) | Error with `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | Google, a database or Redis cannot be reached or did not answer in time | Error without `errors` |

**Response body** (`200`, `application/json`)

| Field | Type | Meaning |
|---|---|---|
| `status` | `string` | `LOGGED_IN` or `REGISTRATION_REQUIRED` |
| `registrationToken` | `string` or `null` | Only for a new user. Send it to `/sso-register` within 10 minutes |
| `accessToken` | `string` or `null` | Only after a login. Valid for 15 minutes |
| `email` | `string` or `null` | Only for a new user. The Google email, to show in the sign-up form |

After a login, the refresh token is set as the cookie `refresh-token` (`HttpOnly`, `Secure`, `SameSite=Strict`, path `/api/v1/auth`, 7 days). Scripts on the page cannot read it.

Example `200`, registered user:

```json
{
  "status": "LOGGED_IN",
  "registrationToken": null,
  "accessToken": "eyJjdHkiOiJKV1QiLCJlbmMi...",
  "email": null
}
```

Example `200`, new user:

```json
{
  "status": "REGISTRATION_REQUIRED",
  "registrationToken": "Pal4X5Mafg2uVbYVueWltqCuWXQ9z7o1xv2_ncRx3PM",
  "accessToken": null,
  "email": "lan@gmail.com"
}
```

The error body is the same as for form register. Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "token": {
      "code": "INVALID_VALUE",
      "message": "Google sign-in failed. Please try again"
    }
  }
}
```

Example `409`:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "The email or phone number is already registered.",
  "errors": {
    "email": {
      "code": "OCCUPIED",
      "message": "Email has already been registered"
    }
  }
}
```

Example `503`:

```json
{
  "title": "Service Unavailable",
  "status": 503,
  "detail": "Google sign-in is temporarily unavailable. Please try again later"
}
```

### Register with Google

`POST /api/v1/auth/sso-register`

Creates an account for a new Google user. Call it after `/sso-sign-in` answered `REGISTRATION_REQUIRED`. The account has no password, and its email comes from Google, so do not send one.

**Request body** (`application/json`)

Every field is a required `string`.

| Field | Rule |
|---|---|
| `registrationToken` | From `/sso-sign-in`. Valid for 10 minutes and for one account |
| `phoneDialCode` | `+` and 1 to 4 digits, such as `+84` |
| `phoneNumber` | 1 to 12 digits, a real number for that dialing code. The leading `0` is optional |
| `country` | Country of residence, a two-letter ISO code such as `VN` |
| `companyName` | At most 100 characters on one line |
| `address` | At most 255 characters on one line |

```json
{
  "registrationToken": "Pal4X5Mafg2uVbYVueWltqCuWXQ9z7o1xv2_ncRx3PM",
  "phoneDialCode": "+84",
  "phoneNumber": "0912345678",
  "country": "VN",
  "companyName": "Lan Homestay",
  "address": "12 Le Loi, District 1"
}
```

**The frontend must:**

- ask the user to sign in with Google again after a `201`, because this endpoint does not log them in;
- go back to Google sign-in when `errors` contains `registrationToken`;
- show an error for `email` too, although the form has no email field;
- turn off the submit button while a request is running.

After any other `400`, a `409` for the phone number, a `500` or a `503`, the same registration token can be sent again until it expires.

**Responses**

| Status | When | Body |
|---|---|---|
| `201 Created` | The account was created | Empty |
| `400 Bad Request` | A field is missing or invalid, or the registration token is unknown, expired or already used (`INVALID_VALUE`) | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `409 Conflict` | The phone number or the Google email is already registered, or this Google user already has an account | Error with `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

The error body is the same as for form register. Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "registrationToken": {
      "code": "INVALID_VALUE",
      "message": "Your sign-up has expired. Sign in with Google again"
    }
  }
}
```

Example `409`:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "The email or phone number is already registered.",
  "errors": {
    "phoneNumber": {
      "code": "OCCUPIED",
      "message": "Phone number has already been registered"
    }
  }
}
```

### Refresh the session

`POST /api/v1/auth/refresh`

Gives a signed-in provider a new access token, without signing in again. It works the same after a Google login and after a password login.

**Request**

No body. The browser sends the `refresh-token` cookie by itself. When the API is on another origin than the page, the frontend must send the request with `credentials: "include"`.

**The frontend must:**

- send one refresh at a time, because each refresh token works only once. When several requests get a `401` together, they wait for the same refresh. Other browser tabs must wait too, for example with `navigator.locks`;
- go to the sign-in page when this endpoint answers `401`, and not refresh again;
- stay signed in when it answers `500` or `503`, and try again later.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The session is valid | `accessToken`. A new `refresh-token` cookie is set |
| `401 Unauthorized` | The cookie is missing, unknown, expired or already used, or the account no longer exists | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

**Response body** (`200`, `application/json`)

| Field | Type | Meaning |
|---|---|---|
| `accessToken` | `string` | The new access token. Valid for 15 minutes |

The new cookie has the same settings as after a login and is valid for 7 days. The old one stops working at once.

Example `200`:

```json
{
  "accessToken": "eyJjdHkiOiJKV1QiLCJlbmMi..."
}
```

Example `401`:

```json
{
  "title": "Unauthorized",
  "status": 401,
  "detail": "Your session has ended. Please sign in again"
}
```

### Sign out

`POST /api/v1/auth/sign-out`

Signs the provider out on this device. The access token stops working at once, the refresh cookie can no longer be used, and the browser deletes it. Other devices stay signed in.

The API Gateway revokes the access token, then passes the request on to the Account Service, which ends the session.

**Request**

No body. Send the tokens the frontend still has:

| Where | Value | Rule |
|---|---|---|
| `Authorization` header | `Bearer <access token>` | Optional |
| `refresh-token` cookie | The refresh token | Optional. The browser sends it by itself. When the API is on another origin than the page, send the request with `credentials: "include"` |

Signing out works with both tokens, with only one or with none, for example after the access token expired or when the user signs out a second time.

**What happens**

- **API Gateway:** if the access token is valid and not expired, the gateway lists it in its Revocation Redis as `revoked:{jti}` until it expires, and answers `401` for it from then on. A missing, invalid or expired token is skipped, because it cannot be used anyway.
- **Account Service:** deletes the refresh session, so `POST /refresh` answers `401` for that cookie.

Access tokens made earlier in the same session, before the last refresh, are not listed. Each of them stops working 15 minutes after it was made.

**The frontend must:**

- delete its copy of the access token after a `204`;
- show an error when this endpoint answers `500` or `503`, and let the user try again. The cookie is kept then, so signing out again is safe.

**Responses**

| Status | When | Body |
|---|---|---|
| `204 No Content` | Signed out. The response deletes the `refresh-token` cookie | Empty |
| `500 Internal Server Error` | Something failed in the Account Service | Error without `errors` |
| `503 Service Unavailable` | The API Gateway could not reach its Revocation Redis, or the Account Service could not reach its Redis | Error without `errors` |

Example request:

```http
POST /api/v1/auth/sign-out HTTP/1.1
Authorization: Bearer eyJjdHkiOiJKV1QiLCJlbmMi...
Cookie: refresh-token=...
```

The cookie in a `204` answer:

```http
Set-Cookie: refresh-token=; Path=/api/v1/auth; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Secure; HttpOnly; SameSite=Strict
```
