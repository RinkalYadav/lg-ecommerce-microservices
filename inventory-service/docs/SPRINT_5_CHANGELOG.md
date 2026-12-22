# Sprint 5 changes
New module inventory-service including POM, source, tests, local properties, development profile, all documentation, schema scripts and optional Postman assets.
Apply docs/integration/sprint5-existing-services.patch:
- Product Service: internal metadata authentication filter and controller; existing user filter excludes only metadata matcher; exact authority requirement; env configuration; regression test.
- API Gateway: route index 3 for /api/inventory; public numeric GET availability, deny both internal route families; regression tests.
- Config repository: add supplied inventory-service.properties. Product metadata issuer optional (already local).
- No source changes to User Service, Eureka, Config Server, root POM, Cart, Order or Payment Service. Existing code remains in your repository. No actual Git changes to your local machine have been made.
