# Sprint 5 — Inventory Service implementation report
Project: LG E-Commerce Microservices | Developer: Rinkal Yadav | Sprint: 5 | Scope: LG-127–LG-134
**Source implementation candidate — pending fresh build and runtime verification.** Do not mark Jira tasks Done or update the roadmap to 34/110 until your local verification and PR are complete.

## Scope and delivery decision
Inspected the supplied Sprint 4 latest microservices repository and centralized config ZIP. The Maven, security and downstream communication patterns match Java 17, Spring Boot 4.1.1, Spring Cloud 2025.1.3, JJWT 0.12.6 and Springdoc 3.2.1. User Service already exposes /api/users/me; Gateway is Web MVC. Root POM is not a multi-module reactor. As requested in the established implementation approach, only the new inventory-service is delivered, with a narrow, reviewable existing-service patch, central config file and optional Postman inside that archive. The original specification asked for three full repository ZIPs; this deliberately avoids regenerating or replacing completed services.

| Jira | Work delivered | Verification |
|---|---|---|
| LG-127 | independent module / port 8083 / database / discovery / config / health / Swagger / metrics | Source; local runtime pending |
| LG-128 | inventory, reservation, movements, durable operation records, constraints/indexes/versions | Source; generated SQL pending |
| LG-129 | initialization, stock adjustments, owner/admin reads, lists, history | Source + tests not run |
| LG-130 | public quantity availability, batch, product visibility | Source + tests not run |
| LG-131 | scoped reservation create/read/release, expiration scheduler, UTC clock | Source + tests not run |
| LG-132 | confirm, state transitions, no double deduction | Source + tests not run |
| LG-133 | inventory-first row locks / durable replay / transactional audit; eight H2 and MySQL scenarios | Source + tests not run |
| LG-134 | current-account verification, trusted catalog metadata, minimal Product/Gateway patch | Patch apply check passed against uploaded baseline; runtime pending |

## Files and architecture
- Main module: pom.xml; application.properties / application-dev.properties; InventoryServiceApplication; config ClientConfig, SecurityConfig, OpenApiConfig; controllers InventoryController / InternalReservationController / Queries; request/response records; four entities; enums; repositories; InventoryService + InventoryTransactions; mapper; ReservationCleanup; current account / product clients; user and service JWT validators; exception handler.
- Tests: H2 HTTP/security integration, H2 concurrency, isolated opt-in MySQL concurrency, entity, JWT/service-token and Mockito availability tests.
- Existing integration patch: two new Product Java classes, narrow edits to Product SecurityConfig, JwtAuthenticationFilter and application.properties, Product integration test extension, Gateway SecurityConfig and route properties, Gateway integration test extensions. No User, Config Server, Eureka, root POM or other service implementation replaced.
- Database relationships and invariant enforcement: see DATABASE_DESIGN. Endpoint contracts: API_DOCUMENTATION. Separate signing keys and scopes: SECURITY_DESIGN. Lock order, idempotency snapshots and transaction boundaries: CONCURRENCY_DESIGN. Scheduler and terminal transitions: RESERVATION_LIFECYCLE.
- Central config and monitoring job examples under docs/integration. Optional Postman collection has 24 folders / 64 requests; actual execution not performed.

## Evidence and verification
| Check | Result |
|---|---|
| Source layout and dependency version comparison | Checked against submitted Sprint 4 |
| Java syntax parse with JDK compiler API, Java 17 language mode | Passed; no syntax errors (not type-resolution or Maven compilation) |
| Existing-service patch | git apply --check passed against a temp repository containing exact uploaded baseline file bytes |
| Maven availability | No Maven executable; existing wrapper could not download Maven 3.9.16 |
| User Service Maven tests | Not executed; user-reported baseline 130 expected |
| Product Service Maven tests | Not executed; user-reported baseline 18 expected, patch adds coverage |
| API Gateway Maven tests | Not executed; user-reported baseline 95 expected, patch adds coverage |
| Inventory H2 tests | Written; not executed |
| Inventory MySQL concurrency | Written (all eight); not executed; requires isolated MySQL |
| Root build | Not run; individual modules required |
| Eureka, Config Server, gateway, MySQL, Swagger, Prometheus runtime | Not executed |
| Git branch / commit / PR / merge | Not performed; steps in SETUP_GUIDE |

