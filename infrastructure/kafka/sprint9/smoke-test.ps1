param([Parameter(Mandatory)][long]$ProductId,[string]$KafkaHome='D:\kafka',[string]$Bootstrap='127.0.0.1:9092')
$ErrorActionPreference='Stop'
$base='http://localhost:8080'
function Assert-True($condition,[string]$message){if(!$condition){throw $message}}
function Get-Token([string]$role,[string]$existing){
    if($existing){return $existing}
    $email=Read-Host "$role disposable account email"
    $pw=Read-Host "$role password" -AsSecureString
    try{
        $plain=[System.Net.NetworkCredential]::new('',$pw).Password
        $r=Invoke-RestMethod "$base/api/users/login" -Method Post -ContentType 'application/json' -Body (@{email=$email;password=$plain}|ConvertTo-Json)
        Assert-True ($null -ne $r.accessToken) 'Login did not return token'
        return $r.accessToken
    }finally{Remove-Variable plain -ErrorAction SilentlyContinue}
}
function Wait-Order([string]$number,[string]$status){
    for($i=0;$i -lt 30;$i++){
        $o=Invoke-RestMethod "$base/api/orders/$number" -Headers $customer
        if($o.status -eq $status){return $o}
        Start-Sleep 1
    }
    throw "Order $number did not reach $status"
}
function Read-Topic([string]$topic) {
    $ErrorActionPreference = "Continue"
    $PSNativeCommandUseErrorActionPreference = $false

    $cli = Join-Path $KafkaHome 'bin\windows\kafka-console-consumer.bat'

    $lines = & $cli `
        --bootstrap-server $Bootstrap `
        --topic $topic `
        --from-beginning `
        --timeout-ms 7000 2>$null

    foreach ($line in $lines) {
        try {
            $line | ConvertFrom-Json -ErrorAction Stop
        }
        catch {}
    }
}
foreach($port in 8080..8086){
    $h=Invoke-RestMethod "http://localhost:$port/actuator/health"
    Assert-True ($h.status -eq 'UP') "Service on $port not UP"
}
foreach($svc in 'ORDER-SERVICE','INVENTORY-SERVICE','PAYMENT-SERVICE','API-GATEWAY','USER-SERVICE','PRODUCT-SERVICE','CART-SERVICE'){
    $app=Invoke-RestMethod "http://localhost:8761/eureka/apps/$svc" -Headers @{Accept='application/json'}
    Assert-True (@($app.application.instance|Where-Object status -eq 'UP').Count -ge 1) "$svc missing from Eureka"
}
foreach($svc in 'order-service','inventory-service','payment-service'){
    $config=Invoke-RestMethod "http://localhost:8888/$svc/default"
    Assert-True (@($config.propertySources|Where-Object name -like "*$svc.properties").Count -ge 1) "$svc central config missing"
}
$customer=@{Authorization="Bearer $(Get-Token CUSTOMER $env:S9_CUSTOMER_TOKEN)"}
$seller=@{Authorization="Bearer $(Get-Token SELLER $env:S9_SELLER_TOKEN)"}
$me=Invoke-RestMethod "$base/api/users/me" -Headers $customer
Assert-True ($me.role -eq 'CUSTOMER') 'Use CUSTOMER account'
$cart=Invoke-RestMethod "$base/api/cart" -Headers $customer
Assert-True ($cart.totalQuantity -eq 0) 'Disposable customer cart must be empty; no records changed.'
$before=Invoke-RestMethod "$base/api/inventory/$ProductId" -Headers $seller
Assert-True ($before.availableQuantity -ge 1) 'Use a stocked test product owned by seller.'
$ch=$customer.Clone();$ch['Idempotency-Key']=[guid]::NewGuid().ToString()
$null=Invoke-RestMethod "$base/api/cart/items" -Method Post -Headers $ch -ContentType 'application/json' -Body (@{productId=$ProductId;quantity=1}|ConvertTo-Json)
$cart=Invoke-RestMethod "$base/api/cart" -Headers $customer
$checkout=@{expectedCartVersion=$cart.cartVersion;expectedTotalAmount=$cart.totalAmount;currency=$cart.currency;shippingAddress=@{recipientName='Test Customer';phoneNumber='9999999999';addressLine1='Test Address';city='Test City';state='Test State';postalCode='123456';country='India'}}|ConvertTo-Json -Depth 5
$ch['Idempotency-Key']=[guid]::NewGuid().ToString()
Write-Host "Checkout idempotency key: $($ch['Idempotency-Key'])"
$r=Invoke-RestMethod "$base/api/orders/checkout" -Method Post -Headers $ch -ContentType 'application/json' -Body $checkout
$number=$r.orderNumber
Assert-True (![string]::IsNullOrWhiteSpace($number)) 'Missing order number; inspect order history before retrying.'
Write-Host "Order: $number"
$null=Wait-Order $number 'PENDING_PAYMENT'
$replay=Invoke-RestMethod "$base/api/orders/checkout" -Method Post -Headers $ch -ContentType 'application/json' -Body $checkout
Assert-True ($replay.orderNumber -eq $number) 'Checkout replay created different order'
$reserved=Invoke-RestMethod "$base/api/inventory/$ProductId" -Headers $seller
Assert-True ($reserved.totalQuantity -eq $before.totalQuantity -and $reserved.reservedQuantity -eq ($before.reservedQuantity+1)) 'Reservation invariant failed'
$null=Invoke-RestMethod "$base/api/orders/$number/cancel" -Method Post -Headers $customer
$null=Wait-Order $number 'CANCELLED'
$after=Invoke-RestMethod "$base/api/inventory/$ProductId" -Headers $seller
Assert-True ($after.totalQuantity -eq $before.totalQuantity -and $after.reservedQuantity -eq $before.reservedQuantity -and $after.availableQuantity -eq $before.availableQuantity) 'Cancellation did not restore stock'
$hist=Invoke-RestMethod "$base/api/orders/$number/history" -Headers $customer
Assert-True (@($hist|Where-Object newStatus -eq 'CANCELLED').Count -ge 1) 'Cancellation history missing'
Start-Sleep 8
$orders=@(Read-Topic 'lg.orders.v1'|Where-Object correlationId -eq $number)
$created=@($orders|Where-Object eventType -eq 'OrderCreated')
Assert-True ($created.Count -ge 1 -and @($created.eventId|Sort-Object -Unique).Count -eq 1) 'Missing or multiple logical OrderCreated events'
Assert-True (@($orders|Where-Object eventType -eq 'OrderCancelled').Count -ge 1) 'Missing OrderCancelled event'
$inventory=@(Read-Topic 'lg.inventory.v1'|Where-Object correlationId -eq $number)
Assert-True (@($inventory|Where-Object {$_.data.movementType -eq 'STOCK_RESERVED'}).Count -ge 1) 'Missing stock reservation event'
Assert-True (@($inventory|Where-Object {$_.data.movementType -eq 'RESERVATION_RELEASED'}).Count -ge 1) 'Missing stock release event'
$notifications=@(Read-Topic 'lg.notifications.v1'|Where-Object correlationId -eq $number)
Assert-True (@($notifications|Where-Object {$_.data.sourceEventType -eq 'OrderCreated'}).Count -ge 1) 'Missing order notification'
$groups=Join-Path $KafkaHome 'bin\windows\kafka-consumer-groups.bat'
foreach($group in 'lg-order-payment-audit-v1','lg-order-inventory-audit-v1','lg-notification-router-v1','lg-notification-delivery-v1','lg161-learning-v1'){
    & $groups --bootstrap-server $Bootstrap --describe --group $group
    if($LASTEXITCODE -ne 0){throw "Group check failed: $group"}
}
Write-Host "PASS: live checkout, replay, cancellation, stock invariants, order/inventory events, notification routing and consumer group inspection. Order=$number"
Write-Host 'Still required: DB delivery receipt, learning/DLT, restart, isolated tests and payment fixture checks (see guide).'
