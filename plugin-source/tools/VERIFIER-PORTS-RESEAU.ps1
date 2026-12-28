$ErrorActionPreference = 'Stop'
$checks = @(
    @{ Protocol='TCP'; Port=25565 },
    @{ Protocol='TCP'; Port=19132 },
    @{ Protocol='UDP'; Port=19132 }
)
$busy = @()
foreach ($check in $checks) {
    if ($check.Protocol -eq 'TCP') {
        $owners = @(Get-NetTCPConnection -State Listen -LocalPort $check.Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    } else {
        $owners = @(Get-NetUDPEndpoint -LocalPort $check.Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    }
    foreach ($owner in $owners) {
        $p = Get-CimInstance Win32_Process -Filter "ProcessId = $owner" -ErrorAction SilentlyContinue
        $busy += [pscustomobject]@{ Protocol=$check.Protocol; Port=$check.Port; PID=$owner; CommandLine=$(if($p){$p.CommandLine}else{''}) }
    }
}
if ($busy.Count -gt 0) {
    Write-Host 'DEMARRAGE ANNULE : un port public est deja utilise.' -ForegroundColor Red
    $busy | Format-Table Protocol,Port,PID,CommandLine -Wrap
    Write-Host 'Un seul Velocity principal doit ecouter sur 25565 et un seul Geyser sur 19132.'
    Write-Host 'Arrete proprement l ancienne instance depuis sa console avant de relancer.'
    exit 1
}
Write-Host 'Ports TCP 25565, TCP 19132 et UDP 19132 disponibles.'
exit 0
