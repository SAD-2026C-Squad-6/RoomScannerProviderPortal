# Internal API listings

REST endpoints the Provider Portal's services offer to the provider web app. Each service has its own section.

- [Account Service](#account-service)
- [Catalogue and Search Service](#catalogue-and-search-service)
- [Booking and Payment Service](#booking-and-payment-service)

---

## Account Service

### Register with a form

`POST /api/v1/auth/form/register`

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

`POST /api/v1/auth/activate/resend`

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

`POST /api/v1/auth/form/signin`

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

`POST /api/v1/auth/sso/google/signin`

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
| `registrationToken` | `string` or `null` | Only for a new user. Send it to `/sso/google/register` within 10 minutes |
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

`POST /api/v1/auth/sso/google/register`

Creates an account for a new Google user. Call it after `/sso/google/signin` answered `REGISTRATION_REQUIRED`. The account has no password, and its email comes from Google, so do not send one.

**Request body** (`application/json`)

Every field is a required `string`.

| Field | Rule |
|---|---|
| `registrationToken` | From `/sso/google/signin`. Valid for 10 minutes and for one account |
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

`POST /api/v1/auth/signout`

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
POST /api/v1/auth/signout HTTP/1.1
Authorization: Bearer eyJjdHkiOiJKV1QiLCJlbmMi...
Cookie: refresh-token=...
```

The cookie in a `204` answer:

```http
Set-Cookie: refresh-token=; Path=/api/v1/auth; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Secure; HttpOnly; SameSite=Strict
```

### Read the profile

`GET /api/v1/account/me`

Returns the signed-in provider's own profile.

**Request**

No body.

| Where | Value | Rule |
|---|---|---|
| `Authorization` header | `Bearer <access token>` | Required |

**Who is calling:** this call and the four after it need a signed-in provider. The API Gateway checks the access token and passes the provider's ID on to the Account Service in the header `X-Provider-Id`. It drops an `X-Provider-Id` that the client sends itself. Only when calling the Account Service directly, for example in a local test, send that header yourself.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The profile was found | The profile |
| `401 Unauthorized` | The access token is missing, invalid, expired or signed out | Error without `errors` |
| `404 Not Found` | The account no longer exists | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

**The profile** (`200`, `application/json`)

| Field | Type | Meaning |
|---|---|---|
| `id` | `string` | The provider's ID |
| `email` | `string` | Cannot be changed |
| `phoneDialCode` | `string` | Such as `+84` |
| `phoneNumber` | `string` | Without the leading `0` |
| `country` | `string` | A two-letter ISO code such as `VN` |
| `companyName` | `string` | |
| `address` | `string` | |
| `providerType` | `string` or `null` | `RESORT`, `HOTEL`, `MOTEL_HOSTEL` or `HOMESTAY`. `null` until the provider chooses one |
| `logoUrl` | `string` or `null` | Address of the logo. `null` until one is uploaded |
| `authProvider` | `string` | `LOCAL` when registered with the form, `GOOGLE` when registered with Google |
| `version` | `number` | Send it back with an edit (see [Edit the profile](#edit-the-profile)) |

Example `200`:

```json
{
  "id": "9daf4ec4-f022-5c60-857c-7075316d9512",
  "email": "lan@example.com",
  "phoneDialCode": "+84",
  "phoneNumber": "912345678",
  "country": "VN",
  "companyName": "Lan Homestay",
  "address": "12 Le Loi, District 1",
  "providerType": null,
  "logoUrl": null,
  "authProvider": "LOCAL",
  "version": 1
}
```

Example `401`:

```json
{
  "title": "Unauthorized",
  "status": 401,
  "detail": "Please sign in again."
}
```

Example `404`:

```json
{
  "title": "Not Found",
  "status": 404,
  "detail": "This account no longer exists"
}
```

### Edit the profile

`PATCH /api/v1/account/me`

Changes the signed-in provider's profile. Send only the fields that change. The `Authorization` header is the same as in [Read the profile](#read-the-profile).

**Request body** (`application/json`)

| Field | Type | Rule |
|---|---|---|
| `version` | `number` | Required. The `version` of the profile the provider was looking at |
| `phoneDialCode` | `string` | Optional. Same rule as in [Register with a form](#register-with-a-form) |
| `phoneNumber` | `string` | Optional. Same rule as in registration |
| `country` | `string` | Optional. Same rule as in registration |
| `companyName` | `string` | Optional. Same rule as in registration |
| `address` | `string` | Optional. Same rule as in registration |
| `providerType` | `string` | Optional. `RESORT`, `HOTEL`, `MOTEL_HOSTEL` or `HOMESTAY` |

- A field that is left out or `null` keeps its value, so a field cannot be emptied, and a chosen `providerType` can only be replaced by another one.
- Any other field is ignored. The email cannot be changed, and the logo has [its own call](#upload-the-logo).
- A new phone number works for sign-in at once, and the old one stops working.

```json
{
  "companyName": "Lan Homestay",
  "providerType": "HOMESTAY",
  "version": 1
}
```

**The version**

Every saved change raises `version` by 1: an edit, a new logo and a PMS payment. If the profile was changed since the provider loaded it, the answer is `409` with `version` in `errors`, and nothing is saved. Read the profile again, show it, and let the provider try again. When the request changes nothing, the answer is `200` with the same `version`.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The profile was saved, or nothing changed | The whole profile, as in [Read the profile](#read-the-profile), with the new `version` |
| `400 Bad Request` | A field is invalid, or `version` is missing | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON, a field has the wrong type, or `providerType` is not one of the four values | Error without `errors` |
| `401 Unauthorized` | The access token is missing, invalid, expired or signed out | Error without `errors` |
| `404 Not Found` | The account no longer exists | Error without `errors` |
| `409 Conflict` | The profile was changed in the meantime (`version`), or another account has the phone number (`phoneNumber`) | Error with `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

The error body is the same as in registration, with one more code: `OUTDATED`, for `version`.

Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "phoneNumber": {
      "code": "INVALID_VALUE",
      "message": "Not a valid phone number for this dialing code"
    }
  }
}
```

Example `409`, the profile was changed in the meantime:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "The profile was changed in the meantime. Reload it and try again.",
  "errors": {
    "version": {
      "code": "OUTDATED",
      "message": "This is not the latest version"
    }
  }
}
```

Example `409`, the phone number is taken:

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

### Upload the logo

`PUT /api/v1/account/me/logo`

Sets or replaces the signed-in provider's logo. The `Authorization` header is the same as in [Read the profile](#read-the-profile).

**Request body** (`multipart/form-data`)

| Part | Rule |
|---|---|
| `file` | Required. A JPEG or PNG image of at most 5 MB. The content decides the type, not the file name |

The logo is kept in Cloudinary as WebP. It is made to fit in 256 × 256 pixels, keeps its shape, and a small image is not enlarged. Every upload gets a new address, so browsers never show the old logo. The old image is deleted.

No `version` is needed, but the upload raises it. Use the `version` of the answer for the next edit.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The logo was saved | The whole profile, as in [Read the profile](#read-the-profile), with the new `logoUrl` and `version` |
| `400 Bad Request` | The file is empty (`REQUIRED`) or damaged (`INVALID_VALUE`) | Error with `errors` |
| `400 Bad Request` | There is no part named `file` | Error without `errors` |
| `401 Unauthorized` | The access token is missing, invalid, expired or signed out | Error without `errors` |
| `404 Not Found` | The account no longer exists | Error without `errors` |
| `409 Conflict` | The profile was changed during the upload (`version`). The new logo was not saved | Error with `errors` |
| `413 Content Too Large` | The file is over 5 MB | Error without `errors` |
| `415 Unsupported Media Type` | The file is not a JPEG or PNG image | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | Cloudinary, a database or Redis cannot be reached or did not answer in time, or Cloudinary is not set up. Sending the request again later is safe | Error without `errors` |

Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "file": {
      "code": "INVALID_VALUE",
      "message": "The image is damaged"
    }
  }
}
```

Example `415`:

```json
{
  "title": "Unsupported Media Type",
  "status": 415,
  "detail": "The logo must be a JPEG or PNG image"
}
```

### Read the PMS subscription

`GET /api/v1/account/me/subscription`

Returns the state and the price of the signed-in provider's PMS subscription.

**Request**

No body. The `Authorization` header is the same as in [Read the profile](#read-the-profile).

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | Always for an existing account, also when it never paid | The subscription |
| `401 Unauthorized` | The access token is missing, invalid, expired or signed out | Error without `errors` |
| `404 Not Found` | The account no longer exists | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server | Error without `errors` |
| `503 Service Unavailable` | A database or Redis cannot be reached or did not answer in time. Sending the request again later is safe | Error without `errors` |

**Response body** (`200`, `application/json`)

| Field | Type | Meaning |
|---|---|---|
| `status` | `string` | `NONE`: never paid. `ACTIVE`: paid and not over yet. `EXPIRED`: the paid time is over |
| `periodStart` | `string` or `null` | When the paid time started, in UTC. `null` until the first payment |
| `periodEnd` | `string` or `null` | When the paid time ends, in UTC. `null` until the first payment |
| `price.amount` | `number` | Price of one year in whole cents, so `20000` is $200.00 |
| `price.currency` | `string` | `USD` |

Example `200`:

```json
{
  "status": "ACTIVE",
  "periodStart": "2026-12-27T07:59:35Z",
  "periodEnd": "2027-12-27T07:59:35Z",
  "price": {
    "amount": 20000,
    "currency": "USD"
  }
}
```

### Buy the PMS subscription

`POST /api/v1/account/me/subscription/checkout`

Creates a Stripe payment page for one year of the PMS subscription. It is one payment, and nothing renews by itself. The `Authorization` header is the same as in [Read the profile](#read-the-profile).

**Request body** (`application/json`)

| Field | Type | Rule |
|---|---|---|
| `returnUrl` | `string` | Required. The page that Stripe sends the provider back to. It must be a page of the Provider Portal: same scheme, host and port as the service's `FRONTEND_URL` |

```json
{
  "returnUrl": "http://localhost/profile"
}
```

**The frontend must:**

- open `checkoutUrl` in the same tab. The provider pays there and never types a card number in the portal;
- read `status` in the address when the provider comes back. Stripe returns to `returnUrl` with `status=success` or `status=cancelled` added;
- not take `status=success` as proof of the payment. The subscription starts only when [Stripe's message](#receive-stripes-payment-message) arrives, which can be a moment later. Read the subscription again until it is `ACTIVE`.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The payment page is ready | `checkoutUrl` |
| `400 Bad Request` | `returnUrl` is missing (`REQUIRED`) or not a page of the portal (`INVALID_VALUE`) | Error with `errors` |
| `400 Bad Request` | The body is not valid JSON or a field has the wrong type | Error without `errors` |
| `401 Unauthorized` | The access token is missing, invalid, expired or signed out | Error without `errors` |
| `404 Not Found` | The account no longer exists | Error without `errors` |
| `409 Conflict` | The subscription is already active | Error without `errors` |
| `500 Internal Server Error` | Something failed on the server, or Stripe refused the request | Error without `errors` |
| `503 Service Unavailable` | Stripe, a database or Redis cannot be reached or did not answer in time, or Stripe is not set up. Sending the request again later is safe | Error without `errors` |

**Response body** (`200`, `application/json`)

| Field | Type | Meaning |
|---|---|---|
| `checkoutUrl` | `string` | Address of Stripe's payment page |

Example `200`:

```json
{
  "checkoutUrl": "https://checkout.stripe.com/c/pay/cs_test_..."
}
```

Example `400`:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Some fields are invalid.",
  "errors": {
    "returnUrl": {
      "code": "INVALID_VALUE",
      "message": "Must be a page of the Provider Portal"
    }
  }
}
```

