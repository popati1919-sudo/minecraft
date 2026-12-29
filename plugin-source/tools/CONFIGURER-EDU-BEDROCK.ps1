[CmdletBinding()]
param(
    [AllowNull()]
    [AllowEmptyString()]
    [string]$Reseau
)
$ErrorActionPreference = 'Stop'

# Le chemin peut etre omis ou transmis vide par un ancien lanceur BAT.
# Dans les deux cas, on utilise le dossier reel de ce script.
if ([string]::IsNullOrWhiteSpace($Reseau)) {
    $scriptFile = $PSCommandPath
    if ([string]::IsNullOrWhiteSpace($scriptFile)) {
        $scriptFile = $MyInvocation.MyCommand.Path
    }
    if ([string]::IsNullOrWhiteSpace($scriptFile)) {
        throw 'Chemin du reseau absent. Relance configure.bat depuis le dossier LarrySMP-Network.'
    }
    $Reseau = Split-Path -Parent $scriptFile
}

$Reseau = [Environment]::ExpandEnvironmentVariables($Reseau.Trim().Trim([char]'"'))
if ([string]::IsNullOrWhiteSpace($Reseau)) {
    throw 'Le chemin du reseau est vide. Place CONFIGURER-EDU-BEDROCK.ps1 dans le dossier racine du reseau.'
}
if (-not (Test-Path -LiteralPath $Reseau -PathType Container)) {
    throw "Dossier du reseau introuvable : <$Reseau>. Le chemin doit pointer vers LarrySMP-Network."
}
$root = (Get-Item -LiteralPath $Reseau -ErrorAction Stop).FullName
if ([string]::IsNullOrWhiteSpace($root)) {
    throw "Impossible de determiner le dossier racine du reseau a partir de <$Reseau>."
}
$proxyPlugins = Join-Path $root 'Velocity/plugins'
$geyserPath = Join-Path $proxyPlugins 'Geyser-Velocity/config.yml'
$floodgateDirectory = Join-Path $proxyPlugins 'floodgate'
$floodgatePath = Join-Path $floodgateDirectory 'config.yml'
$keyPath = Join-Path $floodgateDirectory 'key.pem'
foreach ($required in @($proxyPlugins, $geyserPath, $floodgatePath, $keyPath)) {
    if (-not (Test-Path -LiteralPath $required)) {
        throw "Fichier ou dossier requis absent : $required. Lance configure.bat, option 1, demarre Velocity une fois pour generer les configurations et la cle, arrete Velocity proprement, puis relance l'option 2."
    }
}
if ((Get-Item -LiteralPath $keyPath).Length -eq 0) { throw "La cle privee Floodgate est vide : $keyPath" }

# Ne jamais modifier les fichiers pendant que Velocity ou Paper est actif.
$javaProcesses = @(Get-CimInstance -ClassName Win32_Process -ErrorAction Stop | Where-Object {
    $_.Name -match '^javaw?\.exe$' -and $_.CommandLine -and
    $_.CommandLine -match '(?i)(Geyser-Standalone\.jar|velocity\.jar|paper\.jar|com\.velocitypowered\.proxy\.Velocity|io\.papermc\.paperclip\.Main)'
})
if ($javaProcesses.Count -gt 0) {
    $running = $javaProcesses | ForEach-Object { "PID $($_.ProcessId): $($_.CommandLine)" }
    throw "Arrete Velocity, Lobby et SMP avant la configuration. Processus detectes : $($running -join ' | ')"
}
foreach ($port in @(25565, 25566, 25567, 25568, 19132, 19133)) {
    if (@(Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue).Count -gt 0) {
        throw "Le port TCP $port est encore utilise. Arrete les serveurs avant de continuer."
    }
}
if (@(Get-NetUDPEndpoint -LocalPort 19132,19133 -ErrorAction SilentlyContinue).Count -gt 0) {
    throw 'Le port UDP 19132 ou 19133 est encore utilise. Arrete Velocity avant de continuer.'
}

