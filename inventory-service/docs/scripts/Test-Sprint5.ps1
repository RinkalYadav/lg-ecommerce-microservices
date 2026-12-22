# Run from the microservices repository root. Stops at the first failing module.
$ErrorActionPreference = "Stop"
foreach ($module in @("inventory-service","user-service","product-service","api-gateway")) {
    Write-Host "Testing $module..."
    mvn -f "$module/pom.xml" clean test
    if ($LASTEXITCODE -ne 0) { throw "$module tests did not pass; see $module/target/surefire-reports" }
}
