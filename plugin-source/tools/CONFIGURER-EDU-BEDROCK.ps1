param([string]$Reseau = $PSScriptRoot)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath $Reseau).Path

function Get-PortOwners([int]$Port, [string]$Protocol) {
    if ($Protocol -eq 'TCP') {
        return @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    }
    return @(Get-NetUDPEndpoint -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
}
foreach ($entry in @(@{Port=25565;Protocol='TCP'}, @{Port=19132;Protocol='UDP'}, @{Port=19132;Protocol='TCP'})) {
    $owners = @(Get-PortOwners $entry.Port $entry.Protocol)
    if ($owners.Count -gt 0) {
        $details = foreach ($owner in $owners) {
            $p = Get-CimInstance Win32_Process -Filter "ProcessId = $owner" -ErrorAction SilentlyContinue
            if ($p) { "PID $owner : $($p.Name) $($p.CommandLine)" } else { "PID $owner" }
        }
        throw "Port $($entry.Port)/$($entry.Protocol) deja utilise. Arrete proprement l'instance precedente avant de configurer le reseau. $($details -join '; ')"
    }
}
$proxyPlugins = Join-Path $root 'Velocity/plugins'
if (!(Test-Path -LiteralPath $proxyPlugins -PathType Container)) { throw "Dossier absent : $proxyPlugins. Lance Velocity principal une fois, puis arrete-le." }

$geyserCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | Where-Object { $_.FullName -match '(?i)(geyser|edugeyser)' } | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body.TrimStart([char]0xFEFF), '(?m)^bedrock\s*:')) { $geyserCandidates += [pscustomobject]@{ Path=$_.FullName; Body=$body } }
}
if ($geyserCandidates.Count -ne 1) { throw "Configuration Geyser absente ou ambigue dans Velocity/plugins : $($geyserCandidates.Count) candidat(s)." }
$geyserPath = $geyserCandidates[0].Path
$geyserBody = $geyserCandidates[0].Body
# Retire un eventuel BOM et lit le port dans la section YAML bedrock,
# sans supposer que les commentaires/lignes vides sont absents.
$geyserBody = $geyserBody.TrimStart([char]0xFEFF)
$newline = if ($geyserBody.Contains("`r`n")) { "`r`n" } else { "`n" }
$geyserLines = [regex]::Split($geyserBody, "`r`n|`n|`r")
$bedrockIndexes = @()
for ($i=0; $i -lt $geyserLines.Length; $i++) {
    if ($geyserLines[$i] -match '^bedrock[ \t]*:[ \t]*(?:#.*)?$') { $bedrockIndexes += $i }
}
if ($bedrockIndexes.Count -ne 1) { throw "Section bedrock absente ou ambigue dans la configuration Geyser." }
$sectionStart = $bedrockIndexes[0] + 1
$sectionEnd = $geyserLines.Length
for ($i=$sectionStart; $i -lt $geyserLines.Length; $i++) {
    if ($geyserLines[$i] -match '^[^ \t#][^:]*:[ \t]*(?:#.*)?$') { $sectionEnd = $i; break }
}
$bedrockIndent = [regex]::Match($geyserLines[$bedrockIndexes[0]], '^[ \t]*').Value.Length
$portIndexes = @()
for ($i=$sectionStart; $i -lt $sectionEnd; $i++) {
    if ($geyserLines[$i] -match '^([ \t]+)port[ \t]*:[ \t]*[^\r\n]*
$authRegex = '(?m)^([ \t]*auth-type[ \t]*:[ \t]*)[^\r\n]*'
if ([regex]::Matches($nextGeyser, $authRegex).Count -ne 1) { throw 'auth-type absent ou ambigu dans la configuration Geyser.' }
$nextGeyser = [regex]::Replace($nextGeyser, $authRegex, '$1' + 'floodgate', 1)

$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body, '(?m)^send-floodgate-data\s*:')) { $floodCandidates += [pscustomobject]@{ Path=$_.FullName; Body=$body } }
}
if ($floodCandidates.Count -ne 1) { throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) candidat(s)." }
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) { throw 'send-floodgate-data absent ou ambigu.' }
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1' + 'true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) { throw "Cle Floodgate absente ou ambigue dans Velocity/plugins : $($keyCandidates.Count) fichier(s)." }
$keyPath = $keyCandidates[0].FullName
$targets = @()
foreach ($server in @('Lobby','SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (!(Test-Path -LiteralPath $folder -PathType Container)) { throw "Backend absent : $folder" }
    $targets += [pscustomobject]@{ Server=$server; Path=(Join-Path $folder 'floodgate/key.pem') }
}
$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')
$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic([string]$Path,[string]$Body) {
    $tmp = $Path + '.larry-new'
    try { [IO.File]::WriteAllText($tmp,$Body,$utf8); Move-Item -LiteralPath $tmp -Destination $Path -Force }
    finally { if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force } }
}
try {
    Write-Atomic $geyserPath $nextGeyser
    Write-Atomic $floodPath $nextFlood
    $hash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path)) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $hash) { throw "Cle non conforme : $($target.Server)" }
    }
} catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}
Write-Host 'EduGeyser et EduFloodgate configures sur le proxy Velocity principal.'
Write-Host 'Un seul proxy doit ecouter sur UDP 19132. Le proxy secondaire Bedrock-Velocity ne fait pas partie du reseau.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity. Teste les connexions Bedrock et Education.'
) {
        $indent = [regex]::Match($geyserLines[$i], '^[ \t]*').Value.Length
        if ($indent -gt $bedrockIndent) { $portIndexes += $i }
    }
}
if ($portIndexes.Count -gt 1) { throw "Plusieurs clés bedrock.port détectées; aucune modification appliquée." }
if ($portIndexes.Count -eq 1) {
    $portLine = $geyserLines[$portIndexes[0]]
    $portIndent = [regex]::Match($portLine, '^([ \t]+port[ \t]*:[ \t]*)').Groups[1].Value
    $geyserLines[$portIndexes[0]] = $portIndent + '19132'
} else {
    $insertAt = $bedrockIndexes[0] + 1
    $linesList = [System.Collections.Generic.List[string]]::new()
    foreach ($line in $geyserLines) { $linesList.Add($line) }
    $linesList.Insert($insertAt, (' ' * ($bedrockIndent + 2) + 'port: 19132'))
    $geyserLines = $linesList.ToArray()
}
$nextGeyser = [string]::Join($newline, $geyserLines)
$authRegex = '(?m)^([ \t]*auth-type[ \t]*:[ \t]*)[^\r\n]*'
if ([regex]::Matches($nextGeyser, $authRegex).Count -ne 1) { throw 'auth-type absent ou ambigu dans la configuration Geyser.' }
$nextGeyser = [regex]::Replace($nextGeyser, $authRegex, '$1' + 'floodgate', 1)

