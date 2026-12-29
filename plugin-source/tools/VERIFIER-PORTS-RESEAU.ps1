$ErrorActionPreference = 'Stop'
$checks = @(
    @{ Protocol='TCP'; Port=25568; Name='BedrockProxy local' },
    @{ Protocol='TCP'; Port=25565; Name='Velocity Java public' },
    @{ Protocol='TCP'; Port=25566; Name='Lobby backend local' },
    @{ Protocol='TCP'; Port=25567; Name='SMP backend local' },
    @{ Protocol='TCP'; Port=19132; Name='Bedrock TCP' },
    @{ Protocol='UDP'; Port=19132; Name='Bedrock UDP' },
    @{ Protocol='TCP'; Port=19133; Name='Education TCP' },
    @{ Protocol='UDP'; Port=19133; Name='Education UDP' }
)
$busy = @()
foreach ($check in $checks) {
    if ($check.Protocol -eq 'TCP') {
        $owners = @(Get-NetTCPConnection -State Listen -LocalPort $check.Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    } else {
        $owners = @(Get-NetUDPEndpoint -LocalPort $check.Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    }
    foreach ($owner in $owners) {
        $process = Get-CimInstance Win32_Process -Filter "ProcessId = $owner" -ErrorAction SilentlyContinue
        $busy += [pscustomobject]@{
            Protocol = $check.Protocol
            Port = $check.Port
            Service = $check.Name
            PID = $owner
            CommandLine = if ($process) { $process.CommandLine } else { '' }
        }
    }
}
if ($busy.Count -gt 0) {
    Write-Host 'DEMARRAGE ANNULE : un port requis est deja utilise.' -ForegroundColor Red
    $busy | Format-Table Protocol,Port,Service,PID,CommandLine -Wrap
    Write-Host 'Arrete proprement l instance correspondante depuis sa console avant de relancer.'
    exit 1
}
Write-Host 'Ports libres : TCP 25565, 25566, 25567, 25568, 19132, 19133 et UDP 19132, 19133.'
Write-Host 'Les ports 25566 et 25567 doivent rester locaux; ne les redirige jamais sur le routeur.'
exit 0