No executed count, pass count, failure count, error count, skip count or BUILD SUCCESS is claimed for this Sprint 5 source. The historical 243 total is an expected baseline only; fresh Surefire summaries are required.

## Acceptance coverage map (source/test intent, not confirmed outcomes)
| Criteria | Source/test evidence | Remaining verification |
|---|---|---|
| AC01–02 | module POM and baseline comparison | Maven compile |
| AC03–10 | config, actuator, patch, monitoring example | launch stack, DB, discovery, config and Prometheus scrape |
| AC11–16 | initialize/owner/duplicate/invalid/zero validation; integration & concurrency | run tests |
| AC17–24 | adjust/limit/owner/audit/admin spec; stockAndIdempotency, stock history, role/overflow checks | run tests |
| AC25–31 | public availability, quantity and batch, visibility; availabilityAndBatch, initializationAndVisibilityEdges, Mockito batch | run tests |
| AC32–45 | reserve/transition/expiration state rules; reservationTransitionsAndExpiry, internalAuthenticationAndResourceOwner, invalidInputsAndDuplicateReference, entity tests | run tests |
| AC46–53 | AbstractConcurrencyCases (8 scenarios inherited in both DB suites) | run H2 and isolated MySQL |
| AC54–55 | transactional rollback and DB checks; constraintAndFailedTransaction, model and concurrency tests | run tests; verify actual MySQL constraints; further injected movement failure test desirable |
| AC56–63 | security filters, verified account/ownership, token scope, JWT tests | run H2 and live authenticated requests |
| AC64 | Gateway patch and regression tests | apply/build/run Gateway |
| AC65 | env references; public deterministic test fixtures confined to tests | verify git staged files; configure distinct secrets |
| AC66–69 | RestClient, independent DB, mocked downstream HTTP and gateway patch | live authenticated verification |
| AC70–71 | Swagger/groups, query validation, stable page, filtering | run tests and dev Swagger |
| AC72–75 | test suite and commands; source parse only | **not met until actual Maven/MySQL execution** |
| AC76 | optional Postman 24 folders, environment blank secrets | import/run only if desired |
| AC77 | one focused Inventory ZIP with integration assets | intentional deviation from originally requested three full archives |
| AC78–80 | documentation, limitations, patch check, Git workflow | review and create PR after actual test evidence |

## Known limitations / decisions
- No Maven dependencies available in this environment, so even compilation is not confirmed. Fix any compiler/test issues on your local Maven run before merge; do not disable security or tests.
- Hibernate ddl-auto=update is retained for dev; production migrations, database collation policy and real MySQL CHECK enforcement require verification. The business reference uniqueness uses DB collation.
- Scope and issuer separation via HMAC is an interim model; future Order Service must securely verify requester identity, obtain scoped service credentials and isolate direct internal endpoints on a private network. No mint endpoint. Development token script is local only.
- Product state can change after synchronous verification. Local DB locks cannot solve cross-service consistency. Existing unexpired reservations remain confirmable; release/expiry continue independently of Product Service.
- Durable operation records are retained indefinitely at this stage; production retention requires reviewing safe retry window. Cleanup bounded to one batch/poll; expired quantities can remain conservatively reserved until worker or transition releases them.
- Query and request validation are implemented in MVC/DTOs; mutation response snapshots are JSON strings by design and Swagger uses manual contract docs for their response shapes. Add fuller error/schema examples and deployment monitoring hardening as needed.
- Supplied ZIP does not include active Prometheus or Grafana config; provided scrape job and dashboard query guidance instead of modifying unknown infrastructure. Live authenticated service communication, real database and monitoring checks remain pending.
- Integration tests and concurrency scenarios are source coverage, not executed evidence; additional failure-injection and production security tests are recommended.
