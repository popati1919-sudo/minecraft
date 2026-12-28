param([string]$Reseau = $PSScriptRoot)
$ErrorActionPreference = 'Stop'

$root = (Resolve-Path -LiteralPath $Reseau).Path

function Get-PortOwners([int]$Port, [string]$Protocol) {
    if ($Protocol -eq 'TCP') {
        return @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
    }
    return @(Get-NetUDPEndpoint -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
}

foreach ($entry in @(
    @{ Port = 25565; Protocol = 'TCP' },
    @{ Port = 19132; Protocol = 'UDP' },
    @{ Port = 19132; Protocol = 'TCP' }
)) {
    $owners = @(Get-PortOwners -Port $entry.Port -Protocol $entry.Protocol)
    if ($owners.Count -gt 0) {
        $details = foreach ($owner in $owners) {
            $process = Get-CimInstance Win32_Process -Filter "ProcessId = $owner" -ErrorAction SilentlyContinue
            if ($process) { "PID $owner : $($process.Name) $($process.CommandLine)" } else { "PID $owner" }
        }
        throw "Port $($entry.Port)/$($entry.Protocol) deja utilise. Arrete proprement l'instance precedente avant de configurer le reseau. $($details -join '; ')"
    }
}

$proxyPlugins = Join-Path $root 'Velocity/plugins'
if (-not (Test-Path -LiteralPath $proxyPlugins -PathType Container)) {
    throw "Dossier absent : $proxyPlugins. Lance Velocity principal une fois, puis arrete-le."
}

# Trouve exactement la configuration Geyser qui contient une section bedrock.
$geyserCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    $cleanBody = $body.TrimStart([char]0xFEFF)
    if ([regex]::IsMatch($cleanBody, '(?m)^bedrock[ \t]*:')) {
        $geyserCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $cleanBody }
    }
}
if ($geyserCandidates.Count -ne 1) {
    throw "Configuration Geyser absente ou ambigue dans Velocity/plugins : $($geyserCandidates.Count) candidat(s)."
}

$geyserPath = $geyserCandidates[0].Path
$geyserBody = $geyserCandidates[0].Body
$newline = if ($geyserBody.Contains("`r`n")) { "`r`n" } else { "`n" }
$geyserLines = [regex]::Split($geyserBody, "`r`n|`n|`r")

$bedrockIndexes = @()
for ($i = 0; $i -lt $geyserLines.Length; $i++) {
    if ($geyserLines[$i] -match '^bedrock[ \t]*:[ \t]*(?:#.*)?$') {
        $bedrockIndexes += $i
    }
}
if ($bedrockIndexes.Count -ne 1) {
    throw 'Section bedrock absente ou ambigue dans la configuration Geyser.'
}

$bedrockIndex = $bedrockIndexes[0]
$bedrockIndent = [regex]::Match($geyserLines[$bedrockIndex], '^[ \t]*').Value.Length
$sectionStart = $bedrockIndex + 1
$sectionEnd = $geyserLines.Length
for ($i = $sectionStart; $i -lt $geyserLines.Length; $i++) {
    if ($geyserLines[$i] -match '^[^ \t#][^:]*:[ \t]*(?:#.*)?$') {
        $sectionEnd = $i
        break
    }
}

