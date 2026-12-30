param([string]$KafkaHome='D:\kafka',[string]$Bootstrap='127.0.0.1:9092')
$ErrorActionPreference='Stop'
$cli=Join-Path $KafkaHome 'bin\windows\kafka-topics.bat'
if (!(Test-Path $cli)) { throw "Kafka CLI missing: $cli" }
$topics=@('lg.orders.v1','lg.payments.v1','lg.inventory.v1','lg.notifications.v1','lg160-producer-test')
foreach($topic in $topics) {
    if($topic -ne 'lg160-producer-test') {
        & $cli --bootstrap-server $Bootstrap --create --if-not-exists --topic $topic --partitions 3 --replication-factor 1
        if($LASTEXITCODE -ne 0){throw "Failed to create $topic"}
    }
    $desc=& $cli --bootstrap-server $Bootstrap --describe --topic $topic
    if($LASTEXITCODE -ne 0){throw "Missing source topic $topic; restore LG-160 first"}
    $desc | Write-Host
    $match=[regex]::Match(($desc -join ' '),'PartitionCount:\s*(\d+)')
    if(!$match.Success){throw "Could not determine partition count for $topic"}
    $n=[int]$match.Groups[1].Value
    if($topic -ne 'lg160-producer-test' -and $n -ne 3){throw "Unexpected partition count: $topic"}
    & $cli --bootstrap-server $Bootstrap --create --if-not-exists --topic "$topic.DLT" --partitions $n --replication-factor 1
    if($LASTEXITCODE -ne 0){throw "Failed to create DLT for $topic"}
    $dlt=& $cli --bootstrap-server $Bootstrap --describe --topic "$topic.DLT"
    if($LASTEXITCODE -ne 0){throw "Failed to describe DLT"}
    $dlt | Write-Host
    $m=[regex]::Match(($dlt -join ' '),'PartitionCount:\s*(\d+)')
    if(!$m.Success -or [int]$m.Groups[1].Value -lt $n){throw "DLT must have at least $n partitions"}
}
Write-Host 'PASS: expected topics and DLTs exist; existing learning topic unchanged.'
