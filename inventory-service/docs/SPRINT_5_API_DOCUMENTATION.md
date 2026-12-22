# Inventory API
Base direct: http://localhost:8083. Public gateway: http://localhost:8080. Internal APIs direct only. All mutations require Idempotency-Key: 1–128 characters [A-Za-z0-9._:-].
| Method | Path (relative to /api/inventory) | Auth | Body / query | Success |
|---|---|---|---|---|
| GET | /test | User token | none | 200 message |
| POST | / | Owner SELLER / ADMIN | productId, initialQuantity | 201 inventory |
| GET | /{productId} | Owner / ADMIN / stock-read scope | none | 200 inventory |
| POST | /{productId}/stock/add | Owner / ADMIN | quantity, reason | 200 inventory |
| POST | /{productId}/stock/remove | Owner / ADMIN | quantity, reason | 200 inventory |
| GET | /my-inventory | SELLER | page, size, sort | 200 page |
| GET | /admin | ADMIN | page, size, sort, productId, sellerId, lowStockThreshold, outOfStock | 200 page |
| GET | /{productId}/movements | Owner / ADMIN | page, size, sort, movementType | 200 page |
| GET | /{productId}/availability | Public | optional quantity | 200 availability |
| POST | /availability/batch | User / availability scope | items [{productId,quantity}], 1–50 | 200 allAvailable + items |
| POST | /internal/reservations | reserve scope | productId, quantity, referenceId, requesterId | 201 reservation |
| GET | /internal/reservations/{reservationId} | read scope + creating service | none | 200 reservation |
| POST | /internal/reservations/{reservationId}/confirm | confirm scope + creating service | none | 200 reservation |
| POST | /internal/reservations/{reservationId}/release | release scope + creating service | none | 200 reservation |
Inventory: id, productId, sellerId, totalQuantity, reservedQuantity, availableQuantity (derived), createdAt, updatedAt.
Reservation: UUID, productId, referenceId, quantity, status, expiresAt, createdAt, confirmedAt, releasedAt.
Public availability: productId, inStock, availabilityStatus; quantity form returns requestedQuantity and available instead of inStock. Status IN_STOCK, OUT_OF_STOCK, NOT_INITIALIZED. No physical quantity or seller ID.
Page structure: content, pageNumber, pageSize, totalElements, totalPages, first, last. Defaults page=0,size=10,sort=createdAt,desc. Size 1–100. Stock sort fields: id, productId, sellerId, totalQuantity, reservedQuantity, createdAt, updatedAt. Movement: id, createdAt, movementType, quantity. ID tie-breaker uses the same direction.
Responses: 400 malformed/invalid; 401 missing/invalid JWT or disabled/deleted user; 403 role/scope/ownership; 404 missing/invisible product/inventory/reservation; 409 insufficient quantity, duplicate, reservation lifecycle or concurrency conflict; 503 downstream verification unavailable; 500 unexpected error. JSON error includes status and message. Repeat/unknown query fields rejected.
Swagger: dev only, /swagger-ui/index.html; groups inventory and trusted-reservations. The mutation implementation returns persisted JSON snapshots to ensure exact replay; the API contract above defines their DTO shape.
