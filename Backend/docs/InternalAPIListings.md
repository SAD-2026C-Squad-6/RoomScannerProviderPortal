# Internal API listings

REST endpoints the Provider Portal's services offer to the provider web app. Each service has its own section.

- [Catalogue and Search Service](#catalogue-and-search-service)

---

## Catalogue and Search Service

Branches, rooms, amenities and room images. Price, quantity, availability and discounts belong to Booking and payment.

- **Local address:** `http://localhost:8081`. Once the API Gateway exists, call the gateway instead.
- **Who is calling:** every endpoint except `GET /cities` and `GET /images/{imageId}` needs the header `X-Provider-Id: <provider UUID>`. The gateway will set it from the signed-in account; until then, send it yourself.
- **Format:** JSON, except image upload (`multipart/form-data`) and `GET /images/{imageId}` (the image file).

### Endpoints

| Method | Path | What it does | Success |
|---|---|---|---|
| GET | `/cities` | Cities a branch can be in (Vietnam and Australia) | 200 |
| POST | `/branches` | Create a branch | 201 |
| GET | `/branches` | List my branches | 200 |
| GET | `/branches/{branchId}` | One branch | 200 |
| PUT | `/branches/{branchId}` | Edit a branch | 200 |
| GET | `/branches/{branchId}/rooms` | A branch's rooms, without archived ones | 200 |
| POST | `/rooms` | Create a room as a draft | 201 |
| GET | `/rooms/{roomId}` | One room, including an archived one | 200 |
| PATCH | `/rooms/{roomId}` | Change the name, type or capacity | 200 |
| PUT | `/rooms/{roomId}/amenities` | Replace all amenities | 200 |
| DELETE | `/rooms/{roomId}` | Ask for the room to be archived | 202 |
| POST | `/rooms/{roomId}/images` | Upload one image | 201 |
| GET | `/rooms/{roomId}/images` | List a room's images in order | 200 |
| PUT | `/rooms/{roomId}/images/order` | Reorder the images | 200 |
| DELETE | `/rooms/{roomId}/images/{imageId}` | Delete an image | 200 |
| GET | `/images/{imageId}` | The image file itself | 200 |

### Fixed codes

| Field | Values |
|---|---|
| `roomType` | `BUNK`, `SINGLE_TWIN`, `DOUBLE` |
| `amenities` | `FREE_WIFI`, `KITCHEN`, `WASHING_MACHINE`, `PETS_ALLOWED`, `PRIVATE_BATHROOM`, `AIR_CONDITIONING`, `DISABLED_FACILITIES` |
| `status` | `DRAFT`: waiting for Booking and payment, or refused by it (see `draftReason`)<br>`ACTIVE`: live, and the only status that can be edited<br>`ARCHIVE_PENDING`: show as "Archiving"<br>`ARCHIVED`: read-only |
| `priceStatus` | `BEING_SET_UP` for drafts, `UNAVAILABLE` for other rooms until the real price is added (#113), `null` for archived rooms |

### Errors

Every error has a `code`. `errors` lists the fields at fault, and `current` holds the latest data on a conflict.

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "The branch cannot be saved in its current state.",
  "code": "STATE_CONFLICT",
  "errors": {
    "version": { "code": "STALE", "message": "The branch was changed since you read it" }
  },
  "current": {
    "branchId": "0696006e-3634-44ab-ba0a-8ba8cbde4cd0",
    "name": "Saigon Central",
    "address": "2 Le Loi",
    "cityId": "VN-HCM",
    "cityName": "Ho Chi Minh City",
    "countryCode": "VN",
    "version": 2,
    "activeRoomCount": 0
  }
}
```

| HTTP | `code` | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | A field is missing, has the wrong type or is out of range. Also used for a wrong method (405) or content type (415) |
| 401 | `UNAUTHENTICATED` | No `X-Provider-Id` header |
| 404 | `NOT_FOUND` | It doesn't exist, or it belongs to another provider |
| 409 | `STATE_CONFLICT` | Old `version`, the room's status doesn't allow the change, or an `Idempotency-Key` reused for a different request |
| 409 | `LIMIT_REACHED` | The room already has 10 images |
| 413 | `FILE_TOO_LARGE` | The image is over 5 MB |
| 415 | `UNSUPPORTED_FILE` | The file isn't a JPEG or PNG |
| 500, 503 | `INTERNAL` | Our fault, or the database is down (503, try again) |

### Editing and `version`

Edits to a branch, a room or its amenities must send the `version` you last read. If someone changed it since, you get `STATE_CONFLICT` with the latest data in `current`: show it, and let the provider try again.

### Creating safely with `Idempotency-Key`

A double-click or a retry after a lost connection could create the same thing twice. To prevent that, send an `Idempotency-Key` header with the three creates: `POST /branches`, `POST /rooms` and `POST /rooms/{roomId}/images`.

- Make a new random key when the form opens, for example with the `uuid` package. Don't use `crypto.randomUUID()`: browsers only have it on HTTPS and `localhost`, so it fails in a demo over plain HTTP. Send **the same key** every time that form is submitted or retried. Use a new key for the next create.
- **Same key, same request:** nothing new is created. You get the first reply again, with 201.
- **Same key, different request:** 409 `STATE_CONFLICT`, with `errors["Idempotency-Key"].code` set to `REUSED`.
- **If the create fails,** the key is free again, so the provider can correct the form and resend it with the same key.
- Keys are 1 to 128 characters, belong to one provider and last 24 hours.

The header is optional, but without it every request creates something new.

### Branches

`POST /branches`, and `PUT /branches/{branchId}` with `version` added:

```json
{
  "name": "Saigon Central",
  "address": "1 Le Loi",
  "cityId": "VN-HCM"
}
```

- `name` is at most 255 characters and `address` at most 500. All three fields are required.
- `cityId` comes from `GET /cities`. It can't change once the branch has had any room.

Reply (a list of these for `GET /branches`):

```json
{
  "branchId": "0696006e-3634-44ab-ba0a-8ba8cbde4cd0",
  "name": "Saigon Central",
  "address": "1 Le Loi",
  "cityId": "VN-HCM",
  "cityName": "Ho Chi Minh City",
  "countryCode": "VN",
  "version": 1,
  "activeRoomCount": 0
}
```

### Rooms

`POST /rooms`:

```json
{
  "branchId": "0696006e-3634-44ab-ba0a-8ba8cbde4cd0",
  "name": "Deluxe",
  "roomType": "DOUBLE",
  "capacity": 2,
  "amenities": ["FREE_WIFI"],
  "nightlyPrice": 5000,
  "currency": "USD",
  "startingQuantity": 3,
  "packageId": null
}
```

- `nightlyPrice` is in **whole cents**, so 5000 is $50.00. Decimals are refused.
- `currency` must be `USD`, `capacity` 1 to 20 and `startingQuantity` 0 to 1000.
- `amenities` and `packageId` are optional.
- The price, quantity and package go to Booking and payment. They aren't stored here, so they aren't in the reply.

Reply (a list of these for `GET /branches/{branchId}/rooms`):

```json
{
  "roomId": "12dc8fa4-319a-45a5-a25b-cf561cb19970",
  "branchId": "0696006e-3634-44ab-ba0a-8ba8cbde4cd0",
  "name": "Deluxe",
  "roomType": "DOUBLE",
  "capacity": 2,
  "status": "DRAFT",
  "draftReason": null,
  "version": 1,
  "amenities": ["FREE_WIFI"],
  "images": [],
  "priceStatus": "BEING_SET_UP",
  "archivedAt": null
}
```

When the room has images, each entry in `images` looks like `{ "imageId": "...", "url": "/images/...", "position": 1 }`.

`PATCH /rooms/{roomId}` changes only the fields you send:

```json
{
  "version": 2,
  "name": "Deluxe Sea View"
}
```

`PUT /rooms/{roomId}/amenities` replaces the whole set. An empty list removes them all, and sending the same set again changes nothing:

```json
{
  "version": 3,
  "amenities": ["FREE_WIFI", "KITCHEN"]
}
```

`DELETE /rooms/{roomId}` needs no body. The room becomes `ARCHIVE_PENDING`, and `ARCHIVED` once Booking and payment has closed it. It then leaves the room list, but `GET /rooms/{roomId}` still opens it, read-only.

### Room images

Only an `ACTIVE` room's images can change. Any of the provider's rooms can list them.

`POST /rooms/{roomId}/images` takes `multipart/form-data` with one part named `file`: a JPEG or PNG of at most 5 MB. A room can have 10 images. New images go last.

```json
{
  "imageId": "b6a6a027-23eb-4779-8119-bee8fb25ddf9",
  "roomId": "12dc8fa4-319a-45a5-a25b-cf561cb19970",
  "url": "/images/b6a6a027-23eb-4779-8119-bee8fb25ddf9",
  "contentType": "image/png",
  "position": 1,
  "sizeBytes": 128
}
```

`position` runs from 1 without gaps, and position 1 is the cover. `url` is a path, so add the service's or gateway's address in front.

`PUT /rooms/{roomId}/images/order` must list every image of the room exactly once, in the new order:

```json
{
  "imageIds": [
    "9a23d4cd-0a20-44a0-9aac-cfb097c2c9bb",
    "b6a6a027-23eb-4779-8119-bee8fb25ddf9"
  ]
}
```

Listing, reordering and deleting all reply with the room's images in order.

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