function Set-YamlScalar {
    param([Parameter(Mandatory)][string]$Body,[Parameter(Mandatory)][string]$Key,[Parameter(Mandatory)][string]$Value,[string]$Section)
    $crlf = [string]([char]13) + [char]10
    $newline = if ($Body.Contains($crlf)) { $crlf } else { [string]([char]10) }
    $lines = [System.Collections.Generic.List[string]]::new()
    foreach ($line in [regex]::Split($Body, '\r\n|\n|\r')) { $lines.Add($line) }
    if ([string]::IsNullOrEmpty($Section)) { $start = 0; $end = $lines.Count; $indent = 0 }
    else {
        $sectionPattern = '^' + [regex]::Escape($Section) + '[ \t]*:[ \t]*(?:#.*)?$'
        $sections = @()
        for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i] -match $sectionPattern) { $sections += $i } }
        if ($sections.Count -eq 0) {
            if ($lines.Count -gt 0 -and $lines[$lines.Count - 1] -ne '') { $lines.Add('') }
            $lines.Add($Section + ':'); $lines.Add('  ' + $Key + ': ' + $Value)
            return [string]::Join($newline, $lines.ToArray())
        }
        if ($sections.Count -ne 1) { throw "Section YAML '$Section' presente $($sections.Count) fois. Corrige les sections dupliquees avant de continuer." }
        $start = [int]$sections[0] + 1
        $indent = [regex]::Match($lines[$start - 1], '^[ \t]*').Value.Length
        $childIndent = $null
        $end = $lines.Count
        for ($i = $start; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -match '^([ \t]*)[^ \t#]') {
                $candidateIndent = [regex]::Match($lines[$i], '^[ \t]*').Value.Length
                if ($candidateIndent -le $indent) { $end = $i; break }
                if ($null -eq $childIndent) { $childIndent = $candidateIndent }
            }
        }
    }
    $expectedIndent = if ([string]::IsNullOrEmpty($Section)) { 0 } elseif ($null -ne $childIndent) { $childIndent } else { $indent + 2 }
    $keyPattern = '^([ \t]*)' + [regex]::Escape($Key) + '[ \t]*:[ \t]*.*$'
    $keyIndexes = @()
    for ($i = $start; $i -lt $end; $i++) {
        if ($lines[$i] -match $keyPattern -and [regex]::Match($lines[$i], '^[ \t]*').Value.Length -eq $expectedIndent) { $keyIndexes += $i }
    }
    if ($keyIndexes.Count -gt 0) {
        $first = [int]$keyIndexes[0]
        $prefix = [regex]::Match($lines[$first], '^([ \t]*' + [regex]::Escape($Key) + '[ \t]*:[ \t]*)').Groups[1].Value
        $lines[$first] = $prefix + $Value
        if ($keyIndexes.Count -gt 1) { foreach ($duplicate in @($keyIndexes | Select-Object -Skip 1 | Sort-Object -Descending)) { $lines.RemoveAt([int]$duplicate) } }
    }
    else {
        $newLine = (' ' * $expectedIndent) + $Key + ': ' + $Value
        if ([string]::IsNullOrEmpty($Section)) { if ($lines.Count -gt 0 -and $lines[$lines.Count - 1] -ne '') { $lines.Add('') }; $lines.Add($newLine) } else { $lines.Insert($end, $newLine) }
    }
    return [string]::Join($newline, $lines.ToArray())
}

$geyserBody = [IO.File]::ReadAllText($geyserPath).TrimStart([char]0xFEFF)
$floodgateBody = [IO.File]::ReadAllText($floodgatePath).TrimStart([char]0xFEFF)
$nextGeyser = Set-YamlScalar -Body $geyserBody -Section 'bedrock' -Key 'port' -Value '19133'
$authSection = if ($geyserBody -match '(?m)^java[ \t]*:') { 'java' } else { 'remote' }
if ($nextGeyser -match '(?m)^[ \t]+clone-remote-port:') {
    $nextGeyser = Set-YamlScalar -Body $nextGeyser -Section 'bedrock' -Key 'clone-remote-port' -Value 'false'
}
$bed = Join-Path $root 'BedrockProxy'
foreach ($file in 'velocity.jar','velocity.toml','plugins/geyser-velocity.jar','plugins/floodgate-velocity.jar','plugins/Geyser-Velocity/config.yml') {
    if (-not (Test-Path -LiteralPath (Join-Path $bed $file) -PathType Leaf)) { throw "Copie le dossier BedrockProxy du nouveau ZIP : $file absent." }
}
$nextGeyser = Set-YamlScalar -Body $nextGeyser -Section $authSection -Key 'auth-type' -Value 'floodgate'
# EduFloodgate v2.2.5-edu.13 supports this root-level proxy option.
# Replace root-level entries directly; do not rely on line splitting for files without a final newline.
$nextFloodgate = [regex]::Replace($floodgateBody, '(?m)^send-floodgate-data[ \t]*:[^\r\n]*(?:\r?\n|$)', '')
$floodgateNewline = if ($floodgateBody.Contains(([string][char]13 + [char]10))) { [string][char]13 + [char]10 } else { [string][char]10 }
$nextFloodgate = $nextFloodgate.TrimEnd([char]13, [char]10) + $floodgateNewline + 'send-floodgate-data: false' + $floodgateNewline

