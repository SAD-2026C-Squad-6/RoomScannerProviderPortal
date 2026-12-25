# API contracts

- `catalogue-search.openapi.json`: Catalogue and Search REST API, SwaggerHub `rmit-271/roomscanner-provider-portal-frontend-api` 1.0.0-draft. The frontend follows this file. `src/shared/contract/catalogue.ts` mirrors its schemas and `src/mocks` serves it.

Account, Booking and Discounts have no published contract yet. Their shapes are the proposal in `src/shared/contract/account.ts` (and the booking and discount modules), to be reconciled when those services publish theirs.

To refresh the Catalogue contract:

```sh
curl -s https://api.swaggerhub.com/apis/rmit-271/roomscanner-provider-portal-frontend-api/1.0.0-draft | python3 -m json.tool > contract/catalogue-search.openapi.json
```