$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body, '(?m)^send-floodgate-data\s*:')) { $floodCandidates += [pscustomobject]@{ Path=$_.FullName; Body=$body } }
}
if ($floodCandidates.Count -ne 1) { throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) candidat(s)." }
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) { throw 'send-floodgate-data absent ou ambigu.' }
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1' + 'true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) { throw "Cle Floodgate absente ou ambigue dans Velocity/plugins : $($keyCandidates.Count) fichier(s)." }
$keyPath = $keyCandidates[0].FullName
$targets = @()
foreach ($server in @('Lobby','SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (!(Test-Path -LiteralPath $folder -PathType Container)) { throw "Backend absent : $folder" }
    $targets += [pscustomobject]@{ Server=$server; Path=(Join-Path $folder 'floodgate/key.pem') }
}
$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')
$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic([string]$Path,[string]$Body) {
    $tmp = $Path + '.larry-new'
    try { [IO.File]::WriteAllText($tmp,$Body,$utf8); Move-Item -LiteralPath $tmp -Destination $Path -Force }
    finally { if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force } }
}
try {
    Write-Atomic $geyserPath $nextGeyser
    Write-Atomic $floodPath $nextFlood
    $hash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path)) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $hash) { throw "Cle non conforme : $($target.Server)" }
    }
} catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}
Write-Host 'EduGeyser et EduFloodgate configures sur le proxy Velocity principal.'
Write-Host 'Un seul proxy doit ecouter sur UDP 19132. Le proxy secondaire Bedrock-Velocity ne fait pas partie du reseau.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity. Teste les connexions Bedrock et Education.'
