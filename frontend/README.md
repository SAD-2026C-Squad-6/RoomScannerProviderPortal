# RoomScanner Provider Portal — frontend

React + Vite + TypeScript + Tailwind SPA. The headless layer is our own (no third-party UI library): keyboard, focus and ARIA behaviour lives in `src/headless/primitives`. Served by Nginx on Machine 3 in production.

Architecture, requirements and design decisions: [`context.md`](context.md).

## Commands

```bash
cp .env.example .env         # then set VITE_GOOGLE_CLIENT_ID for Google sign-in; the rest works with a local gateway on :8080
npm install
npm run dev            # http://localhost:5173, /api proxied to the gateway
npm run dev:mock       # same, against the mock backend in src/mocks (no gateway needed)
npm run typecheck
npm run lint           # oxlint
npm test               # Vitest (happy-dom + Testing Library)
npm run test:coverage  # target: hooks + services >= 70%
npm run build
```

## Docker

```bash
docker build -t pp-frontend --build-arg VITE_GATEWAY_URL=https://<gateway> --build-arg VITE_GOOGLE_CLIENT_ID=<client id> .
docker run -p 3000:80 pp-frontend
```

`VITE_*` variables are baked in at build time, so pass the gateway URL as a build arg.

## Layout

```
src/
  app/              router, layouts, route guards, app shell (top nav, phone bottom bar), error pages
  pages/            route-level pages
  modules/<name>/   auth, profile, rooms, discounts, bookings, ratings, pms
    components/     UI only
    hooks/          state + behaviour; the only callers of services
    services/       the only code that knows URLs
  ui/               styled presentation components (Button, Field, Card, Badge, Notice…); no behaviour
  headless/         behaviour-first components; primitives/ holds our own listbox, combobox, menu, tabs, radio and modal hooks
  shared/http/      HTTP library (GET/POST/PUT/PATCH/DELETE)
  shared/operations/ poller for 202 + operationId responses
  state/            global state, accessed through hooks only
  config/           env, endpoints, countries and limits
  utils/            validators and helpers
  test/             Vitest setup
```

## Layer rules (enforced by `npm run lint`)

Configured as `no-restricted-imports` / `no-restricted-globals` overrides in [`.oxlintrc.json`](.oxlintrc.json). A violation fails lint with a message naming the rule. `@headlessui/react` is banned in every layer.

| Layer | May not import / use |
|---|---|
| UI (`components/`, `pages/`, `app/`) | services, `shared/http`, `shared/operations`, `state`, `@headlessui/react`, `fetch` |
| Hooks | components, pages, `shared/http`, `@headlessui/react`, `fetch` |
| Services | components, hooks, pages, `state`, `headless`, React, `fetch` (use `shared/http`) |
| `ui/` | modules, pages, `app`, `headless`, `shared`, `state`, `@headlessui/react`, the router |
| `headless/` | modules, pages, services, HTTP, `state` (callbacks through props only), third-party headless UI libraries (`@headlessui/react`, Radix, React Aria) |
| `shared/` | modules, pages, `headless` |
| `state/` | modules, pages, `headless`, `shared` |
| `config/`, `utils/` | every other layer, React |

Across modules, import only a module's public index (`@/modules/<name>`), never its `components/`, `hooks/` or `services/`; use relative imports inside your own module. Test files and `src/test/` are exempt.

If a rule blocks you, the dependency is probably pointing the wrong way. Fix the design rather than disabling the rule.

Rules: UI -> hook -> service (UI never calls a service directly); no `fetch` in UI files; strict TypeScript; every page responsive from 375 px to 1440 px.

Import with the `@/` alias (`@/shared/http`), which maps to `src/`.

## Styled components (`src/ui`)

Every page reuses the same styled components instead of repeating classes (FE-M01). Each is a package with its markup (`X.tsx`), classes (`X.styles.ts`), types and tests in separate files (FE-M02). Design tokens (colours, radii, the hard card shadow, type sizes) are defined once in `src/index.css` with Tailwind's `@theme`.

```tsx
import { Button, buttonStyles, Card, Notice, PageHeader, TextField } from '@/ui'

<PageHeader title="Rooms" actions={<Button variant="secondary">Add branch</Button>} />
<TextField label="Room name" error={errors.name} value={name} onChange={onName} />
<Link to="/rooms" className={buttonStyles({ variant: 'secondary' })}>All rooms</Link>
```

## Headless components (`src/headless`)

Common behaviour shared by every page (FE-U01, FE-U02). Each package has a behaviour hook, a default presentation built from `src/ui`, and render props or slots for page-specific markup. Data comes in through props and intent goes out through callbacks; nothing here calls a service or reads global state.

