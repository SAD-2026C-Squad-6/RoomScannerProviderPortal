# API contracts

- `provider-portal-frontend.openapi.yaml` (1.1.0-draft) is the authoritative contract for every endpoint the portal calls. Each operation carries `x-contract-status`: `agreed-draft` for Catalogue, Search and Ratings, or `proposed` for Account, Booking and Discounts. The open questions for the backend squads are listed under `info.x-open-decisions`.
- `catalogue-search.openapi.json` is the Catalogue and Search 1.0.0-draft as published on SwaggerHub (`rmit-271/roomscanner-provider-portal-frontend-api`). It is kept for reference; the YAML includes it unchanged, plus a proposed 422 on image upload.
- `src/shared/contract/*.ts` mirrors the schemas, and `src/mocks` serves them. When a service publishes a different shape, change the YAML, `src/config/endpoints.ts`, the contract types, the module's service mappers and the mocks. Hooks and screens stay as they are.
- To import into SwaggerHub, choose Create New → Import and Document API and upload the YAML, or paste it into the editor of a new version (for example `1.1.0-draft`) of the existing API. Check it locally first with `npx @redocly/cli lint contract/provider-portal-frontend.openapi.yaml`.