$portIndexes = @()
$expectedChildIndent = $bedrockIndent + 2
for ($i = $sectionStart; $i -lt $sectionEnd; $i++) {
    if ($geyserLines[$i] -match '^([ \t]+)port[ \t]*:[ \t]*[^\r\n]*$') {
        $indent = [regex]::Match($geyserLines[$i], '^[ \t]*').Value.Length
        # Seules les cles port directement sous bedrock sont concernees.
        # Les cles port des sous-sections YAML sont ignorees.
        if ($indent -eq $expectedChildIndent) { $portIndexes += $i }
    }
}
if ($portIndexes.Count -gt 0) {
    # Normalise le premier port et supprime les doublons directs eventuels.
    $firstPort = $portIndexes[0]
    $prefix = [regex]::Match($geyserLines[$firstPort], '^([ \t]+port[ \t]*:[ \t]*)').Groups[1].Value
    $geyserLines[$firstPort] = $prefix + '19132'
    if ($portIndexes.Count -gt 1) {
        $lineList = [System.Collections.Generic.List[string]]::new()
        foreach ($line in $geyserLines) { $lineList.Add($line) }
        $removeIndexes = @($portIndexes | Select-Object -Skip 1 | Sort-Object -Descending)
        foreach ($removeIndex in $removeIndexes) {
            $lineList.RemoveAt([int]$removeIndex)
        }
        $geyserLines = $lineList.ToArray()
    }
} else {
    $updatedLines = [System.Collections.Generic.List[string]]::new()
    foreach ($line in $geyserLines) { $updatedLines.Add($line) }
    $updatedLines.Insert($sectionStart, (' ' * $expectedChildIndent + 'port: 19132'))
    $geyserLines = $updatedLines.ToArray()
}

$nextGeyser = [string]::Join($newline, $geyserLines)

# auth-type appartient a la section remote de Geyser, pas a une recherche globale.
# Certains fichiers generes contiennent zero ou plusieurs occurrences (dont des
# sections imbriquees); on normalise uniquement les cles directement sous remote.
$nextLines = [System.Collections.Generic.List[string]]::new()
foreach ($line in $geyserLines) { $nextLines.Add($line) }

$remoteIndexes = @()
for ($i = 0; $i -lt $nextLines.Count; $i++) {
    if ($nextLines[$i] -match '^remote[ \t]*:[ \t]*(?:#.*)?

# Active l'envoi des donnees Floodgate sur la configuration Floodgate du proxy.
$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body, '(?m)^send-floodgate-data[ \t]*:')) {
        $floodCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $body.TrimStart([char]0xFEFF) }
    }
}
if ($floodCandidates.Count -ne 1) {
    throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) candidat(s)."
}
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*$'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) {
    throw 'send-floodgate-data absent ou ambigu.'
}
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) {
    throw "Cle Floodgate absente ou ambigue dans Velocity/plugins : $($keyCandidates.Count) fichier(s)."
}
$keyPath = $keyCandidates[0].FullName

$targets = @()
foreach ($server in @('Lobby', 'SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (-not (Test-Path -LiteralPath $folder -PathType Container)) {
        throw "Backend absent : $folder"
    }
    $targets += [pscustomobject]@{
        Server = $server
        Path = Join-Path $folder 'floodgate/key.pem'
    }
}

$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')

$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic([string]$Path, [string]$Body) {
    $temporaryPath = $Path + '.larry-new'
    try {
        [IO.File]::WriteAllText($temporaryPath, $Body, $utf8)
        Move-Item -LiteralPath $temporaryPath -Destination $Path -Force
    }
    finally {
        if (Test-Path -LiteralPath $temporaryPath) {
            Remove-Item -LiteralPath $temporaryPath -Force
        }
    }
}

try {
    Write-Atomic -Path $geyserPath -Body $nextGeyser
    Write-Atomic -Path $floodPath -Body $nextFlood

    $keyHash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path)) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $keyHash) {
            throw "Cle Floodgate copiee incorrectement vers $($target.Server)."
        }
    }
}
catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}