| Package | Behaviour |
|---|---|
| `Dialog` (`Dialog`, `Drawer`, `useDialog`) | Focus trap, Escape, focus return; bottom sheet on phones, side panel for details |
| `Confirm` (`useConfirm`, `InlineConfirm`, `ConfirmDialog`) | Ask, pending, error and cancel for destructive actions; dismissing never runs the action |
| `Select`, `SearchableSelect` | Pill filter or form select; type-to-filter for long lists, ignoring accents |
| `Tabs` (`useTabs`) | Segmented or underline tabs, controlled by key (e.g. from the URL) |
| `List` (`HeadlessList`, `useLoadMoreSentinel`) | Loading, error, empty and stale states; row templates and row actions from the page; paging with lazy loading |
| `Form` (`useForm`, `FormErrorSummary`) | Values, client checks shown after a field is left, server field errors, pending submit, focus on the first wrong field |
| `ChipGroup` (`ChipMultiSelect`, `ChipSingleSelect`) | Toggle chips (amenities) and radio chips (type of place) |
| `PasswordField`, `PhoneField` | Show/hide with the PP-REG-M01 checklist; dial code picked by country name plus digits (PP-REG-M03) |
| `ImageUploader` | Type, size and count checks before upload; remove, reorder, cover; ordering folds into a menu on phones |

```tsx
const form = useForm({ initialValues, validators: { email: validateEmail }, onSubmit: register, mapError })

<form noValidate onSubmit={form.handleSubmit}>
  <FormErrorSummary count={form.errorCount} goal="create your account" message={form.formError} />
  <TextField label="Email" error={form.errors.email} {...form.input('email')} />
</form>

<HeadlessList items={rooms} getKey={(room) => room.id} status={status} label="Rooms"
  renderItem={(room, { actions }) => <RoomCard room={room} actions={actions} />}
  renderActions={(room) => <Button onClick={() => archive.ask(room)}>Archive</Button>} />
```

## Server data and feedback (`src/shared/hooks`, `src/shared/errors`)

Module hooks read and write server data through three small hooks; pages never see raw errors.

| Hook | Use |
|---|---|
| `useApiQuery(key, fetcher, { subject })` | One resource (room details, profile). A new key cancels the old request and never shows the previous key's data. A failed refresh keeps the old data |
| `useCursorList(key, fetchPage)` | Every cursor-paged list. Its result plugs straight into `HeadlessList` (`items`, `status`, `error`, `hasMore`, `loadMore`) |
| `useApiMutation(action, { invalidates })` | One write action with `pending` and `error`. A second call while pending is ignored. `invalidates` refreshes other queries by key prefix (e.g. the Bookings badge) |

`toUserError(error, { subject })` turns any failure into `{ kind, title, message, fields, retryable, reference }` in plain words. Sign-in being unavailable is kept apart from wrong details (PP-LOGIN-U06), and a stale version keeps the server's `current` data. `toSubmitFailure` is `useForm`'s `mapError`. The page-level views are `ErrorPage`, `AsyncContent` and `ConflictNotice` in `src/headless/Feedback`, and `PageMessage` in `src/ui`. Success is an inline `StatusLine` next to the button that caused it, as in the design; there are no toasts.

## Routes and shell (`src/app`)

- Paths live in `config/routes.ts` (`paths.room(id)`), and the navigation in `config/navigation.ts`. Pages load on demand.
- `SessionGate` (auth module) holds the app until the start-up sign-in check is done. `RequireAuth` sends visitors to `/login` and brings them back afterwards; `GuestOnly` keeps signed-in users off the sign-in pages.
- On tablets and desktops the design's top pill navigation is used. On phones a bottom bar holds Today, Bookings, Rooms and Search, and the rest sits under More.
- A crashed page shows `RouteErrorPage` in place of that page only; unknown paths show `NotFoundPage`. An offline banner appears when the device loses its connection.

## Mock backend and adapting to the real one

`npm run dev:mock` runs the whole app against the mock backend in `src/mocks` (see its README for test accounts and simulated outages). Real builds leave the mock out.

The frontend follows the published contract (`contract/`). Where no contract exists yet, it follows the proposal in `src/shared/contract`. When a backend service ships with different paths or field names, only the layer that talks to it changes:

| Layer | Holds | Changes when the backend differs |
|---|---|---|
| `config/endpoints.ts` | Every path | Path names |
| `shared/contract/*` | Request and response DTOs, as sent on the wire | Field names and shapes |
| `modules/<name>/services/` | Calls plus a mapper from DTOs to the module's own model | Mapping and request building |
| `src/mocks/handlers` | The mock server | Kept in step with the DTOs |
| `shared/http/ApiError.ts` | Error envelope parsing (contract envelope and Problem Details) | A new error envelope |

Hooks, headless components, UI and pages only see the module's own model (for example `Room`, not `ListingRoom`). Business behaviour, and the requirement it covers, therefore stays the same when the backend changes.

## Global state (`src/state`)

Built with React's `useReducer` + `useContext`, one context pair per slice. `AppStateProvider` (mounted in `main.tsx`) composes the slices. Only the session lives here. Server data (rooms, bookings, ...) belongs to module hooks, not global state.