Example `409`:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "The PMS subscription is already active"
}
```

### Receive Stripe's payment message

`POST /api/v1/account/stripe/webhook`

Stripe calls this endpoint after a payment. **The frontend never calls it.** It needs no access token, because the signature proves that the message comes from Stripe.

**Request**

| Where | Value | Rule |
|---|---|---|
| `Stripe-Signature` header | Stripe's signature of the body | Required. Checked with `STRIPE_WEBHOOK_SECRET`, and refused when it is more than 5 minutes old |
| Body | Stripe's event, as JSON | Must arrive exactly as Stripe sent it, because the signature covers every byte |

**What happens**

- A paid checkout of the PMS subscription (`checkout.session.completed` or `checkout.session.async_payment_succeeded`) adds one year. The year starts at the payment, or at the end of the current paid time if that is later.
- Each payment counts once. Stripe can send the same message again, and a repeated one changes nothing.
- Any other genuine message is answered with `200` and ignored: another event, an unpaid checkout, a payment for something else, or an amount that is not the price.

**Responses**

| Status | When | Body |
|---|---|---|
| `200 OK` | The payment was counted, was already counted, or the message is not about a PMS payment | Empty |
| `400 Bad Request` | The signature is missing, wrong or too old | Error without `errors` |
| `500 Internal Server Error` | The payment could not be added, for example because the account no longer exists. Stripe sends the message again later | Error without `errors` |
| `503 Service Unavailable` | A database cannot be reached or did not answer in time, or `STRIPE_WEBHOOK_SECRET` is not set. Stripe sends the message again later | Error without `errors` |

**To test on your own computer**, where Stripe cannot reach the service, start the Stripe CLI container, which passes the messages on: `docker compose --profile stripe up -d`.

---

## Catalogue and Search Service

Branches, rooms, amenities and room images. Price, quantity, availability and discounts belong to Booking and payment.

- **Contract:** [SwaggerHub](https://app.swaggerhub.com/apis-docs/rmit-271/roomscanner-provider-portal-frontend-api/1.0.0-draft) has every request and reply with examples. This page covers how the service behaves and where it still differs from the contract.
- **Local address:** `http://localhost:8081`. Once the API Gateway exists, call the gateway instead. The paths are the same.
- **Who is calling:** every endpoint except `GET /reference-data` needs the header `X-Provider-Id: <provider UUID>`. The gateway will set it from the signed-in account; until then, send it yourself.
- **Format:** JSON, except image upload (`multipart/form-data`).
- **Tracing a call:** send `X-Correlation-Id` (up to 64 letters, digits, `.`, `_`, `:` or `-`) and every log line of that request carries it. Without one, the service makes one. Either way the reply returns it in the same header, so an error in the frontend can be matched to the service's log.

### Endpoints

