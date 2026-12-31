# Run in PowerShell 7. Results are measured, never assumed.
param(
    [Parameter(Mandatory)][long]$ProductId,
    [ValidateSet('Disabled','Cold','Warm','AfterInvalidation','AfterExpiration')][string]$Mode = 'Warm',
    [ValidateRange(1,10000)][int]$Count = 100,
    [ValidateRange(0,100)][int]$Warmup = 10,
    [string]$Base = 'http://localhost:8082'
)
$ErrorActionPreference = 'Stop'
$url = "$Base/api/products/$ProductId"
function Get-MetricSnapshot {
    $raw = (Invoke-WebRequest "$Base/actuator/prometheus" -TimeoutSec 10).Content
    $lines = $raw -split '\r?\n'
    function Sum-Metric([string]$name, [string]$filter = '') {
        $sum = 0.0; $found = $false
        foreach ($line in $lines) {
            if ($line -match "^$([regex]::Escape($name))(\{[^}]*\})?\s+([-+0-9.eE]+)(\s|$)") {
                $labels = $Matches[1]; $value = $Matches[2]
                if (!$filter -or $labels -match $filter) {
                    $sum += [double]::Parse($value,[Globalization.CultureInfo]::InvariantCulture); $found = $true
                }
            }
        }
        if ($found) { return $sum }
        return $null
    }
    $details = 'cache="details"'
    @{
        Hit = Sum-Metric 'product_cache_requests_total' '^(?=.*cache="details")(?=.*result="hit")'
        Miss = Sum-Metric 'product_cache_requests_total' '^(?=.*cache="details")(?=.*result="miss")'
        Bypass = Sum-Metric 'product_cache_requests_total' '^(?=.*cache="details")(?=.*result="bypass")'
        Fallback = Sum-Metric 'product_cache_requests_total' '^(?=.*cache="details")(?=.*result="fallback")'
        Loads = Sum-Metric 'product_cache_db_loads_total' $details
        Revision = Sum-Metric 'product_cache_revision_reads_total'
        Hibernate = Sum-Metric 'product_cache_hibernate_statements'
    }
}
# For cold/after-invalidation/after-expiration, warm up server using the explicit DB path
# so the cache itself is not populated before measurement.
if ($Warmup -gt 0) {
    foreach ($i in 1..$Warmup) {
        if ($Mode -in @('Cold','AfterInvalidation','AfterExpiration')) {
            $null = Invoke-RestMethod $url -Headers @{'Cache-Control'='no-cache'} -TimeoutSec 10
        } else { $null = Invoke-RestMethod $url -TimeoutSec 10 }
    }
}
$before = Get-MetricSnapshot
$times = [Collections.Generic.List[double]]::new()
$fail = 0
$all = [Diagnostics.Stopwatch]::StartNew()
foreach ($i in 1..$Count) {
    $watch = [Diagnostics.Stopwatch]::StartNew()
    try { $null = Invoke-RestMethod $url -TimeoutSec 10; $times.Add($watch.Elapsed.TotalMilliseconds) }
    catch { $fail++; Write-Warning "Request ${i} failed: $($_.Exception.Message)" }
}
$all.Stop()
$after = Get-MetricSnapshot
function Delta($name) {
    if ($null -eq $after[$name]) { return $null }
    if ($null -eq $before[$name]) { return $after[$name] }
    $after[$name] - $before[$name]
}
$sorted = @($times | Sort-Object)
function Percentile([double]$p) {
    if ($sorted.Count -eq 0) { return $null }
    [math]::Round($sorted[[math]::Max(0,[math]::Ceiling($p*$sorted.Count)-1)],2)
}
$hits = Delta Hit; $misses = Delta Miss
$median = if ($sorted.Count -gt 0) {
    if ($sorted.Count % 2) { [math]::Round($sorted[[int][math]::Floor($sorted.Count/2)],2) }
    else { [math]::Round(($sorted[$sorted.Count/2-1]+$sorted[$sorted.Count/2])/2,2) }
}
[PSCustomObject]@{
    Mode=$Mode; Requested=$Count; Success=$times.Count; Failed=$fail
    FirstMs=if($times.Count){[math]::Round($times[0],2)}
    AverageMs=if($times.Count){[math]::Round(($times|Measure-Object -Average).Average,2)}
    MedianMs=$median; P95Ms=Percentile 0.95
    P99Ms=if($times.Count -ge 100){Percentile 0.99}
    SuccessPerSecond=[math]::Round($times.Count/[math]::Max(0.001,$all.Elapsed.TotalSeconds),2)
    CacheHits=$hits; CacheMisses=$misses; Bypass=Delta Bypass; Fallback=Delta Fallback
    CatalogLoadCalls=Delta Loads; RevisionSqlReads=Delta Revision; HibernatePreparedStatements=Delta Hibernate
    HitRatio=if(($hits+$misses) -gt 0){[math]::Round($hits/($hits+$misses),4)}
}