Write-Host 'EduGeyser et EduFloodgate configures sur le proxy Velocity principal.'
Write-Host 'Un seul proxy doit ecouter sur UDP 19132.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity. Teste les connexions Bedrock et Education.'
) {
        $remoteIndexes += $i
    }
}
if ($remoteIndexes.Count -eq 0) {
    # Le bloc remote n'existe pas: l'ajouter avec les valeurs par defaut du proxy.
    if ($nextLines.Count -gt 0 -and $nextLines[$nextLines.Count - 1] -ne '') {
        $nextLines.Add('')
    }
    $nextLines.Add('remote:')
    $nextLines.Add('  address: auto')
    $nextLines.Add('  port: 25565')
    $nextLines.Add('  auth-type: floodgate')
} elseif ($remoteIndexes.Count -gt 1) {
    throw "Plusieurs sections remote detectees dans la configuration Geyser ($($remoteIndexes.Count))."
} else {
    $remoteIndex = $remoteIndexes[0]
    $remoteIndent = [regex]::Match($nextLines[$remoteIndex], '^[ \t]*').Value.Length
    $remoteEnd = $nextLines.Count
    for ($i = $remoteIndex + 1; $i -lt $nextLines.Count; $i++) {
        if ($nextLines[$i] -match '^([ \t]*)[^ \t#][^:]*:[ \t]*(?:#.*)?

# Active l'envoi des donnees Floodgate sur la configuration Floodgate du proxy.
$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body, '(?m)^send-floodgate-data[ \t]*:')) {
        $floodCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $body.TrimStart([char]0xFEFF) }
    }
}
if ($floodCandidates.Count -ne 1) {
    throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) candidat(s)."
}
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*$'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) {
    throw 'send-floodgate-data absent ou ambigu.'
}
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) {
    throw "Cle Floodgate absente ou ambigue dans Velocity/plugins : $($keyCandidates.Count) fichier(s)."
}
$keyPath = $keyCandidates[0].FullName

$targets = @()
foreach ($server in @('Lobby', 'SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (-not (Test-Path -LiteralPath $folder -PathType Container)) {
        throw "Backend absent : $folder"
    }
    $targets += [pscustomobject]@{
        Server = $server
        Path = Join-Path $folder 'floodgate/key.pem'
    }
}

$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')

$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic([string]$Path, [string]$Body) {
    $temporaryPath = $Path + '.larry-new'
    try {
        [IO.File]::WriteAllText($temporaryPath, $Body, $utf8)
        Move-Item -LiteralPath $temporaryPath -Destination $Path -Force
    }
    finally {
        if (Test-Path -LiteralPath $temporaryPath) {
            Remove-Item -LiteralPath $temporaryPath -Force
        }
    }
}

try {
    Write-Atomic -Path $geyserPath -Body $nextGeyser
    Write-Atomic -Path $floodPath -Body $nextFlood

    $keyHash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path)) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $keyHash) {
            throw "Cle Floodgate copiee incorrectement vers $($target.Server)."
        }
    }
}
catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}

Write-Host 'EduGeyser et EduFloodgate configures sur le proxy Velocity principal.'
Write-Host 'Un seul proxy doit ecouter sur UDP 19132.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity. Teste les connexions Bedrock et Education.'
) {
            $indent = [regex]::Match($nextLines[$i], '^[ \t]*').Value.Length
            if ($indent -le $remoteIndent) {
                $remoteEnd = $i
                break
            }
        }
    }

    $authIndexes = @()
    $remoteChildIndent = $remoteIndent + 2
    for ($i = $remoteIndex + 1; $i -lt $remoteEnd; $i++) {
        if ($nextLines[$i] -match '^([ \t]+)auth-type[ \t]*:[ \t]*[^\r\n]*

# Active l'envoi des donnees Floodgate sur la configuration Floodgate du proxy.
$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body, '(?m)^send-floodgate-data[ \t]*:')) {
        $floodCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $body.TrimStart([char]0xFEFF) }
    }
}
if ($floodCandidates.Count -ne 1) {
    throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) candidat(s)."
}
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*$'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) {
    throw 'send-floodgate-data absent ou ambigu.'
}
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) {
    throw "Cle Floodgate absente ou ambigue dans Velocity/plugins : $($keyCandidates.Count) fichier(s)."
}
$keyPath = $keyCandidates[0].FullName

$targets = @()
foreach ($server in @('Lobby', 'SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (-not (Test-Path -LiteralPath $folder -PathType Container)) {
        throw "Backend absent : $folder"
    }
    $targets += [pscustomobject]@{
        Server = $server
        Path = Join-Path $folder 'floodgate/key.pem'
    }
}

