# Local development only. Requires Inventory Service running with dev profile.
# No HTTP token issuance endpoint is provided. Token expires in 3 minutes.
$ErrorActionPreference = "Stop"
if (-not $env:INVENTORY_SERVICE_SECRET) { throw "Set INVENTORY_SERVICE_SECRET first." }
$key = [Convert]::FromBase64String($env:INVENTORY_SERVICE_SECRET)
if ($key.Length -lt 32) { throw "Service key must contain at least 32 random bytes." }
function Base64Url([byte[]]$Bytes) {
    [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+','-').Replace('/','_')
}
$now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$header = @{alg="HS256";typ="JWT"} | ConvertTo-Json -Compress
$payload = @{iss="lg-ecommerce-internal";sub="dev-order-service";aud=@("inventory-service");iat=$now;exp=($now+180);scope="inventory:reserve inventory:read inventory:confirm inventory:release inventory:availability inventory:stock-read"} | ConvertTo-Json -Compress
$unsigned = (Base64Url ([Text.Encoding]::UTF8.GetBytes($header))) + "." + (Base64Url ([Text.Encoding]::UTF8.GetBytes($payload)))
$hmac = [Security.Cryptography.HMACSHA256]::new($key)
try { $signature = Base64Url ($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($unsigned))); "$unsigned.$signature" }
finally { $hmac.Dispose() }
