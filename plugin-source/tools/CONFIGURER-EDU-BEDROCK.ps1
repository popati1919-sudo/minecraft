param([string]$Reseau = $PSScriptRoot)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath $Reseau).Path
$proxyPlugins = Join-Path $root 'Velocity/plugins'
if (-not (Test-Path -LiteralPath $proxyPlugins -PathType Container)) { throw "Dossier absent : $proxyPlugins. Lance Velocity une fois, puis arrete-le." }

function Get-PortOwners([int]$Port, [string]$Protocol) {
    if ($Protocol -eq 'TCP') { return @(Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique) }
    return @(Get-NetUDPEndpoint -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -ExpandProperty OwningProcess -Unique)
}
foreach ($entry in @(@{ Port = 25565; Protocol = 'TCP' }, @{ Port = 19132; Protocol = 'UDP' }, @{ Port = 19132; Protocol = 'TCP' })) {
    $owners = @(Get-PortOwners -Port $entry.Port -Protocol $entry.Protocol)
    if ($owners.Count -gt 0) {
        $details = foreach ($owner in $owners) {
            $proc = Get-CimInstance Win32_Process -Filter "ProcessId = $owner" -ErrorAction SilentlyContinue
            if ($proc) { "PID $owner : $($proc.Name)" } else { "PID $owner" }
        }
        throw "Port $($entry.Port)/$($entry.Protocol) deja utilise. Arrete Velocity et les autres serveurs avant de continuer. $($details -join '; ')"
    }
}

# Identifier la configuration Geyser du proxy.
$geyserCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $raw = [IO.File]::ReadAllText($_.FullName).TrimStart([char]0xFEFF)
    if ([regex]::IsMatch($raw, '(?m)^bedrock[ \t]*:')) { $geyserCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $raw } }
}
if ($geyserCandidates.Count -ne 1) { throw "Configuration Geyser absente ou ambigue : $($geyserCandidates.Count) fichier(s) candidat(s)." }
$geyserPath = $geyserCandidates[0].Path
$geyserBody = $geyserCandidates[0].Body
$crlf = [string]([char]13) + [char]10
$lf = [string]([char]10)
$newline = if ($geyserBody.Contains($crlf)) { $crlf } else { $lf }
$lines = [System.Collections.Generic.List[string]]::new()
foreach ($line in [regex]::Split($geyserBody, '\r\n|\n|\r')) { $lines.Add($line) }

function Set-DirectYamlKey {
    param(
        [System.Collections.Generic.List[string]]$Lines,
        [string]$Section,
        [string]$Key,
        [string]$Value,
        [switch]$CreateSection,
        [string[]]$DefaultChildren = @()
    )
    $sectionPattern = '^' + [regex]::Escape($Section) + '[ \t]*:[ \t]*(?:#.*)?$'
    $sectionIndexes = @()
    for ($n = 0; $n -lt $Lines.Count; $n++) { if ($Lines[$n] -match $sectionPattern) { $sectionIndexes += $n } }

    if ($sectionIndexes.Count -eq 0) {
        if (-not $CreateSection) { throw "Section YAML '$Section' introuvable dans Geyser." }
        if ($Lines.Count -gt 0 -and $Lines[$Lines.Count - 1] -ne '') { $Lines.Add('') }
        $Lines.Add($Section + ':')
        foreach ($child in $DefaultChildren) { $Lines.Add('  ' + $child) }
        $sectionIndexes = @($Lines.Count - $DefaultChildren.Count - 1)
    }
    if ($sectionIndexes.Count -ne 1) { throw "Section YAML '$Section' presente $($sectionIndexes.Count) fois; aucune modification appliquee." }

    $sectionIndex = [int]$sectionIndexes[0]
    $sectionIndent = [regex]::Match($Lines[$sectionIndex], '^[ \t]*').Value.Length
    $childIndent = $sectionIndent + 2
    $end = $Lines.Count
    for ($n = $sectionIndex + 1; $n -lt $Lines.Count; $n++) {
        if ($Lines[$n] -match '^([ \t]*)[^ \t#][^:]*:[ \t]*(?:#.*)?$') {
            $indent = [regex]::Match($Lines[$n], '^[ \t]*').Value.Length
            if ($indent -le $sectionIndent) { $end = $n; break }
        }
    }

    $keyPattern = '^([ \t]+)' + [regex]::Escape($Key) + '[ \t]*:[ \t]*[^\r\n]*$'
    $keyLineIndexes = @()
    for ($n = $sectionIndex + 1; $n -lt $end; $n++) {
        if ($Lines[$n] -match $keyPattern) {
            $indent = [regex]::Match($Lines[$n], '^[ \t]*').Value.Length
            if ($indent -eq $childIndent) { $keyLineIndexes += $n }
        }
    }
    if ($keyLineIndexes.Count -gt 0) {
        $first = [int]$keyLineIndexes[0]
        $prefix = [regex]::Match($Lines[$first], '^([ \t]+' + [regex]::Escape($Key) + '[ \t]*:[ \t]*)').Groups[1].Value
        $Lines[$first] = $prefix + $Value
        if ($keyLineIndexes.Count -gt 1) {
            $duplicates = @($keyLineIndexes | Select-Object -Skip 1 | Sort-Object -Descending)
            foreach ($duplicate in $duplicates) { $Lines.RemoveAt([int]$duplicate) }
        }
    } else {
        $Lines.Insert($end, (' ' * $childIndent + $Key + ': ' + $Value))
    }
}

