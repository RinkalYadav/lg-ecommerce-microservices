# Uses existing disposable ADMIN and SELLER accounts. PowerShell 7.
# Run against the local environment only. No secrets are printed or committed.
param(
    [string]$Base = 'http://localhost:8080',
    [string]$ProductBase = 'http://localhost:8082',
    [string]$Distro = 'Ubuntu',
    [string]$Prefix = 'lg:dev:product:v1',
    [switch]$StopRedisTest,
    [switch]$TestExpiration
)
$ErrorActionPreference = 'Stop'
function Assert($condition,$message) { if (!$condition) { throw $message }; Write-Host "PASS: $message" }
function Login($role) {
    $email = Read-Host "Existing disposable $role email"
    $secure = Read-Host "$role password" -AsSecureString
    $password = [Net.NetworkCredential]::new('', $secure).Password
    try {
        $login = Invoke-RestMethod "$Base/api/users/login" -Method Post -ContentType 'application/json' -Body (@{email=$email;password=$password}|ConvertTo-Json)
        Assert (-not [string]::IsNullOrWhiteSpace($login.accessToken)) "$role login"
        $headers = @{Authorization="Bearer $($login.accessToken)"}
        $me = Invoke-RestMethod "$Base/api/users/me" -Headers $headers
        Assert ($me.role -eq $role) "$role account verified"
        return $headers
    } finally { Remove-Variable password -ErrorAction SilentlyContinue }
}
function Request($method,$path,$headers,$body=$null) {
    $params = @{Uri="$Base$path";Method=$method;Headers=$headers;TimeoutSec=15}
    if ($null -ne $body) { $params.ContentType='application/json'; $params.Body=($body|ConvertTo-Json -Depth 8 -Compress) }
    Invoke-RestMethod @params
}
function ExpectStatus($status,$method,$path,$headers,$body=$null) {
    try { $null = Request $method $path $headers $body } catch {
        if ([int]$_.Exception.Response.StatusCode -eq $status) { Write-Host "PASS: $method $path returns $status"; return }
        throw
    }
    throw "Expected HTTP $status for $method $path"
}
function Redis([string[]]$arguments) {
    # With authentication, first set REDISCLI_AUTH inside WSL or use a private ACL-based test setup.
    $lines = & wsl.exe -d $Distro -- redis-cli --raw @arguments
    if ($LASTEXITCODE -ne 0 -or ($lines -join ' ') -match 'NOAUTH|ERR|Could not connect') { throw 'Redis command failed' }
    return $lines
}
function DetailKeys($id) { @(Redis @('--scan','--pattern',"${Prefix}:details::*:$id")) }
function Get-Hits {
    $raw = (Invoke-WebRequest "$ProductBase/actuator/prometheus").Content
    $sum=0.0
    foreach($line in ($raw -split '\r?\n')) {
        if($line -match '^product_cache_requests_total\{(?=.*cache="details")(?=.*result="hit")[^}]*\}\s+([0-9.eE+-]+)') {
            $sum += [double]::Parse($Matches[1],[Globalization.CultureInfo]::InvariantCulture)
        }
    }
    $sum
}
Assert ((Redis @('PING')) -eq 'PONG') 'Redis PING'
Assert ((Invoke-RestMethod "$ProductBase/actuator/health").status -eq 'UP') 'Product health'
$configuration=Invoke-RestMethod 'http://localhost:8888/product-service/default'
Assert ($null -ne $configuration.propertySources) 'Config Server returned product configuration'
$eureka=Invoke-RestMethod 'http://localhost:8761/eureka/apps/PRODUCT-SERVICE' -Headers @{Accept='application/json'}
Assert (@($eureka.application.instance | Where-Object status -eq 'UP').Count -gt 0) 'Product registered with Eureka'
$admin=Login 'ADMIN'
$seller=Login 'SELLER'
$categoryId=$null; $productId=$null
$suffix=[guid]::NewGuid().ToString('N')
try {
    $category=Request POST '/api/categories' $admin @{name="S10 $suffix";description='Disposable cache test'}
    $categoryId=$category.id
    $body=@{name='S10 Test Television';description='Disposable cache test';sku="S10-$suffix";brand='LG';price=100;categoryId=$categoryId;imageUrl=$null}
    $product=Request POST '/api/products' $seller $body
    $productId=$product.id
    $href="/api/products/$productId"
    $first=Request GET $href @{}
    $oldKeys=DetailKeys $productId
    Assert ($oldKeys.Count -gt 0) 'Public detail cached'
    $before=Get-Hits
    $second=Request GET $href @{}
    Assert ($first.price -eq $second.price -and (Get-Hits) -gt $before) 'Repeated read hit Redis'
    $body.price=125
    $null=Request PUT $href $seller $body
    Assert ((Request GET $href @{}).price -eq 125) 'Committed price change visible'
    Assert ((Request GET $href @{'Cache-Control'='no-cache'}).price -eq 125) 'Authoritative bypass price'
    $newKeys=DetailKeys $productId
    Assert (@($newKeys | Where-Object {$_ -notin $oldKeys}).Count -gt 0) 'New generation key created'
    $null=Request GET "/api/categories/$categoryId" @{}
    $null=Request GET '/api/categories' @{}
    $renamed="S10 renamed $suffix"
    $beforeRename=DetailKeys $productId
    $null=Request PUT "/api/categories/$categoryId" $admin @{name=$renamed;description='Updated'}
    Assert ((Request GET $href @{}).category.name -eq $renamed) 'Category change invalidates product'
    Assert ((Request GET "/api/categories/$categoryId" @{}).name -eq $renamed) 'Category details refreshed'
    $null=Request GET "/api/products?categoryId=$categoryId" @{}
    $null=Request GET "/api/products?categoryId=$categoryId&sortDir=asc" @{}
    $ttlKey=(@(DetailKeys $productId) | Where-Object {$_ -notin $beforeRename} | Select-Object -First 1)
    if(!$ttlKey){throw 'Cannot find current test detail key'}
    $generation=(($ttlKey -split "::",2)[1] -split ":",2)[0]
    $catalogKeys=@(Redis @('--scan','--pattern',"${Prefix}:catalog::${generation}:*"))
    Assert ($catalogKeys.Count -ge 2) 'Catalog variants cached (isolated local run recommended)'
    Assert ([long](Redis @('PTTL',$ttlKey)) -gt 0) 'Cache key has TTL'
    if($TestExpiration) {
        # Cap wait at 20 seconds; use short TTL override before startup.
        $deadline=(Get-Date).AddSeconds(20)
        while ((Redis @('EXISTS',$ttlKey)) -eq '1' -and (Get-Date) -lt $deadline) {Start-Sleep -Milliseconds 250}
        Assert ((Redis @('EXISTS',$ttlKey)) -eq '0') 'Observed expiration; use short test TTL'
        $null=Request GET $href @{}
        Assert (@(DetailKeys $productId).Count -gt 0) 'Detail repopulated'
    }
    if($StopRedisTest) {
        Write-Host 'Stopping dedicated local Redis only; other Redis users must not be active.'
        & wsl.exe -d $Distro -- sudo service redis-server stop
        if($LASTEXITCODE -ne 0){throw 'Redis stop failed'}
        try {
            Assert ((Request GET $href @{}).price -eq 125) 'MySQL fallback while Redis offline'
            $body.price=130
            $null=Request PUT $href $seller $body
            Assert ((Request GET $href @{}).price -eq 130) 'Write during Redis outage'
        } finally {
            & wsl.exe -d $Distro -- sudo service redis-server start
            if($LASTEXITCODE -ne 0){throw 'Redis restart failed'}
        }
        Start-Sleep -Seconds 7
        Assert ((Request GET $href @{}).price -eq 130) 'Recovery serves latest price'
        Assert ((Redis @('PING')) -eq 'PONG') 'Redis restarted'
    }
    ExpectStatus 401 PUT $href @{} $body
    ExpectStatus 403 GET '/api/products/admin' $seller
    ExpectStatus 403 GET "/api/products/internal/$productId/inventory-metadata" $seller
    $null=Request PATCH "$href/status" $seller @{status='INACTIVE'}
    ExpectStatus 404 GET $href @{}
    $null=Request PATCH "$href/status" $seller @{status='ACTIVE'}
    Assert ((Request GET $href @{}).status -eq 'ACTIVE') 'Reactivated product'
    Write-Host 'Cache smoke test passed. Checkout/Kafka regressions require separate existing business flow tests.'
} finally {
    if($productId){try{$null=Request DELETE "/api/products/$productId" $seller; Write-Host "Soft-deleted test product $productId"}catch{Write-Warning "Cleanup product $productId failed"}}
    if($categoryId){try{$null=Request DELETE "/api/categories/$categoryId" $admin; Write-Host "Deactivated test category $categoryId"}catch{Write-Warning "Cleanup category $categoryId failed"}}
}
