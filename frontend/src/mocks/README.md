# Mock backend (US-1819)

`npm run dev:mock` runs the app against this mock instead of the gateway, using [MSW](https://mswjs.io). A service worker answers every `/api` call in the browser, so the whole app works before the backend is ready. Tests use the same handlers through `mockServer` (`src/mocks/node.ts`).

- **Shapes:** the Catalogue and Search handlers follow `contract/catalogue-search.openapi.json`. Account (auth, profile, PMS), Booking and Discounts follow the proposals in `src/shared/contract/account.ts`, `booking.ts` and `discount.ts`.
- **Data:** `data/seed.ts` holds Sunrise Homestay, three branches and the rooms from the design. Changes last until the page reloads. Tests call `resetMockDb()`.
- **Latency:** realistic in the browser, none in tests. Booking's accept and archive steps take `mockTiming.settleMs` (2.5 s).

## Signing in

Any email or phone with any password signs in. Some values reach the errors the UI must tell apart:

| Use | Result |
|---|---|
| Password starting with `wrong` | 401. The fifth failure within 60 s gives 429 without `Retry-After` (account locked) |
| Identifier containing `unavailable` | 503 (sign-in service down, not wrong details) |
| Identifier containing `inactive` | 403 (also for an account just registered and not yet activated) |
| Identifier containing `busy` | 429 with `Retry-After` (the gateway's rate limit) |
| Identifier containing `shortlived` | A 20-second access token, to watch the silent refresh |
| Register with an email starting with `taken`, or a phone number starting with `999` | 409 on that field, or on both |
| Activation token containing `expired` | 400 (Account gives the same answer for an unknown token) |
| Profile phone number starting with `999` | 409 on the phone field (another account has it) |
| Google callback code containing `new` | `REGISTRATION_REQUIRED`, then complete the profile. `taken` gives 409, `expired` gives 400. Any other code signs in |
| Google sign-up with a phone number starting with `999` | 409 on the phone field |

The session survives a reload (it stands in for the refresh cookie) and ends when you sign out or close the tab.

## Simulating outages

In the browser console, then reload the data:

```js
localStorage.setItem('rs-mock-fail', 'ratings')            // or: auth, account, catalogue, search, booking, discounts
localStorage.removeItem('rs-mock-fail')                     // back to normal
```

## Profile behaviour

- Saving checks `version` (409 `VERSION_CONFLICT`); a blank name, phone, address or country gives 400 with field details.
- A logo must be JPEG or PNG (415) and at most 5 MB (413). A file name containing `damaged` answers 400. The stored URL is a browser object URL, so it lasts until reload.

## PMS plan behaviour

- The plan starts `NONE`. Checkout skips the payment page and returns to `/profile/pms/return?status=success`; the plan turns `ACTIVE` for a year after the settle time, as the signed webhook would.
- Open `/profile/pms/return?status=cancelled` to see a cancelled checkout. Checkout on an active plan answers 409.

## Catalogue behaviour

- New rooms start as `DRAFT` and turn `ACTIVE` after the settle time. A price of 0 stays a draft with a `statusReason`.
- Archive answers 202 `ARCHIVE_PENDING`, then the room moves to the archived list. Repeating the call answers 200 with the archived room.
- Edits check `version` (409 `VERSION_CONFLICT`). Photos check type (415), size (413) and the 10-photo limit (409).

## Booking behaviour

- Seed bookings use dates relative to today: four waiting (two arrive today or tomorrow), three confirmed, two completed, two cancelled and two archived.
- Lists filter by `status`, `archived`, `branchId`, `roomId`, `q` (guest or booking number) and the `from`/`to` stay window. Waiting is sorted newest request first.
- Approve works only while waiting; cancel works while waiting or before a confirmed stay starts. Anything else answers 409 `BOOKING_STATE_CHANGED` with the booking as `current`.
- After a cancel the refund is `REFUND_PENDING`, then `REFUNDED` after the settle time. Archive works on completed or cancelled bookings only, and repeating it is safe.

## Discount behaviour

- Seed packages: Winter Saver −10% (Deluxe Double, Garden Bungalow), Long Stay −15% (Family Suite), Weekend Escape −7% (no rooms) and Early Bird −8% (cancelled).
- A room's discount in the Catalogue room details follows the package on it at once (the real read model may lag).
- Names must be unique among active packages (409 `NAME_TAKEN`). Edits check `version` (409 `VERSION_CONFLICT`). Cancelling takes the package off its rooms and is safe to repeat.
- Putting a cancelled package on a room answers 409 `PACKAGE_CANCELLED`.
