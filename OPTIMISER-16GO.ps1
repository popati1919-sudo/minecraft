# Appliquer le profil RAM/visibilite Larry SMP sur une installation existante.
param([string]$Root = $PSScriptRoot)
$ErrorActionPreference = 'Stop'
$rootPath = (Resolve-Path -LiteralPath $Root).Path
$processes = @(Get-CimInstance Win32_Process | Where-Object {
    $_.Name -match '^javaw?\.exe$' -and $_.CommandLine -match '(?i)(paper\.jar|velocity\.jar|larpers\.server=)'
})
if ($processes.Count -gt 0) { throw 'Arrete les serveurs Minecraft/Velocity avant de modifier les configurations.' }
$network = (Test-Path (Join-Path $rootPath 'SMP\server.properties')) -and (Test-Path (Join-Path $rootPath 'Lobby\server.properties'))
$servers = @()
if ($network) {
    $servers = @(
        @{ Name='SMP'; Path=(Join-Path $rootPath 'SMP'); Heap=9; View=6; Simulation=4 },
        @{ Name='Lobby'; Path=(Join-Path $rootPath 'Lobby'); Heap=1; View=3; Simulation=2 }
    )
} elseif (Test-Path (Join-Path $rootPath 'server.properties')) {
    $servers = @(@{ Name='Paper'; Path=$rootPath; Heap=10; View=6; Simulation=4 })
} else { throw 'Dossier Larry SMP introuvable.' }
$backup = Join-Path $rootPath ('larry-config-backups\' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
$utf8 = New-Object System.Text.UTF8Encoding($false)
function Write-ConfigFile([string]$Path,[string]$Content) {
    $temp = "$Path.larry-temp"
    [IO.File]::WriteAllText($temp,$Content,$utf8)
    if ([IO.File]::Exists($Path)) { [IO.File]::Replace($temp,$Path,$null) }
    else { [IO.File]::Move($temp,$Path) }
}
foreach ($server in $servers) {
    $properties = Join-Path $server.Path 'server.properties'
    $heap = Join-Path $server.Path 'larry-heap.args'
    if (!(Test-Path -LiteralPath $properties)) { throw "Fichier absent : $properties" }
    if ((Test-Path -LiteralPath $heap) -and ([IO.File]::ReadAllText($heap).Trim() -notmatch '^-Xmx[1-9][0-9]*G$')) {
        throw "Arguments Java personnalises dans $heap : modifier manuellement."
    }
}
foreach ($server in $servers) {
    $properties = Join-Path $server.Path 'server.properties'
    $heap = Join-Path $server.Path 'larry-heap.args'
    $destination = Join-Path $backup $server.Name
    New-Item -ItemType Directory -Path $destination -Force | Out-Null
    Copy-Item -LiteralPath $properties -Destination $destination
    if (Test-Path -LiteralPath $heap) { Copy-Item -LiteralPath $heap -Destination $destination }
    $settings = @{ 'max-players'=$(if ($server.Name -eq 'Lobby') { '500' } else { '100' }); 'view-distance'=[string]$server.View; 'simulation-distance'=[string]$server.Simulation }
    $lines = New-Object 'System.Collections.Generic.List[string]'
    foreach ($line in [IO.File]::ReadAllLines($properties)) {
        if ($line -match '^\s*(max-players|view-distance|simulation-distance)\s*=') { continue }
        $lines.Add($line)
    }
    foreach ($key in @('max-players','view-distance','simulation-distance')) { $lines.Add("$key=$($settings[$key])") }
    Write-ConfigFile $properties (($lines -join "`r`n") + "`r`n")
    if (!(Test-Path -LiteralPath $heap)) { Write-ConfigFile $heap ("-Xmx$($server.Heap)G`r`n") }
    $heapLimit = [IO.File]::ReadAllText($heap).Trim()
    Write-Host "$($server.Name) : $heapLimit, visibilite $($server.View), simulation $($server.Simulation)"
}
Write-Host "Sauvegardes de configuration : $backup"
Write-Host 'Fusionner les reglages Paper de docs/PERFORMANCE-100-JOUEURS.md sans ecraser les secrets Velocity.'
Write-Host 'Le proxy doit conserver sa limite de 1 GiB. Aucun monde, plugin, secret ou compte n a ete modifie.'
