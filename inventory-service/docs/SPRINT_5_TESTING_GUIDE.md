# Automated test guide
## Normal test suite
From repository root:
```powershell
mvn -f inventory-service/pom.xml clean test
mvn -f product-service/pom.xml clean test
mvn -f api-gateway/pom.xml clean test
mvn -f user-service/pom.xml clean test
```
H2 test configuration disables live Eureka and Config; actual authentication filters run, real JWT fixtures, mock HTTP User and Product endpoints via SimpleDiscoveryClient. test properties plus @DynamicPropertySource pin signing keys so JWT_SECRET cannot accidentally override them. Clock is controllable. Test keys are deliberately public fixtures; never deploy them.
If failing, send relevant failure from:
```powershell
Get-Content .\inventory-service\target\surefire-reports\*.txt
```
Report actual counts from Maven; expected historical baseline 243 is user-reported, not fresh verification. Root POM is not an aggregator for all services, so use individual commands instead.
## MySQL concurrency – all eight scenarios
Prerequisite MySQL 8+, isolated schema lg_ecommerce_inventory_sprint5_test (run create-test-database.sql). Assign a limited user with privileges only on that schema. These tests CREATE-DROP tables and clear test data. Never grant this user access to development or production schemas.
```powershell
$env:INVENTORY_MYSQL_TEST = "true"
$env:INVENTORY_TEST_DB_USER = "your_dedicated_test_user"
$env:INVENTORY_TEST_DB_PASSWORD = "your_test_password"
mvn -f inventory-service/pom.xml "-Dtest=InventoryMySqlConcurrencyTest" test
Remove-Item Env:INVENTORY_MYSQL_TEST
```
Opt-in suite uses fixed local schema regardless of normal DB_URL and does not use DB_PASSWORD. Run normal H2 suite without opt-in. Each concurrency scenario uses independent executor threads and operations/transactions plus a start latch:
- 20 simultaneous one-unit reservations from stock 10; 10 success, 10 conflict; reserved 10.
- Duplicate confirmation; one deduction.
- Confirm versus release; one terminal winner.
- Confirmation exactly at expiration versus cleanup; no deduction.
- Removal versus reservation; invariant.
- Duplicate initialization; one inventory row.
- Duplicate stock addition with the same idempotency key; one mutation.
- Multiple expiration workers; one expiration movement.
Assert movement history and final quantities. H2 is only a preliminary verification; actual MySQL evidence remains required.
## Runtime sanity checks (no Postman required)
After setup and all services UP, use a real existing seller/admin bearer from login; store token in a variable without printing. Replace product ID with active product owned by seller. Use a fresh product with no inventory for initialization.
```powershell
$base = "http://localhost:8080/api/inventory"
$productId = 101
$headers = @{ Authorization = "Bearer $sellerToken"; "Idempotency-Key" = [guid]::NewGuid().ToString() }
Invoke-RestMethod "$base/test" -Headers $headers
Invoke-RestMethod $base -Method Post -Headers $headers -ContentType "application/json" -Body (@{ productId=$productId; initialQuantity=10 } | ConvertTo-Json)
Invoke-RestMethod "$base/$productId/availability?quantity=2"
Invoke-RestMethod "$base/$productId" -Headers $headers
```
To exercise trusted endpoints directly with Inventory running dev profile:
```powershell
$trusted = & .\inventory-service\docs\scripts\New-InventoryDevToken.ps1
$direct = "http://localhost:8083/api/inventory/internal/reservations"
$headers = @{ Authorization="Bearer $trusted"; "Idempotency-Key"=[guid]::NewGuid().ToString() }
# requesterId must be a real verified customer ID, substitute yours.
$r = Invoke-RestMethod $direct -Method Post -Headers $headers -ContentType "application/json" -Body (@{productId=$productId;quantity=2;requesterId=25;referenceId=[guid]::NewGuid().ToString()} | ConvertTo-Json)
$headers["Idempotency-Key"] = [guid]::NewGuid().ToString()
Invoke-RestMethod "$direct/$($r.reservationId)/confirm" -Method Post -Headers $headers
```
Check private stock now has total 8, reserved 0. Repeat confirm with same and new key; total remains 8. Confirm/release through Gateway must never reach Inventory. Expiration can be tested by reducing config TTL to 1 minute only against dev test data and waiting or via automated injected Clock.
Postman is optional, not needed for the above. Collection's requests mutate development data; use fresh setup. Sequential Postman runs cannot prove concurrency.
