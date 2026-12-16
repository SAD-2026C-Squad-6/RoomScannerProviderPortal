# Internal API listings

REST endpoints the Provider Portal's services offer to the provider web app. Each service has its own section.

- [Catalogue and Search Service](#catalogue-and-search-service)

---

## Catalogue and Search Service

Branches, rooms, amenities and room images. Price, quantity, availability and discounts belong to Booking and payment.

- **Contract:** [SwaggerHub](https://app.swaggerhub.com/apis-docs/rmit-271/roomscanner-provider-portal-frontend-api/1.0.0-draft) has every request and reply with examples. This page covers how the service behaves and where it still differs from the contract.
- **Local address:** `http://localhost:8081`. Once the API Gateway exists, call the gateway instead. The paths are the same.
- **Who is calling:** every endpoint except `GET /reference-data` and `GET /images/{imageId}` needs the header `X-Provider-Id: <provider UUID>`. The gateway will set it from the signed-in account; until then, send it yourself.
- **Format:** JSON, except image upload (`multipart/form-data`) and `GET /images/{imageId}` (the image file).

### Endpoints

Every path starts with `/api/v1/catalogue`.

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
| GET | `/images/{imageId}` | The image file itself | 200 |

Search and ratings are in the contract but not built yet.

### Where it differs from the contract

Added here, still to be added to the contract:

- Three more amenities: `PRIVATE_BATHROOM`, `AIR_CONDITIONING` and `DISABLED_FACILITIES`.
- Editing a branch, listing a room's images, and the `Idempotency-Key` header.
- `activeRoomCount` on a branch, and `current` on a conflict.
- 409 when archiving a draft, or when deleting an image of a room that isn't active.

In the contract, but not complete here yet:

- `providerCategory` is `null` until the provider's profile arrives from the Account Service (#106).
- `thumbnailUrl` and `fullUrl` are the same path on this service, so add the gateway's address in front. They become two `https://` links with Cloudinary (#111).
- `sellable` is always `null`, with `sellableStatus` set to `UNAVAILABLE`, until the price is read from Booking and payment (#113).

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
| 415 | `UNSUPPORTED_MEDIA_TYPE` | The file isn't a JPEG or PNG |
| 422 | `INVALID_REQUEST` | A field is missing, out of range, or not one this request takes |
| 500, 503 | `SERVICE_UNAVAILABLE` | Our fault, or the database is down (503, try again) |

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

### Local testing only

Until Booking and payment replies over Kafka, these two stand in for it. They exist only when `SPRING_PROFILES_ACTIVE=dev`, so never enable that in the deployment.

| Method | Path | Body | Stands in for |
|---|---|---|---|
| POST | `/dev/booking-replies/rooms/{roomId}/sellable` | `{ "accepted": true }`, or `{ "accepted": false, "reason": "..." }` | Booking accepting or refusing a draft |
| POST | `/dev/booking-replies/rooms/{roomId}/closed` | None | Booking closing a room that is being archived |