Every path starts with `/api/v1/catalogue`, except [search](#search) and [ratings](#ratings).

| Method | Path | What it does | Success |
|---|---|---|---|
| GET | `/reference-data` | Choices for the forms: provider categories, room types, amenities, cities | 200 |
| POST | `/branches` | Create a branch | 201 |
| GET | `/branches` | List my branches, oldest first | 200 |
| GET | `/branches/{branchId}` | One branch | 200 |
| PUT | `/branches/{branchId}` | Edit a branch (not in the contract yet) | 200 |
| POST | `/branches/{branchId}/rooms` | Create a room as a draft | 201 |
| GET | `/rooms` | List my rooms, oldest first. `branchId` and `status` narrow the list | 200 |
| GET | `/rooms/{roomId}` | One room | 200 |
| PATCH | `/rooms/{roomId}` | Change the name, type, capacity or amenities | 200 |
| POST | `/rooms/{roomId}/archive` | Ask for the room to be archived | 202, or 200 if it already is |
| GET | `/archived-rooms` | List my archived rooms, latest first | 200 |
| GET | `/archived-rooms/{roomId}` | One archived room | 200 |
| POST | `/rooms/{roomId}/images` | Upload one image | 201 |
| GET | `/rooms/{roomId}/images` | A room's images in order (not in the contract yet) | 200 |
| PUT | `/rooms/{roomId}/images/order` | Reorder the images | 200 |
| DELETE | `/rooms/{roomId}/images/{imageId}` | Delete an image | 200 |

### Search

`GET /api/v1/search` finds the signed-in provider's own rooms that are on sale, with its rating from CP. It never shows another provider's rooms.

| Query parameter | Meaning |
|---|---|
| `term` | Up to 100 characters. Matches the company name, room types and amenities, ignoring case and accents |
| `cityId`, `providerType`, `roomType`, `guests` | Only rooms in that city, of that provider type (`Hotel`), of that room type, and for at least that many guests |
| `amenities` | Repeat it for several: `amenities=FREE_WIFI&amenities=KITCHEN`. One match is enough, more matches come first |
| `checkIn`, `checkOut` | Send both or neither. `checkIn` is today or later in the city, and a stay is at most 30 nights |
| `cursor`, `limit` | The next page, as in [lists](#lists). `limit` counts rooms |

```json
{
  "providers": [{
    "providerId": "d62fcc9a-b1cf-45b0-af13-51c92923ad76",
    "name": "Saigon Riverside Hotel",
    "logoUrl": null,
    "type": "Hotel",
    "amenities": ["FREE_WIFI", "KITCHEN"],
    "roomTypes": ["DOUBLE"],
    "roomSummaries": [{
      "roomId": "b8293794-b070-4702-803b-9a9503bdcb04",
      "name": "Riverside Double",
      "roomType": "DOUBLE",
      "branchId": "a5de76ca-d004-4db9-a6b2-156727258c42",
      "branchName": "Riverside",
      "amenities": ["FREE_WIFI", "KITCHEN"],
      "quantityAvailable": 3,
      "pricePerNight": { "amount": 9500, "currency": "USD" }
    }],
    "rating": {
      "overall": { "average": 4.5, "count": 2 },
      "comments": [{ "reviewId": "review-1842", "overallStars": 5, "comment": "Quiet room and a quick check-in.", "createdAt": "2026-12-11T04:30:00Z" }]
    }
  }],
  "nextCursor": null
}
```

- `providers` holds one entry, the caller, or none when no room fits. Best match first.
- **With dates**, `quantityAvailable` is what is free on every night, and full rooms are left out. **Without dates**, it is every room of that kind.
- **Price not known right now:** `quantityAvailable` and `pricePerNight` are `null`, and `availabilityStatus` is `CHECK_AVAILABILITY`.
- **CP doesn't answer:** the rooms still come, with `"rating": { "status": "UNAVAILABLE" }`. Nobody has rated yet: a `count` of 0 and an `average` of `null`.
- **It can take up to 18 seconds** when CP is silent, like [ratings](#ratings). The frontend and the API Gateway need the same 20 seconds for this path.

### Ratings

`GET /api/v1/ratings` returns the signed-in provider's own ratings and comments. CP owns them: every call asks CP, nothing is stored, and the numbers are shown exactly as CP sends them.

| Query parameter | Meaning |
|---|---|
| `scope` | The parts wanted, separated by commas: `OVERALL`, `SERVICE`, `FRIENDLINESS`, `ROOM`. Leave it out for all of them. A part that isn't asked for is `null`, and the comments come with `OVERALL` |
| `commentsCursor` | The `commentsCursor` of the previous reply, for the next comments |

- **A provider without reviews** gets 200 with a `count` of 0 and an `average` of `null`. Show it as "no ratings yet", not as 0 stars.
- **CP doesn't answer, or can't:** 503 `RATINGS_UNAVAILABLE`. Show "Ratings are unavailable right now." with a button to try again.
- **An old or broken `commentsCursor`:** 400 `INVALID_REQUEST`, with `commentsCursor` in `details`. Start again without it.
- **It can take up to 18 seconds** when CP is silent, because the service asks 4 times first. The API Gateway's timeout for this path must be longer than that, for example 20 seconds.

### Where it differs from the contract

Added here, still to be added to the contract:

- Editing a branch, listing a room's images, and the `Idempotency-Key` header.
- `activeRoomCount` on a branch, and `current` on a conflict.
- 409 when archiving a draft, or when deleting an image of a room that isn't active.
- In search: `name`, `branchId`, `branchName` and `amenities` on each room, and `comments` in the rating. The contract also says it searches every provider; here a provider only finds its own rooms (PP-SEARCH-S02).

In the contract, but not complete here yet:

- `providerCategory` is `null` until the provider's profile arrives from the Account Service (#106).
- `thumbnailUrl` and `fullUrl` are `https://` links only when the service runs with Cloudinary. Without it they are paths on this service, so add the gateway's address in front. See [Image files](#image-files).
- `sellable` on `GET /rooms/{roomId}` comes from Booking and payment's read model (below). It is `null`, with `sellableStatus: UNAVAILABLE`, for a room that isn't `ACTIVE`, or when the read model has no price for it or doesn't answer.

### Room status

| `status` | Meaning |
|---|---|
| `DRAFT` | Waiting for Booking and payment, or refused by it (see `statusReason`) |
| `ACTIVE` | Live, and the only status that can be edited |
| `ARCHIVE_PENDING` | Show as "Archiving" |

An archived room has no status. It leaves `/rooms` and moves to `/archived-rooms`.

### Lists

Lists come in pages: `{ "items": [...], "nextCursor": "..." }`. Send `nextCursor` back as `cursor` to get the next page, until it is `null`. `limit` is 1 to 50, and 20 if you leave it out.

### Errors

`details` lists the fields at fault, and is empty when no single field is. `current` holds the latest data on a conflict.

```json
{
  "code": "VERSION_CONFLICT",
  "message": "The room cannot be changed in its current state.",
  "details": [
    { "field": "version", "issue": "The room was changed since you read it" }
  ],
  "current": { "roomId": "12dc8fa4-319a-45a5-a25b-cf561cb19970", "name": "Suite", "version": 3 }
}
```

`current` is the whole branch or room; it is shortened here.

| HTTP | `code` | When |
|---|---|---|
| 400 | `INVALID_REQUEST` | Broken JSON, a value of the wrong type, a bad query parameter, or an upload without a file. Also used for a wrong method (405) |
| 401 | `UNAUTHORIZED` | No `X-Provider-Id` header |
| 404 | `NOT_FOUND` | It doesn't exist, or it belongs to another provider |
| 409 | `VERSION_CONFLICT` | Old `version`, the room's status doesn't allow the change, or an `Idempotency-Key` reused for a different request |
| 409 | `IMAGE_LIMIT_REACHED` | The room already has 10 images |
| 413 | `PAYLOAD_TOO_LARGE` | The image is over 5 MB |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | The file isn't a JPEG or PNG, or it is damaged |
| 422 | `INVALID_REQUEST` | A field is missing, out of range, or not one this request takes |
| 503 | `RATINGS_UNAVAILABLE` | CP didn't give the ratings. Try again later |
| 500, 503 | `SERVICE_UNAVAILABLE` | Our fault, or the database or image storage is down (503, try again) |

### Editing and `version`

Every edit to a branch or room, and every image reorder, must send the `version` you last read. If someone changed it since, you get `VERSION_CONFLICT` with a `version` entry in `details`: read the latest data, show it, and let the provider try again.

Uploading, deleting or reordering images also raises the room's `version`. The reply has the new one, so keep it for the next edit.

### Creating safely with `Idempotency-Key`

A double-click or a retry after a lost connection could create the same thing twice. To prevent that, send an `Idempotency-Key` header with the three creates: a branch, a room and an image.

- Make a new random key when the form opens, for example with the `uuid` package. Don't use `crypto.randomUUID()`: browsers only have it on HTTPS and `localhost`, so it fails in a demo over plain HTTP. Send **the same key** every time that form is submitted or retried. Use a new key for the next create.
- **Same key, same request:** nothing new is created. You get the first reply again, with 201.
- **Same key, different request:** 409 `VERSION_CONFLICT`, with `Idempotency-Key` in `details`.
- **If the create fails,** the key is free again, so the provider can correct the form and resend it with the same key.
- Keys are 1 to 128 characters, belong to one provider and last 24 hours.

The header is optional, but without it every request creates something new.

### Limits the contract doesn't mention

- **Branch:** `name` is at most 255 characters and `address` at most 500. The city can't change once the branch has had any room.
- **Room:** `name` is at most 255 characters and `capacity` 1 to 20.
- **Price:** `amount` is in **whole cents**, so 5000 is $50.00, and at most 100000000. `currency` must be `USD`. `baseQuantity` is 1 to 1000. They go to Booking and payment and aren't stored here.
- **Amenities in `PATCH`:** send the room's whole new set. An empty list removes them all.
- **Images:** only an `ACTIVE` room's images can change. New images go last, and position 0 is the cover.

### Image files

Each upload is saved in two sizes: a thumbnail (longest side 400 pixels) and a full size (1600 pixels). Small pictures aren't enlarged. Phone photos are turned the right way up, and hidden camera data, such as where the photo was taken, is removed.

The database keeps only a storage key; the files live in the image storage, chosen with `IMAGE_STORAGE`:

| `IMAGE_STORAGE` | Files are kept in | Links look like |
|---|---|---|
| `cloudinary` | Cloudinary, for the deployment | `https://res.cloudinary.com/{cloud}/image/upload/{folder}/{roomId}/{imageId}-thumb.jpg` |
| `local` (default) | A folder on the machine, for development without an account | `/api/v1/catalogue/images/{roomId}/{imageId}/thumb` |

The full size ends in `-full.jpg` or `/full`. Always use the links as they are in the reply; don't build them yourself.

**For Cloudinary, set** `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` and `CLOUDINARY_FOLDER` in `.env`. The service doesn't start if one is missing. Never commit them.

> **Give every database its own `CLOUDINARY_FOLDER`**, for example `roomscanner-prod` or `roomscanner-hung`. Every night at 03:30 the service deletes files in its folder that no image in its own database uses and that are older than a day. Two databases sharing a folder would delete each other's images.

If the storage is down, an upload answers 503 and nothing is saved. Existing images keep loading.

Images uploaded before this change (kept in the database until then) are removed by the migration, so upload them again.

### Logs

- The service writes one rolling log file: `/var/log/catalogue/catalogue.log` in Docker, `logs/catalogue.log` when run locally. Each file is at most 10 MB and 7 are kept.
- Each line shows the correlationId in brackets, e.g. `[req_search_1c90]`. INFO lines are changes (a branch created, a room archived), WARN lines are faults the service handled, ERROR lines are failures nobody expected.
- Problems a person must fix are ERROR lines from the `ATTENTION` logger, so search the log for `ATTENTION`:

| Code | Means | What to do |
|---|---|---|
| `ARCHIVE_STUCK` | A room is still waiting to be archived after 3 re-requests | Check Booking and payment reads `room.archive-requested` and answers `room.closed` |
| `EVENT_RETRY_EXHAUSTED` | A favourited event still has no answer after 3 retries | Check CP's rating replies, and the log for errors of our own |
| `DLQ_MESSAGE` | A received message kept failing and was set aside | Fix the cause, then replay the message |
| `READ_MODEL_KEY_MISSING` | An active room has no price or availability in Booking and payment's read model | Ask Booking and payment to rebuild the keys |

### Events to Booking and payment

Room events go to the Kafka topic `provider.catalogue.room-events`, with the `roomId` as the key, so one room's events always arrive in order. Only Provider Portal services can read it. `kafka-setup` creates the topic.

An event can arrive twice, for example after a crash. The copy has the same `eventId`, so skip an `eventId` you have already handled.

`room.created`: a provider created a room. The price (in cents), quantity and package are what the provider entered; the Catalogue does not store or check them. `packageId` can be `null`.

```json
{
  "type": "room.created",
  "eventId": "a02ae9b4-3457-4e49-9587-d5e8a36996c5",
  "roomId": "15cead6d-a51a-4359-bdce-afa553fec0d3",
  "providerId": "11111111-1111-1111-1111-111111111111",
  "branchId": "e306d8d2-382e-4f81-b38e-9f89a058a6ea",
  "cityId": "VN-HCM",
  "timeZone": "Asia/Ho_Chi_Minh",
  "nightlyPrice": 12000,
  "currency": "USD",
  "startingQuantity": 3,
  "packageId": null,
  "occurredAt": "2026-12-16T15:33:39.519+07:00"
}
```

`room.archive-requested`: a provider wants to archive a room. Send the same `requestId` back in `room.closed`.

If no `room.closed` comes, the Catalogue asks again with the **same** `requestId` (and a new `eventId`) every 5 minutes. After 3 re-requests it logs `ARCHIVE_STUCK` and asks hourly. So close the room once per `requestId` and answer every copy with `room.closed`. Meanwhile the room stays out of search and the provider sees it as archiving.

```json
{
  "type": "room.archive-requested",
  "eventId": "707d9405-02e9-4d1a-8717-df81655e83d5",
  "roomId": "15cead6d-a51a-4359-bdce-afa553fec0d3",
  "providerId": "11111111-1111-1111-1111-111111111111",
  "requestId": "7e9b81f4-2b89-4888-acc1-923a5d5261b2",
  "occurredAt": "2026-12-16T15:33:40.687+07:00"
}
```

### Events the Catalogue reads

#### From the Account Service: `provider.profile-changed`

Search shows a provider's name, type and logo from its own copy, the Provider Summary. A provider without one doesn't appear in search, so Account should send this message whenever a provider is created or edits its profile.

- **Topic:** `provider.profile-changed`, key = `providerId`. Only Provider Portal services can read it. `kafka-setup` creates the topic.
- **`providerType`:** `RESORT`, `HOTEL`, `MOTEL_HOSTEL` or `HOMESTAY`. The label (`Motel/Hostel`) is accepted too.
- **`version`:** must go up by at least 1 with every change. The Catalogue keeps only the highest one, so a late or repeated message changes nothing.
- **Public fields only:** other fields are ignored and never stored, so sending email, phone, country or address does no harm, but there's no need to.
- **Optional header** `correlationId`, to follow the message in the Catalogue's log.

```json
{
  "providerId": "9daf4ec4-f022-5c60-857c-7075316d9512",
  "companyName": "Saigon River Boutique",
  "providerType": "HOTEL",
  "logoUrl": "https://cdn.example/logos/saigon-river.png",
  "version": 3
}
```

#### From Booking and payment: `provider.room.sellable`

Booking and payment's answer to `room.created`, key = `roomId`. Only Provider Portal services can read the topic, and `kafka-setup` creates it.

`accepted: true` puts the `DRAFT` room on sale (`ACTIVE`). `accepted: false` keeps it `DRAFT` and shows `reason` to the provider as `statusReason`, so they can fix the price or quantity. `accepted` is required. A reply for a room that isn't `DRAFT` any more changes nothing, so sending it twice is safe. Extra fields are ignored.

```json
{
  "roomId": "15cead6d-a51a-4359-bdce-afa553fec0d3",
  "accepted": false,
  "reason": "Price below the minimum for Ho Chi Minh City"
}
```

#### From Booking and payment: `provider.room.closed`

Booking and payment's answer to `room.archive-requested`, once the room is off sale, key = `roomId`. Send back the `requestId` from the request. The Catalogue then moves the room to the archived rooms; its images and amenities stay. A reply whose `requestId` isn't the room's open request, or a second one, changes nothing. `closedAt` is optional; without it the Catalogue uses the time it arrives.

```json
{
  "roomId": "15cead6d-a51a-4359-bdce-afa553fec0d3",
  "requestId": "7e9b81f4-2b89-4888-acc1-923a5d5261b2",
  "closedAt": "2026-12-17T09:30:00Z"
}
```

#### When a message fails

A message that can never work (broken JSON, a missing or wrong field) is set aside at once. Any other failure is tried 3 times, 1 second apart, then set aside. Set aside means:

- It goes to `provider.catalogue.dead-letter` with its original key and value. Kafka headers keep the original topic and the error (`kafka_dlt-original-topic`, `kafka_dlt-exception-message`).
- The log gets an `ATTENTION` line with `DLQ_MESSAGE`, the topic, key and error.
- The messages behind it carry on.

To replay one, fix the cause and send its value again to the original topic.

The Catalogue listens with the consumer group `<Provider Portal Kafka username>.catalogue`, so its container needs `KAFKA_PROVIDER_PORTAL_USERNAME` and `KAFKA_PROVIDER_PORTAL_PASSWORD`. `KAFKA_LISTENERS_ENABLED=false` turns listening off, for example to run the service without Kafka. If Kafka refuses its login or a permission, the Catalogue tries again every 5 seconds, so it can start before `kafka-setup` has finished.

### Request and reply with the Customer Portal

The Java package `partner` sends our requests to CP and answers theirs over Kafka. The topics, message format and waits follow the external API contract. The operations we answer so far are listed at the end of this section.

| Topic | Who writes | What's in it |
|---|---|---|
| `pp.requests` | CP | CP's requests to us |
| `pp.responses` | PP | Our replies |
| `cp.requests` | PP | Our requests to CP |
| `cp.responses` | CP | CP's replies |

`kafka-setup` creates these four, plus `booking.outcome` and `payout.status` for Booking and payment, with one partition each. CP creates `cp.events` itself.

A request:

```json
{
  "schemaVersion": "1.0",
  "messageId": "0b6f0c0e-6a0e-4b57-9f0a-3f2f4f0f7c11",
  "correlationId": "5d0c8f5e-54c1-4d0e-8a86-0f1b8e0a9d22",
  "operation": "rating.stats.get",
  "source": "sea:pp",
  "target": "sea:cp",
  "sentAt": "2026-12-24T03:00:00.000Z",
  "data": { "providerId": "9daf4ec4-f022-5c60-857c-7075316d9512" }
}
```

A reply has the same fields, repeats the request's `correlationId` and adds `ok` and `error`. When `ok` is `false`, `data` is `null` and `error` is:

```json
{ "code": "INVALID_REQUEST", "message": "The request is not valid", "details": [{ "field": "messageId", "issue": "Is required" }] }
```

**When we ask CP**

- We wait 5 seconds, then send the same message again up to 3 times, waiting 1, 3 and 9 seconds. After 18 seconds CP counts as unavailable, and a reply that comes later is dropped.
- A resend is identical, `sentAt` included, because CP keeps a hash of each message and treats the same `messageId` with a different body as a conflict.
- So far we ask one thing: `rating.stats.get`, with the `providerId` as the key, for [ratings](#ratings).
- The Kafka headers `correlationId` and `replyTopic` repeat what the reader needs without opening the message.

**When CP asks us**

- Every request for an operation the Catalogue handles gets one reply on `pp.responses`, with the `correlationId` as the key.
- Requests for other operations are left alone, because Booking and payment's requests arrive on the same topic.
- A fault on our side answers `INTERNAL`, and CP can ask again. This code isn't in the external contract yet.
- A message that is broken or has no `operation` or `correlationId` can't be answered, so it is set aside as described above.

**To add an operation:** write a bean that implements `PartnerRequestHandler` to answer CP, or call `PartnerClient.ask(...)` to ask CP. For a message CP sends without waiting for a reply, implement `PartnerEventHandler`.

**Operations we answer**

| Operation | Request `data` | Reply `data` |
|---|---|---|
| `catalogue.search` | City, dates and filters, below | One page of `providers`, below |
| `catalogue.provider.get` | The same plus `providerId`, below | The provider's free `rooms`, below |
| `catalogue.cities.list` | None | `cities`: every city a branch can be in, each with `cityId`, `name`, `countryCode` (`AU` or `VN`) and `timeZone` |
| `event.favorited` | The event and its city, below | None here: the answer is `event.notification` on `cp.events`, below |

```json
{ "cities": [{ "cityId": "AU-SYD", "name": "Sydney", "countryCode": "AU", "timeZone": "Australia/Sydney" }] }
```

The city list only changes with a database migration agreed with CP. Cities are added and never removed, so CP can keep a copy.

**`catalogue.search`: which providers have a free room**

| Request field | Rule |
|---|---|
| `cityId` | Required, from the city list |
| `checkIn`, `checkOut` | Required dates. `checkIn` is today or later in the city's time zone, `checkOut` is after it, at most 30 nights |
| `keyword` | 1 to 100 characters. Matches the company name, room types and amenities |
| `providerTypes`, `roomTypes`, `amenities` | Lists of the agreed codes |
| `cursor` | The `nextCursor` of the page before |
| `pageSize` | 1 to 50, 20 when left out |

Anything else gets `INVALID_REQUEST` with every wrong field in `details`. A search that finds nothing gets `ok: true` and an empty list.

```json
{
  "providers": [{
    "providerId": "5f0c8a1e-0000-4000-8000-000000000001",
    "name": "Lotus Homestay",
    "type": "HOMESTAY",
    "logoUrl": "https://img.example/lotus.png",
    "roomTypes": ["BUNK", "SINGLE_TWIN"],
    "amenities": ["FREE_WIFI", "KITCHEN"],
    "lowestPricePerNight": { "amount": 3700, "currency": "USD" },
    "highestPricePerNight": { "amount": 7000, "currency": "USD" },
    "quantityAvailable": 5,
    "roomSummaries": [
      { "roomId": "5f0c8a1e-0000-4000-8000-000000000011", "roomType": "SINGLE_TWIN", "quantityAvailable": 1, "pricePerNight": { "amount": 7000, "currency": "USD" } },
      { "roomId": "5f0c8a1e-0000-4000-8000-000000000012", "roomType": "BUNK", "quantityAvailable": 4, "pricePerNight": { "amount": 3700, "currency": "USD" } }
    ]
  }],
  "nextCursor": null,
  "hasMore": false
}
```

- Only `ACTIVE` rooms with at least one free on every night count. Room types, amenities, prices and quantities describe the provider's matching rooms, not all its rooms.
- Prices and quantities are `null` when the read model cannot tell them. CP shows "check availability".
- Providers come best match first, then by name. `lowestPricePerNight`, `highestPricePerNight`, `quantityAvailable` and `hasMore` are additions CP may ignore.
- CP's reviews are not in the reply: CP already has them.

**`catalogue.provider.get`: one provider's free rooms**

The request takes the fields of `catalogue.search` plus `providerId`, which is required. All matching rooms come in one reply, so `cursor` and `pageSize` are ignored and `nextCursor` is always `null`.

```json
{
  "rooms": [{
    "roomId": "5f0c8a1e-0000-4000-8000-000000000011",
    "branchId": "5f0c8a1e-0000-4000-8000-000000000021",
    "branchName": "Riverside",
    "branchAddress": "1 Le Loi, District 1",
    "cityId": "VN-HCM",
    "cityName": "Ho Chi Minh City",
    "name": "River view",
    "roomType": "DOUBLE",
    "capacity": 2,
    "amenities": ["FREE_WIFI", "PETS_ALLOWED"],
    "images": ["https://res.cloudinary.com/demo/image/upload/rooms/river-view.jpg"],
    "quantityAvailable": 2,
    "pricePerNight": { "amount": 9000, "currency": "USD" },
    "premiumDiscount": { "packageId": "4f1d2c3b-0000-4000-8000-000000000010", "name": "Spring Premium 10%", "type": "PERCENT", "value": 10, "currency": null, "effectiveUntil": null }
  }],
  "nextCursor": null
}
```

- Rooms come best match first, then the cheapest. `images` are in display order, the cover first.
- An unknown provider, or one with no room on sale at all, gets `NOT_FOUND`. A provider with nothing free for the dates, or nothing that matches, gets an empty list.
- `premiumDiscount` is `null` without a package. It is for display only: Booking and payment works out what a premium customer pays.
- CP can only open the images when `IMAGE_STORAGE=cloudinary`. With `local`, the addresses point at the Catalogue itself.

**`event.favorited`: two providers for an event**

CP sends this when a customer favourites an event. Nothing goes to `pp.responses`: the only answer, for success and failure, is `event.notification` on CP's topic `cp.events`, with the request's `correlationId` and the `eventId` as Kafka key.

```json
{
  "eventId": "e-1001",
  "cityId": "VN-HCM",
  "customerId": "k-1",
  "event": { "name": "Tet Fair", "location": "District 1", "startsAt": "2027-02-06T01:00:00Z", "endsAt": "2027-02-08T15:00:00Z" }
}
```

The answer's `data`:

```json
{
  "eventId": "e-1001",
  "cityId": "VN-HCM",
  "event": { "name": "Tet Fair", "location": "District 1", "startsAt": "2027-02-06T01:00:00Z", "endsAt": "2027-02-08T15:00:00Z" },
  "providers": [{
    "providerId": "5f0c8a1e-0000-4000-8000-000000000001",
    "name": "Lotus Homestay",
    "logoUrl": "https://img.example/lotus.png",
    "type": "HOMESTAY",
    "overallRating": 4.8,
    "pricePerNight": { "amount": 3700, "currency": "USD" },
    "roomName": "Garden dorm",
    "roomType": "BUNK"
  }],
  "searchPath": "/search?cityId=VN-HCM"
}
```

- **Which two:** the best Overall rating among providers with an `ACTIVE` room in the city, then the most reviews, then the name. A provider nobody has rated can fill an empty place, with `overallRating: null`. Without any provider the list is empty.
- **Price:** the provider's cheapest room in the city. `pricePerNight`, `roomName` and `roomType` are `null` when the read model has no price.
- **Ratings:** CP's contract takes one provider per `rating.stats.get`, so a city with many providers means as many requests, one after another.
- **No ratings from CP:** the event stays stored and is tried again every 5 minutes. After 3 retries the log gets `EVENT_RETRY_EXHAUSTED` once and it is tried hourly, so CP gets the notification late instead of never.
- **The same message again:** CP gets the same notification again, with the same `messageId`. A copy of one still being worked on is ignored. Answers are kept 7 days.
- **Failures:** a missing field, an unknown city, or a `messageId` used before with other data gets `ok: false` with `INVALID_REQUEST`.
- `EVENT_ANSWERS_ENABLED=false` stops the answers. Events are still stored, and answered once it is on again.

### Prices and free rooms: Booking and payment's read model

The Catalogue never stores prices or free rooms. It reads them from Booking and payment's Redis on every call, with a user that may only read these keys (for example `ACL SETUSER catalogue on >... %R~price:v1:* %R~avail:v1:* +@read +@connection`). In `docker/catalogue/.env`, that user is `CATALOGUE_READ_MODEL_USERNAME` and `CATALOGUE_READ_MODEL_PASSWORD`, and the address is `READ_MODEL_REDIS_HOST` and `READ_MODEL_REDIS_PORT`.

Booking and payment writes two kinds of key for every room:

| Key | Type | Holds |
|---|---|---|
| `price:v1:{roomId}` | string (JSON) | What the room sells for now, in the frontend's `sellable` shape |
| `avail:v1:{roomId}:{yyyy-mm}` | hash | One field per night of that month (`2027-01-15`), holding how many rooms are still free that night, and the same `version` as the price |

```json
{
  "version": 7,
  "closed": false,
  "pricePerNight": { "amount": 12000, "currency": "USD" },
  "baseQuantity": 3,
  "discount": { "packageId": "4f1d2c3b-0000-4000-8000-000000000010", "name": "Spring Premium 10%", "type": "PERCENT", "value": 10, "currency": null, "effectiveUntil": null },
  "asOf": "2026-12-17T09:00:00Z"
}
```

- **One round trip:** a page reads all its rooms in one pipelined Redis call. For a stay, a room's free count is its lowest over the stay's nights (check-in up to the night before check-out), and a provider's is the sum over its rooms.
- **Missing key:** the room still shows, as "check availability", and the log gets one `ATTENTION` `READ_MODEL_KEY_MISSING` line per page listing every missing key. Booking and payment should keep both keys for every room on sale.
- **Redis slow or down:** after 0.5 s the rooms show as "check availability", with a WARN line and no attention entry.
- **How far ahead:** this month and the 12 after it, in the room's time zone. A month's key disappears one day after the month ends.
- **When Booking writes:** within about a second of a change to the price, quantity, package, held nights or status. It also writes every room again when it starts and every day at 00:05 UTC, which repairs lost keys.
- **`version`** goes up with every change. An older version never replaces a newer one, so two copies of Booking can write at the same time. When a restored database is behind Redis, Booking raises the room's version above the one in Redis, writes the room again and logs a warning.
- **A room that is off sale** has `closed: true` and 0 free rooms on every night.
- **Format change:** add `v2` keys beside the `v1` ones, so the Catalogue can move over when it is ready.

### Local testing only

Booking and payment does all of this itself now: it answers `room.created`, sends `room.closed` and fills its read model. These stand in for it when Booking is not running. They exist only when `SPRING_PROFILES_ACTIVE=dev`, so never enable that in the deployment.

| Method | Path | Body | Stands in for |
|---|---|---|---|
| POST | `/dev/booking-replies/rooms/{roomId}/sellable` | `{ "accepted": true }`, or `{ "accepted": false, "reason": "..." }` | Booking accepting or refusing a draft |
| POST | `/dev/booking-replies/rooms/{roomId}/closed` | None | Booking closing a room that is being archived |
| POST | `/dev/read-model/rooms/{roomId}` | Optional: `{ "pricePerNight": { "amount": 5000, "currency": "USD" }, "freeRooms": 3, "days": 90 }` | Booking publishing a room's price and free rooms. Needs a local Redis that may write (`docker run -p 6379:6379 redis:7-alpine`) |

---

## Booking and Payment Service

It puts new rooms on sale, manages discount packages and quantities, has the logic for quotes and paid bookings, and lets the receptionist answer bookings. The API Gateway has no route to it yet, and of the Customer Portal's requests only the review check is connected (see [Requests from the Customer Portal](#requests-from-the-customer-portal)).

Every endpoint takes the provider from `X-Provider-Id`, which the gateway sets. Something of another provider answers `404`. Amounts are in cents.

### Discount packages

Only Premium guests get a package's discount, until the provider cancels it. A package takes a whole percentage off the stay, rounded half up to the cent. A change or a cancellation counts for new quotes; a quote or booking already made keeps its price.

| Method | Path | Body | Answer |
|---|---|---|---|
| GET | `/api/v1/discounts` | None | A page of packages, running and cancelled, the newest first |
| POST | `/api/v1/discounts` | `name` (1 to 60 characters), `type` (`PERCENT`), `value` (1 to 50) | `201` with the package |
| PATCH | `/api/v1/discounts/{packageId}` | `version` as it was loaded, and `name`, `value` or both | The package |
| POST | `/api/v1/discounts/{packageId}/cancel` | None | The cancelled package. Its rooms go back to full price. Cancelling again changes nothing |
| GET | `/api/v1/discounts/rooms` | None | A page of the rooms on sale, each with its price and package |
| PUT | `/api/v1/rooms/{roomId}/discount` | `packageId`, or `null` to take the package off | The room with its price and package |

A package:

```json
{
  "packageId": "26969388-7fcf-4c5b-bee6-903d9ff6c1d9",
  "name": "Winter Saver",
  "type": "PERCENT",
  "value": 10,
  "currency": null,
  "status": "ACTIVE",
  "eligibility": "PREMIUM",
  "roomCount": 2,
  "version": 1,
  "createdAt": "2026-12-28T14:09:12.482113Z",
  "cancelledAt": null
}
```

A room:

```json
{
  "roomId": "aaaaaaaa-0000-4000-8000-000000000001",
  "branchId": "986f1f04-11df-4236-936e-87ea12ce2edf",
  "pricePerNight": { "amount": 12000, "currency": "USD" },
  "packageId": null
}
```

- A page is `{ "items": [...], "nextCursor": null }`. For now everything is on one page, and `limit` and `cursor` are ignored.
- **Missing:** the Discounts screen also expects `roomName` and `branchName`. Booking does not know them, because `room.created` does not carry them.

### Change how many of a room exist

`PATCH /api/v1/rooms/{roomId}/sellable` with `{ "baseQuantity": 3 }`, from 1 to 1000. The answer has `roomId`, `pricePerNight` and `baseQuantity`. The number cannot go below the rooms guests already hold on any night from today on, in the room's time zone.

### Endpoints for the receptionist

The website's types are in `frontend/src/shared/contract/booking.ts`.

| Method | Path | What it does |
|---|---|---|
| GET | `/api/v1/bookings` | One list of bookings, in pages |
| GET | `/api/v1/bookings/counts` | How many bookings each list holds. `branchId` counts one branch |
| GET | `/api/v1/bookings/{bookingRef}` | One booking with its price, discount and payment |
| POST | `/api/v1/bookings/{bookingRef}/approve` | Confirms a waiting booking |
| POST | `/api/v1/bookings/{bookingRef}/cancel` | Declines a waiting booking, or cancels a confirmed one before its first day |
| POST | `/api/v1/bookings/{bookingRef}/archive` | Puts a completed or cancelled booking away from the lists |
| POST | `/api/v1/bookings/{bookingRef}/unarchive` | Puts it back |
| GET | `/api/v1/rooms/{roomId}/bookings` | All bookings of one room, archived ones too, the latest stay first |

`bookingRef` is the provider's bucket and the booking's ID, for example `17-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f`. The Customer Portal gets the same one. The five requests about one booking answer 200 with that booking.

**Filters of `GET /api/v1/bookings`**, all optional:

| Parameter | Meaning |
|---|---|
| `status` | `PENDING_APPROVAL`, `CONFIRMED`, `COMPLETED` or `CANCELLED` |
| `archived` | `true` shows only archived bookings. Otherwise they are left out |
| `branchId` | One branch |
| `q` | Up to 100 characters. Every word must be in the guest's name or the reference, ignoring case and accents |
| `from`, `to` | Dates. Keeps stays with a night from `from` up to, not including, `to` |
| `cursor`, `limit` | The `nextCursor` of the page before, and 1 to 50 bookings a page (20 when left out). They work for a room's bookings too |

**Order:** the newest request first for `PENDING_APPROVAL`, the next arrival first for `CONFIRMED`, the last archived first for `archived=true`, and the latest stay first for the rest.

- **`COMPLETED`** is worked out, not saved: a confirmed stay from the day after check-out, in the room's time zone.
- **Rejected orders** are never shown, because they did not become bookings.
- **`roomName`, `roomType` and `branchName`** are `null`, because `room.created` does not send them.
- **`payment.status`** stays `HELD` after an approval, because nothing pays the provider yet. Once the booking is cancelled it is `REFUND_PENDING`, then `REFUNDED`, or `REFUND_FAILED` with Stripe's reason in `payment.failureReason`.
- **`cancelledBy`** is `PROVIDER` when the receptionist declined or cancelled, `CUSTOMER` when the guest did on the Customer Portal, `SYSTEM` when a request was declined because its room was archived, and `null` when the booking is not cancelled. `cancelReason` is the reason, or `null` when none was given.
- **An approval is told to the Customer Portal** in the background, so the answer does not wait for CP ([how](#telling-the-customer-portal-about-a-booking)).

**Cancelling:** the body is optional, `{ "reason": "The room is being repaired." }` with at most 500 characters.

- **A waiting request** can always be declined. **A confirmed stay** can be cancelled until midnight before its first day, in the room's time zone. After that, and for a booking that is already cancelled, the answer is `409` `BOOKING_STATE_CHANGED`.
- **In one transaction** the booking is `CANCELLED`, its rooms are free again on every night, and the [return of the guest's money](#sending-a-guests-money-back) and the messages to [the Customer Portal](#telling-the-customer-portal-about-a-booking) are saved.
- **The reason** is only for the provider. CP's contract has no field for it, so the guest does not see it.
- **Order of locks:** the room first, then the booking, as for a new order and for a room that closes. Keep to it in new code, or two requests can wait for each other.

### Errors

Problem Details with a `code`. Wrong fields are listed in `errors`, as in the Account Service.

| Status | `code` | When |
|---|---|---|
| `400` | `INVALID_REQUEST` | A field is missing or wrong, or the request cannot be read |
| `404` | `NOT_FOUND` | No such package, room or booking of this provider |
| `409` | `NAME_TAKEN` | A running package has this name. Upper and lower case are the same |
| `409` | `VERSION_CONFLICT` | The package was changed in the meantime. `current` is the package as it is now |
| `409` | `PACKAGE_CANCELLED` | A cancelled package cannot be changed or put on a room |
| `409` | `BOOKING_STATE_CHANGED` | The booking's status does not allow it. `current` is the booking as it is now |
| `409` | `QUANTITY_BELOW_HELD` | Guests already hold more of this room on one night |
| `409` | `ROOM_CLOSED` | The room is no longer on sale |
| `500` | `INTERNAL` | Something failed on the server |
| `503` | `SERVICE_UNAVAILABLE` | A database cannot be reached. Sending the request again later is safe |

### Quotes and paid bookings

- **A quote** is valid for 15 minutes and holds no rooms. The stay starts today or later in the room's time zone, and has at most as many rooms as adults and children together.
- **Guests per room** are not checked by Booking: `room.created` sends no capacity. The Customer Portal must offer only rooms that fit the guests (not yet agreed with CP).
- **A paid order** for a quote holds its rooms on every night and waits as `PENDING_APPROVAL`. It never expires by itself.
- **The same payment again** gives the same booking.
- **A paid order that cannot be booked** is kept as `REJECTED`. In the same transaction [the guest's money goes back](#sending-a-guests-money-back) and CP is told. The reason is `SOLD_OUT`, `WRONG_AMOUNT`, `QUOTE_EXPIRED`, `STAY_OVER` (Booking read the order on or after the check-out date in the room's time zone), `QUOTE_USED` (another payment already booked the quote) or `OFF_SALE`. Whether a quote has expired depends on when CP sent the order, not on when Booking read it.

### Requests from the Customer Portal

Booking reads `pp.requests` and answers on `pp.responses`, in the format of [Request and reply with the Customer Portal](#request-and-reply-with-the-customer-portal). It passes each request on to its provider's shard first.

- **The same change again** (a quote, a booking or a cancellation) gets the very same reply, and its work is not done twice. A new `sentAt` does not matter. The same `messageId` with another `operation` or other `data` is refused with `INVALID_REQUEST`.
- **The same read again** (the review check) runs again and shows how things are now. Nothing is saved.
- **While a database is down**, its requests wait and are answered later, so no paid order is lost.
- **Any other fault** answers `INTERNAL`, and CP can ask again.

**`booking.eligibility.get`: may this customer review the stay?** Part 6c of CP's contract. `data` is `bookingRef` and `customerId`, and the `bookingRef` alone leads to the shard. The reply:

```json
{
  "bookingRef": "52-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f",
  "customerId": "457dc4b2-c157-57ca-8516-15ec868bbb99",
  "providerId": "7e9b81f4-2b89-4888-acc1-923a5d5261b2",
  "eligible": false,
  "eligibleFrom": "2027-04-12",
  "timeZone": "Asia/Ho_Chi_Minh",
  "reason": "STAY_NOT_STARTED",
  "checkedAt": "2027-04-10T03:00:00Z"
}
```

- **Allowed** for an approved stay from midnight of its first day, in the room's time zone, with no end. `reason` is `null` then.
- **Otherwise `reason`** is the first of these that is true: `NOT_OWNER`, `BOOKING_CANCELLED`, `NOT_CONFIRMED` (still waiting), `STAY_NOT_STARTED`.
- **Errors:** `NOT_FOUND` for an unknown `bookingRef` or a rejected order, and `INVALID_REQUEST` when a field is missing.

**`booking.cancel`: the customer cancels.** Part 7d of CP's contract. `data` is `bookingRef`, `cpOrderId`, `customerId` and an optional `reason` of at most 500 characters. The reply:

```json
{
  "bookingRef": "52-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f",
  "bookingStatus": "CANCELLED",
  "cancelledBy": "CUSTOMER",
  "cancelledAt": "2027-03-20T02:10:00Z",
  "originalPaymentRef": "pi_01HQd90X",
  "version": 3,
  "returnPayout": {
    "payoutRef": null,
    "status": "PENDING",
    "amount": { "amount": 12600, "currency": "USD" },
    "failureReason": null
  }
}
```

- **Allowed** for a waiting or confirmed booking until midnight before its first day, in the room's time zone. Its rooms are free again in the same transaction.
- **Already cancelled**, by the customer or the receptionist: the reply shows that cancellation, with its own `cancelledBy`, the last `version` CP was told and where the money is now. Nothing changes. The contract does not say this in words (to confirm with CP).
- **The reply is what tells CP**, about the cancellation and that the money is on its way: `returnPayout` is `PENDING` with the full amount paid. How it ends is [sent as `payout.status.record`](#sending-a-guests-money-back).
- **Errors:** `CANCELLATION_CLOSED` when the first day has started, `NOT_FOUND` for an unknown `bookingRef`, a rejected order, or another customer's or order's booking, and `INVALID_REQUEST` when a field is missing or wrong.

**Not connected yet:** `booking.quote.create` and `booking.create` (parts 7a and 7c of CP's contract). Each needs one bean that implements `PartnerRequestHandler`. Its `shardOf` finds the shard: with `ShardRouter` from a `providerId`, or with `ShardedId` from a `bookingRef`. `booking.create` has only a `quoteId`, which is a UUID in the contract, so a way to carry the shard in it still has to be built. For an order that is rejected, `handle` must return a `PartnerError` and not throw a `PartnerException`: throwing undoes the work, and with it the return of the guest's money.

### Putting a room on sale

1. The Catalogue sends `room.created` on `provider.catalogue.room-events` ([format](#events-to-booking-and-payment)).
2. Booking passes it on to the topic of the provider's shard, `provider.booking.shard-0` or `provider.booking.shard-1`. Each has its own consumer, so while one database is down the other one's rooms keep going.
3. In one transaction, Booking saves the room, with its `timeZone`, and the answer.
4. A job sends saved answers to `provider.room.sellable` every second, with an `eventId` added ([format](#from-booking-and-payment-providerroomsellable)). Booking runs as two copies, and only one of them sends at a time.

- **Refused:** a price below 0, a currency other than `USD` or a quantity below 1 is answered with `accepted: false` and a reason, and the room is not saved.
- **The same message twice:** the saved room stays as it is, and the answer is sent again.
- **Not checked:** `packageId` is saved as it comes. A package that is cancelled, unknown or another provider's gives no discount.

### Taking a room off sale

The Catalogue sends `room.archive-requested` when a provider archives a room. It takes the same way to the provider's shard. In one transaction, Booking:

1. Closes the room. From then on it gives no quotes, and a paid order for it is rejected as `OFF_SALE`.
2. Declines every request that is still waiting: `CANCELLED`, with `cancelledBy: SYSTEM` and a `cancelReason`. Its rooms are free again [the guest's money goes back](#sending-a-guests-money-back) and [CP is told](#telling-the-customer-portal-about-a-booking).
3. Saves the answer for `provider.room.closed` ([format](#from-booking-and-payment-providerroomclosed)).

- **Confirmed stays** are kept.
- **The same message twice:** nothing changes, and the answer is sent again with the first `closedAt`.
- **A room Booking does not know** is answered too, so that the Catalogue can archive it.

### Sending a guest's money back

Every cancellation, and every paid order that is rejected, sends the guest's whole payment back, as a Stripe transfer from the shared account to the returns account. It is not Stripe's refund.

1. The return is saved in `return_payout`, in the transaction of the cancellation or the rejection.
2. A job sends it within about a second. Two copies of Booking never take the same return at once.
3. The answer and the message to CP are saved in one transaction: `SUCCEEDED` with the transfer (`tr_...`), or `FAILED` with a reason such as `payout_failed: account_invalid`. The booking stays `CANCELLED` or `REJECTED` either way.

| Stripe's answer | What happens |
|---|---|
| The transfer | `SUCCEEDED` |
| It refuses the transfer, for example because the returns account is wrong or the balance is too low | `FAILED`, and an `ATTENTION` line with `RETURN_FAILED` in the log. Nothing tries again by itself |
| None in 12 seconds, a server error, too many requests, or a wrong key | The return stays `PENDING` and is asked for again: after 30 seconds, and later every 10 minutes |

- **Never twice:** every try on one day has the same `Idempotency-Key`, so Stripe sends the money once. Stripe may forget a key after 24 hours. From then on Booking first looks for a transfer with this order's `transfer_group`.
- **CP is told with `payout.status.record`** on `payout.status`, part 7e of its contract, in the way described [below](#telling-the-customer-portal-about-a-booking). `PENDING` is sent too, except after a cancellation by the customer, where the reply already says it.
- **Settings:** `STRIPE_SECRET_KEY` and `STRIPE_RETURNS_ACCOUNT` in `Backend/services/docker/booking/.env`. Without them the returns wait as `PENDING`, and everything else works.

### Telling the Customer Portal about a booking

An approval, a cancellation by the receptionist, a request declined because its room was archived, or a paid order that was rejected, is sent to CP as `booking.outcome.record` on `booking.outcome`, keyed by `cpOrderId`. The format is part 7e of CP's contract (`SharedDocumentation`, `Team12_API_Contract_External.md`). Example of `data`:

```json
{
  "outcomeId": "17-b407aabe-4919-4c74-b007-2a4429e402ce",
  "bookingRef": "17-3f9a0b27-c4e1-4d2a-8b6f-0a1b2c3d4e5f",
  "cpOrderId": "89105267-fc78-5eed-98e4-85e09ed719ae",
  "version": 2,
  "bookingStatus": "CONFIRMED",
  "cancelledBy": null,
  "rejectionReason": null,
  "originalPaymentRef": "pi_01HQd90X",
  "occurredAt": "2027-03-05T06:30:00Z"
}
```

`cancelledBy` is `RECEPTIONIST` for every cancellation here, because CP only knows `CUSTOMER` and `RECEPTIONIST`.

1. The change and the message are saved in one transaction, the message in `outcome_message`.
2. A job sends it, and sends the identical message again until CP confirms it on `cp.responses`: after 5, 1, 3 and 9 seconds, then every minute.
3. When CP confirms, it stops. When CP answers `INVALID_REQUEST` or `NOT_FOUND`, or has not confirmed after 64 sends (about an hour), it also stops, and the log gets an `ATTENTION` line with `OUTCOME_NOT_CONFIRMED`. The row keeps the reason in `failure`. A confirmation that comes later still counts.

- **`version`** counts per order: 1 when the order arrives, and one more for each message, about the booking or its money (`booking.outcome_version`).
- **A send that does not reach Kafka** is not counted.
- **A cancellation by the customer** is not sent here: the reply to [`booking.cancel`](#requests-from-the-customer-portal) tells CP, and takes the next `version` too.
- **A rejected order** is told as `REJECTED` with `bookingRef: null` and `version` 1, because CP never got a booking for it. CP knows three reasons:

| CP's `rejectionReason` | Our reasons |
|---|---|
| `INSUFFICIENT_AVAILABILITY` | `SOLD_OUT`, `OFF_SALE` |
| `AMOUNT_MISMATCH` | `WRONG_AMOUNT` |
| `QUOTE_EXPIRED` | `QUOTE_EXPIRED`, `STAY_OVER`, `QUOTE_USED` |

### Which database a provider is in

`Math.floorMod(providerId.hashCode(), 64)`, with `providerId` as a `UUID`: 0-31 is shard 0 and 32-63 is shard 1. That number, the bucket, is also in front of every `bookingRef` and `outcomeId`, so `ShardedId` finds the shard without the provider's ID. Always use `ShardRouter`, and never call `hashCode` on the ID as text, which gives another number.

### When a message fails

| Problem | What happens |
|---|---|
| Broken JSON, a missing or wrong field, an unknown `timeZone` | Set aside at once |
| The shard's database is down | Tried again until it is back, at most 30 seconds apart |
| Anything else | Tried 3 times, 1 second apart, then set aside |

A message that is set aside goes to `provider.booking.dead-letter` with its key, value and error, and the log gets an `ATTENTION` line with `DLQ_MESSAGE`. To replay one, fix the cause and send its value again, with the same key, to `provider.catalogue.room-events`.

Booking listens with the consumer groups `<Provider Portal Kafka username>.booking`, `.booking.shard-0` and `.booking.shard-1`. `OUTBOX_RELAY_ENABLED=false` stops it from sending, for example to run it without Kafka.
