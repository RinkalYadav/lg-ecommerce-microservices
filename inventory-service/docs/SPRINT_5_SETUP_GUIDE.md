# Sprint 5 | Setup guide (Windows + IntelliJ + PowerShell)
## Scope
The archive contains ONLY the new Inventory Service module (your preferred Sprint 4 workflow), plus a patch for minimal existing-service changes and a centralized properties file. No existing repository is replaced. The requirement was originally three ZIPs; the single module archive intentionally follows your latest stated approach.
## 1. Create the feature branch
From your **existing** local microservices repository:
```powershell
git status
git switch develop
git pull origin develop
git switch -c feature/sprint-5-inventory-service
```
Stop if Git reports local changes or conflicts; don't discard them.
Extract the downloaded ZIP so that D:\Projects\lg-ecommerce-microservices\inventory-service\pom.xml exists. Do not create an extra nested inventory-service folder.
Remove the tracked placeholder only if it remains:
```powershell
if (Test-Path .\inventory-service\.gitkeep) { Remove-Item .\inventory-service\.gitkeep }
Test-Path .\inventory-service\pom.xml
git status
```
## 2. Minimal Product Service and Gateway integration
From the project root:
```powershell
git apply --check .\inventory-service\docs\integration\sprint5-existing-services.patch
```
If check succeeds:
```powershell
git apply .\inventory-service\docs\integration\sprint5-existing-services.patch
git diff --stat
git status
```
Patch changes only Product security, a new internal metadata controller/filter, Product local properties and regression tests; Gateway security, new route and regression tests. User Service already has /api/users/me; no changes required. Eureka/Config modules, root POM and all other services remain unchanged.
If the check fails, don't force apply. CRLF or later local edits may differ from the ZIP baseline. Review the diff in IntelliJ; manually apply the added lines/classes from the patch or send the error for assistance. Do not use a force/reset command.
## 3. Configuration repository
In D:\Projects\lg-ecommerce-config-repository:
```powershell
git status
git switch main
git pull origin main
git switch -c feature/sprint-5-inventory-config
Copy-Item "D:\Projects\lg-ecommerce-microservices\inventory-service\docs\integration\config-repository\inventory-service.properties" .
git add inventory-service.properties
git commit -m "Sprint 5: Add centralized inventory service configuration"
git push -u origin feature/sprint-5-inventory-config
```
Open a PR to the config repository's current main branch, review, then merge. Optional product issuer property is already defined locally by the patch. Do not copy the example additions file wholesale or commit secret values.
After merge, restart/refresh Config Server and check:
```powershell
Invoke-RestMethod http://localhost:8888/inventory-service/default | ConvertTo-Json -Depth 10
```
Confirm propertySources includes inventory-service.properties and port is 8083.
## 4. MySQL database
Use MySQL Workbench or the mysql CLI. Run docs/database/create-database.sql. Use your existing local DB account with privileges on lg_ecommerce_inventory, or create a least-privilege account. Do not change or delete existing User/Product databases.
Hibernate ddl-auto=update is the same local-development approach as Product Service. New tables and checks will be generated on first startup; inspect SHOW CREATE TABLE afterwards.
## 5. Environment variables
Keep your existing JWT_SECRET (same user-token key used by User, Gateway and Product) and DB_PASSWORD. Generate two different **new** random Base64 keys once, store securely on your machine, and reuse them across restarts:
```powershell
function New-RandomKey {
    $b = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($b); [Convert]::ToBase64String($b) }
    finally { $rng.Dispose() }
}
$env:INVENTORY_SERVICE_SECRET = New-RandomKey
$env:PRODUCT_INVENTORY_SECRET = New-RandomKey
[bool]$env:JWT_SECRET
[bool]$env:DB_PASSWORD
[bool]$env:INVENTORY_SERVICE_SECRET
[bool]$env:PRODUCT_INVENTORY_SECRET
```
All four should be True. PRODUCT_INVENTORY_SECRET must be identical in Product Service and Inventory Service; it must differ from JWT_SECRET and INVENTORY_SERVICE_SECRET. INVENTORY_SERVICE_SECRET is only for authorized future Order Service / Inventory Service (not the Gateway). Variables set in PowerShell apply to child processes only; for IntelliJ add them in Run Configuration > Environment variables, without pasting them into versioned files. Do not print actual keys.
## 6. Build and automated verification
Open inventory-service/pom.xml as a Maven module in IntelliJ. Java 17 and Maven 3.9.x are appropriate. Run tests BEFORE starting services:
```powershell
mvn -f inventory-service/pom.xml clean test
mvn -f product-service/pom.xml clean test
mvn -f api-gateway/pom.xml clean test
mvn -f user-service/pom.xml clean test
```
Run one command at a time. If any fails, inspect target/surefire-reports and fix the root cause; do not skip tests to mark Sprint 5 done. See TESTING_GUIDE for isolated MySQL concurrency tests.
## 7. Start services in separate terminals/run configurations
1. MySQL (3306)
2. Eureka (8761)
3. Config Server (8888)
4. User Service (8081)
5. Product Service (8082, **new patch and PRODUCT_INVENTORY_SECRET required**)
6. Inventory Service (8083)
7. API Gateway (8080)
For local Inventory Swagger and development token fixture only:
```powershell
mvn -f inventory-service/pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"
```
Never use dev profile on a publicly accessible deployment. If you prefer IntelliJ, set Active profiles = dev.
## 8. Quick runtime checks (no Postman required)
```powershell
Invoke-RestMethod http://localhost:8083/actuator/health
Invoke-RestMethod http://localhost:8083/actuator/health/liveness
Invoke-RestMethod http://localhost:8083/actuator/health/readiness
Invoke-RestMethod -Uri "http://localhost:8761/eureka/apps/INVENTORY-SERVICE" -Headers @{Accept="application/json"}
```
Open http://localhost:8761 and verify INVENTORY-SERVICE UP. Open http://localhost:8083/swagger-ui/index.html with dev profile. Use a real active product ID from your Product Service DB:
```powershell
$productId = 101 # replace with existing active product ID
Invoke-RestMethod "http://localhost:8082/api/products/$productId"
Invoke-RestMethod "http://localhost:8083/api/inventory/$productId/availability"
Invoke-RestMethod "http://localhost:8080/api/inventory/$productId/availability"
```
Valid product without inventory returns NOT_INITIALIZED; missing catalog product returns 404, not an empty stock result. Add a seller or admin token from existing login for authenticated verification. Use docs/SPRINT_5_TESTING_GUIDE.md for compact integration checks.
## 9. Commit and PR (only after verification)
```powershell
git status
git add inventory-service product-service api-gateway
git diff --cached --stat
git commit -m "Sprint 5: Implement complete Inventory Service (LG-127 to LG-134)"
git push -u origin feature/sprint-5-inventory-service
```
PR title: Sprint 5 — Complete Inventory Service Implementation
Target: develop. Include actual Maven summaries and MySQL test evidence. No commits/pushes/PRs have been performed for you.