- **Session** has status `restoring` → `authenticated` | `anonymous`, plus the user and why the last session ended.
- State and actions are separate contexts, so components that only dispatch don't re-render when the session changes.
- **The access JWE is never in React state or storage.** It lives in memory in `sessionBridge`, which is how the HTTP library (outside React) reads it. The refresh token is an HttpOnly cookie the SPA never sees.
- The JWE is encrypted, so user details come from auth response bodies, never from decoding the token.

Use it from a module hook, never from UI (lint rule):

```ts
import { useSession } from '@/state'

const { user, isAuthenticated, startSession, endSession, updateUser } = useSession()
startSession({ accessToken, expiresIn, user })   // after login / SSO / restore
endSession()                                      // after logout ('expired' is set automatically)
```

The auth module must resolve the start-up `restoring` status: call `http.refreshAccessToken()` once, then `startSession(...)` or `markRestoreFailed()`.

## HTTP library (`src/shared/http`)

Follows the frontend REST contract on SwaggerHub (`rmit-271/roomscanner-provider-portal-frontend-api` 1.0.0-draft). It currently covers **Catalogue and Search only**; auth paths are placeholders until the Account contract is published. Services call `http.get/post/put/patch/delete` on the `HttpClient` instance (FE-S03 helper class; call methods on `http`, do not destructure them). Paths and per-endpoint policies come from [`src/config/endpoints.ts`](src/config/endpoints.ts), never string literals.

```ts
import { endpoints, requestPolicies } from '@/config/endpoints'
import { http, type CursorPage } from '@/shared/http'

http.get<CursorPage<ListingRoom>>(endpoints.catalogue.rooms, { query: { branchId, status: 'ACTIVE', cursor }, signal })
http.patch<ListingRoom>(endpoints.catalogue.room(roomId), { capacity: 3, version: room.version })
http.post<ListingRoomImages>(endpoints.catalogue.roomImages(roomId), formData, requestPolicies.imageUpload)
http.request('POST', endpoints.catalogue.archiveRoom(roomId), requestPolicies.archiveRoom) // 200 archived / 202 pending
http.get<RatingStatistics>(endpoints.ratings, { query: { scope: scopes.join(',') }, ...requestPolicies.ratings })
```

| Concern | Behaviour |
|---|---|
| URL | `env.gatewayUrl` (origin only, `VITE_GATEWAY_URL`) + full contract path (`/api/v1/...`). Endpoint builders URL-encode IDs. Array query values repeat the key (`amenities`); comma lists are joined by the caller (`scope`) |
| Headers | Only `Accept` and the Bearer JWE (unless `auth: false`). The contract declares no custom headers, and sending extra ones cross-origin would also need the gateway's CORS to allow them |
| Concurrency | `version` goes **in the body** (PATCH room, PUT image order). A stale version returns 409 `VERSION_CONFLICT`: `error.isVersionConflict` |
| Paging | Cursor-based: `{ cursor, limit ≤ 50 }` → `CursorPage<T>` `{ items, nextCursor }`. Pass `nextCursor` back until it is `null` |
| Body | Objects as JSON. `FormData` sent as multipart (`file` field for room images) |
| Timeout / cancel | 15 s per attempt by default (`timeoutMs`). Pass an `AbortSignal` to cancel |
| 401 | One refresh shared by all concurrent calls, then resend. Only a refresh answered 400/401/403 ends the session (`endReason: 'expired'`, reported once); 408/429/5xx/network keep it. A late 401 after the session ended doesn't refresh again. It also refreshes ahead of expiry and doesn't send the request if that refresh is rejected. Login/register 401s are passed through as-is |
| Retries | Network errors, timeouts, 502/503/504 and 429 with `Retry-After`. A `Retry-After` over 10 s (any status) is returned to the UI instead of waited out. Up to 2 retries with jittered backoff, **only for GET or requests marked `idempotent`** (the contract marks room archive as repeatable). Creates and version-checked edits are never resent. Ratings are not resent by the client: the backend already resends to CP after 1 s / 3 s / 9 s inside one call (`requestPolicies.ratings`: 20 s timeout). `AUTH_UNAVAILABLE` (login breaker open) fails fast |
| Errors | Always an `ApiError` built from the contract envelope `{code, message, details: [{field, issue}]}`: `kind` (`http`, `network`, `timeout`, `aborted`, `invalid-response`), `status`, `code` (`ApiErrorCode`), user-readable `message`, `issues`, `fieldErrors` (by field), `retryAfterSeconds`, plus helpers like `isValidation`, `isNotFound`, `isVersionConflict` |

Hooks branch on `ApiError`. For example, on `RATINGS_UNAVAILABLE` after the retries, show "Ratings are unavailable right now." (as the contract says). A 404 means absent **or** owned by another provider; the contract does not distinguish them.