$targets = @()
foreach ($server in @('Lobby', 'SMP')) {
    $backendPlugins = Join-Path $root "$server/plugins"
    if (-not (Test-Path -LiteralPath $backendPlugins -PathType Container)) { throw "Dossier plugins du backend absent : $backendPlugins" }
    $legacy = Join-Path $backendPlugins 'edufloodgate-paper.jar'
    if (Test-Path -LiteralPath $legacy -PathType Leaf) {
        $targets += [pscustomobject]@{ Server = $server; Jar = $legacy }
    }
}
$backup = Join-Path $root ('Sauvegardes/Edu-config-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($backup) | Out-Null
Copy-Item -LiteralPath $geyserPath -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $floodgatePath -Destination (Join-Path $backup 'floodgate-config.yml')
$utf8 = [System.Text.UTF8Encoding]::new($false)
function Write-ConfigAtomically {
    param([string]$Path,[string]$Body)
    $temporary = $Path + '.larry-new'
    try { [IO.File]::WriteAllText($temporary, $Body, $utf8); Move-Item -LiteralPath $temporary -Destination $Path -Force }
    finally { if (Test-Path -LiteralPath $temporary) { Remove-Item -LiteralPath $temporary -Force } }
}
try {
    $forward = Join-Path $root 'Velocity/forwarding.secret'
    $destSecret = Join-Path $bed 'forwarding.secret'
    if ([string]::IsNullOrWhiteSpace([IO.File]::ReadAllText($forward))) { throw 'Secret Velocity vide.' }
    if (Test-Path -LiteralPath $destSecret) { Copy-Item -LiteralPath $destSecret -Destination (Join-Path $backup 'bedrock-forwarding.secret') }
    Copy-Item -LiteralPath $forward -Destination $destSecret -Force
    if ((Get-FileHash -LiteralPath $forward).Hash -ne (Get-FileHash -LiteralPath $destSecret).Hash) { throw 'Secret forwarding different.' }
    if ($geyserBody -cne $nextGeyser) { Write-ConfigAtomically -Path $geyserPath -Body $nextGeyser }
    if ($floodgateBody -cne $nextFloodgate) { Write-ConfigAtomically -Path $floodgatePath -Body $nextFloodgate }
    foreach ($target in $targets) {
        Move-Item -LiteralPath $target.Jar -Destination (Join-Path $backup ($target.Server + '-edufloodgate-paper.jar'))
        Write-Host "Ancien EduFloodgate Paper de $($target.Server) deplace dans $backup"
    }
    $entries = @([IO.File]::ReadAllLines($floodgatePath) | Where-Object { $_ -cmatch '^send-floodgate-data[ \t]*:' })
    if ($entries.Count -ne 1 -or $entries[0] -cnotmatch '^send-floodgate-data[ \t]*:[ \t]*false[ \t]*$') {
        throw "Verification finale echouee dans $floodgatePath : send-floodgate-data doit apparaitre une seule fois avec la valeur false. Entrees trouvees : $($entries.Count)."
    }
}
catch { Write-Warning "Configuration interrompue. Les fichiers precedents sont sauvegardes dans : $backup"; throw }
Write-Host 'Configuration Geyser/EduFloodgate terminee.'
Write-Host 'Bedrock 19132 et Education 19133 via Floodgate.'
Write-Host 'EduFloodgate : send-floodgate-data: false (une seule entree).'
Write-Host 'EduFloodgate actif sur Velocity uniquement.'
Write-Host "Sauvegarde : $backup"
Write-Host 'Relance start.bat pour les quatre consoles. La connexion Education doit encore etre testee en jeu.'
