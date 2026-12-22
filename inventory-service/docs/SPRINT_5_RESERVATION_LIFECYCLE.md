# Reservation lifecycle
| Action | Before | After | Physical stock | Reserved stock |
|---|---|---|---|---|
| Create | None | RESERVED | unchanged | +quantity |
| Confirm before deadline | RESERVED | CONFIRMED | -quantity | -quantity |
| Release before deadline | RESERVED | RELEASED | unchanged | -quantity |
| Expire | RESERVED (deadline reached) | EXPIRED | unchanged | -quantity |
| Confirm again / release again | same terminal status | unchanged | unchanged | unchanged |
| Invalid terminal transition | any incompatible terminal state | 409 | unchanged | unchanged |
Default expiration is 15 minutes, configurable 1–1440. Worker polls every 60s, up to 100 IDs per poll; each expiration is an independent transaction. Deadline comparisons are UTC and injectable Clock. A confirm or release arriving at/after deadline performs EXPIRED, returns 409, and commits release exactly once. A scheduled worker rechecks state and time while locking. Until cleanup, expired stock may be conservatively unavailable; availability is not a reservation guarantee.