Set-DirectYamlKey -Lines $lines -Section 'bedrock' -Key 'port' -Value '19132'
Set-DirectYamlKey -Lines $lines -Section 'remote' -Key 'auth-type' -Value 'floodgate' -CreateSection -DefaultChildren @('address: auto','port: 25565','auth-type: floodgate')
$nextGeyser = [string]::Join($newline, $lines.ToArray())

# Configuration Floodgate du proxy.
$floodCandidates = @()
Get-ChildItem -LiteralPath $proxyPlugins -Filter 'config.yml' -File -Recurse | ForEach-Object {
    $raw = [IO.File]::ReadAllText($_.FullName).TrimStart([char]0xFEFF)
    if ([regex]::IsMatch($raw, '(?m)^send-floodgate-data[ \t]*:')) { $floodCandidates += [pscustomobject]@{ Path = $_.FullName; Body = $raw } }
}
if ($floodCandidates.Count -ne 1) { throw "Configuration Floodgate absente ou ambigue : $($floodCandidates.Count) fichier(s) candidat(s)." }
$floodPath = $floodCandidates[0].Path
$floodBody = $floodCandidates[0].Body
$floodRegex = '(?m)^([ \t]*send-floodgate-data[ \t]*:[ \t]*)[^\r\n]*$'
if ([regex]::Matches($floodBody, $floodRegex).Count -ne 1) { throw 'Cle send-floodgate-data absente ou ambigue dans Floodgate.' }
$nextFlood = [regex]::Replace($floodBody, $floodRegex, '$1true', 1)

$keyCandidates = @(Get-ChildItem -LiteralPath $proxyPlugins -Filter 'key.pem' -File -Recurse)
if ($keyCandidates.Count -ne 1) { throw "Cle Floodgate absente ou ambigue : $($keyCandidates.Count) fichier(s). Lance Velocity une fois puis arrete-le." }
$keyPath = $keyCandidates[0].FullName
$targets = @()
foreach ($server in @('Lobby', 'SMP')) {
    $folder = Join-Path $root "$server/plugins"
    if (-not (Test-Path -LiteralPath $folder -PathType Container)) { throw "Backend absent : $folder" }
    $targets += [pscustomobject]@{ Server = $server; Path = Join-Path $folder 'floodgate/key.pem' }
}

$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodPath -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $keyPath -Destination (Join-Path $backup 'key.pem')

$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-Atomic {
    param([string]$Path, [string]$Body)
    $temp = $Path + '.larry-new'
    try {
        [IO.File]::WriteAllText($temp, $Body, $utf8)
        Move-Item -LiteralPath $temp -Destination $Path -Force
    } finally {
        if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp -Force }
    }
}
try {
    Write-Atomic -Path $geyserPath -Body $nextGeyser
    Write-Atomic -Path $floodPath -Body $nextFlood
    $keyHash = (Get-FileHash -LiteralPath $keyPath -Algorithm SHA256).Hash
    foreach ($target in $targets) {
        $targetDirectory = [IO.Path]::GetDirectoryName($target.Path)
        [IO.Directory]::CreateDirectory($targetDirectory) | Out-Null
        Copy-Item -LiteralPath $keyPath -Destination $target.Path -Force
        if ((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $keyHash) { throw "Copie de la cle Floodgate invalide pour $($target.Server)." }
    }
} catch {
    Write-Warning "Configuration interrompue. Sauvegarde disponible : $backup"
    throw
}
Write-Host 'Configuration Geyser/Floodgate terminee.'
Write-Host 'Bedrock : UDP 19132. Authentification : Floodgate.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Demarre Lobby, SMP, puis Velocity.'