$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')

$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic([string]$Path, [string]$Body) {
    $temporaryPath = $Path + '.larry-new'
    try {
        [IO.File]::WriteAllText($temporaryPath, $Body, $utf8)
        Move-Item -LiteralPath $temporaryPath -Destination $Path -Force
    }
    finally {
        if (Test-Path -LiteralPath $temporaryPath) {
            Remove-Item -LiteralPath $temporaryPath -Force
        }
    }
}

try {
    Write-Atomic -Path $geyserPath -Body $nextGeyser
    Write-Atomic -Path $floodPath -Body $nextFlood

    $keyHash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path)) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $keyHash) {
            throw "Cle Floodgate copiee incorrectement vers $($target.Server)."
        }
    }
}
catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}

Write-Host 'EduGeyser et EduFloodgate configures sur le proxy Velocity principal.'
Write-Host 'Un seul proxy doit ecouter sur UDP 19132.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity. Teste les connexions Bedrock et Education.'
) {
            $indent = [regex]::Match($nextLines[$i], '^[ \t]*').Value.Length
            if ($indent -eq $remoteChildIndent) { $authIndexes += $i }
        }
    }

    if ($authIndexes.Count -gt 0) {
        $firstAuth = $authIndexes[0]
        $prefix = [regex]::Match($nextLines[$firstAuth], '^([ \t]+auth-type[ \t]*:[ \t]*)').Groups[1].Value
        $nextLines[$firstAuth] = $prefix + 'floodgate'
        if ($authIndexes.Count -gt 1) {
            $removeAuth = @($authIndexes | Select-Object -Skip 1 | Sort-Object -Descending)
            foreach ($removeIndex in $removeAuth) { $nextLines.RemoveAt([int]$removeIndex) }
        }
    } else {
        $nextLines.Insert($remoteEnd, (' ' * $remoteChildIndent + 'auth-type: floodgate'))
    }
}

$nextGeyser = [string]::Join($newline, $nextLines.ToArray())

# Active l'envoi des donnees Floodgate sur la configuration Floodgate du proxy.
$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $body = [IO.File]::ReadAllText($_.FullName)
    if ([regex]::IsMatch($body, '(?m)^send-floodgate-data[ \t]*:')) {
        $floodCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $body.TrimStart([char]0xFEFF) }
    }
}
if ($floodCandidates.Count -ne 1) {
    throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) candidat(s)."
}
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*$'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) {
    throw 'send-floodgate-data absent ou ambigu.'
}
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) {
    throw "Cle Floodgate absente ou ambigue dans Velocity/plugins : $($keyCandidates.Count) fichier(s)."
}
$keyPath = $keyCandidates[0].FullName

$targets = @()
foreach ($server in @('Lobby', 'SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (-not (Test-Path -LiteralPath $folder -PathType Container)) {
        throw "Backend absent : $folder"
    }
    $targets += [pscustomobject]@{
        Server = $server
        Path = Join-Path $folder 'floodgate/key.pem'
    }
}

$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')

$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic([string]$Path, [string]$Body) {
    $temporaryPath = $Path + '.larry-new'
    try {
        [IO.File]::WriteAllText($temporaryPath, $Body, $utf8)
        Move-Item -LiteralPath $temporaryPath -Destination $Path -Force
    }
    finally {
        if (Test-Path -LiteralPath $temporaryPath) {
            Remove-Item -LiteralPath $temporaryPath -Force
        }
    }
}

try {
    Write-Atomic -Path $geyserPath -Body $nextGeyser
    Write-Atomic -Path $floodPath -Body $nextFlood

    $keyHash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path)) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $keyHash) {
            throw "Cle Floodgate copiee incorrectement vers $($target.Server)."
        }
    }
}
catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}

Write-Host 'EduGeyser et EduFloodgate configures sur le proxy Velocity principal.'
Write-Host 'Un seul proxy doit ecouter sur UDP 19132.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity. Teste les connexions Bedrock et Education.'
