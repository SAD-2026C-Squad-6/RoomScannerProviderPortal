# RoomScanner Provider Portal — frontend

React + Vite + TypeScript + Tailwind SPA, with `@headlessui/react` for the headless layer. Served by Nginx on Machine 3 in production.

Architecture and requirements: [`docs/context.md`](../docs/context.md) §6.6 and [`docs/c4/`](../docs/c4/README.md).

## Commands

```bash
cp .env.example .env.local   # optional, defaults work with a local gateway on :8080
npm install
npm run dev            # http://localhost:5173, /api proxied to the gateway
npm run typecheck
npm run lint           # oxlint
npm test               # Vitest (happy-dom + Testing Library)
npx playwright install chromium   # once per machine or after upgrading Playwright
npm run test:e2e       # Chromium smoke test; starts Vite on port 5174
npm run test:coverage  # target: hooks + services >= 70%
npm run build
```

## Docker

```bash
docker build -t pp-frontend --build-arg VITE_API_BASE_URL=https://<gateway>/api/v1 .
docker run -p 3000:80 pp-frontend
```

`VITE_*` variables are baked in at build time, so pass the gateway URL as a build arg.

## Layout

```
src/
  pages/            route-level pages
  modules/<name>/   auth, profile, rooms, discounts, bookings, ratings, pms
    components/     UI only
    hooks/          state + behaviour; the only callers of services
    services/       the only code that knows URLs
  headless/         the only place that imports @headlessui/react
  shared/http/      HTTP library (GET/POST/PUT/PATCH/DELETE)
  shared/operations/ poller for 202 + operationId responses
  state/            global state, accessed through hooks only
  config/           env and endpoint config
  utils/            validators and helpers
  test/             Vitest setup
```

## Layer rules (enforced by `npm run lint`)

Configured as `no-restricted-imports` / `no-restricted-globals` overrides in [`.oxlintrc.json`](.oxlintrc.json). A violation fails lint with a message naming the rule.

| Layer | May not import / use |
|---|---|
| UI (`components/`, `pages/`, `App.tsx`) | services, `shared/http`, `shared/operations`, `state`, `@headlessui/react`, `fetch` |
| Hooks | components, pages, `shared/http`, `@headlessui/react`, `fetch` |
| Services | components, hooks, pages, `state`, `headless`, React, `fetch` (use `shared/http`) |
| `headless/` | modules, pages, services, HTTP, `state` (callbacks through props only) |
| `shared/` | modules, pages, `headless` |
| `state/` | modules, pages, `headless`, `shared` |
| `config/`, `utils/` | every other layer, React |

Across modules, import only a module's public index (`@/modules/<name>`), never its `components/`, `hooks/` or `services/`; use relative imports inside your own module. Test files and `src/test/` are exempt.

If a rule blocks you, the dependency is probably pointing the wrong way. Fix the design rather than disabling the rule.

Rules: UI -> hook -> service (UI never calls a service directly); no `fetch` in UI files; strict TypeScript; every page responsive from 375 px to 1440 px.

Import with the `@/` alias (`@/shared/http`), which maps to `src/`.
