$ErrorActionPreference = 'Stop'
$source = Join-Path $PSScriptRoot 'CONFIGURER-EDU-BEDROCK.ps1'
$fixture = Join-Path ([IO.Path]::GetTempPath()) ('Larry-Edu-Test-' + [guid]::NewGuid().ToString('N'))
function Get-CimInstance { param($ClassName,$ErrorAction); @() }
function Get-NetTCPConnection { param($State,$LocalPort,$ErrorAction); @() }
function Get-NetUDPEndpoint { param($LocalPort,$ErrorAction); @() }

function New-Fixture {
    param([string]$Root,[string]$FloodgateConfig)
    foreach ($folder in @("$Root/Velocity/plugins/Geyser-Velocity","$Root/Velocity/plugins/floodgate","$Root/Lobby/plugins/floodgate","$Root/SMP/plugins/floodgate")) {
        [IO.Directory]::CreateDirectory($folder) | Out-Null
    }
    [IO.Directory]::CreateDirectory("$Root/BedrockProxy/plugins/Geyser-Velocity") | Out-Null
    foreach ($file in 'velocity.jar','velocity.toml','plugins/geyser-velocity.jar','plugins/floodgate-velocity.jar','plugins/Geyser-Velocity/config.yml') {
        [IO.File]::WriteAllText("$Root/BedrockProxy/$file", 'fixture')
    }
    [IO.File]::WriteAllText("$Root/Velocity/forwarding.secret", 'fixture-forward')
    $geyserLines = @('bedrock:','  port: 19132','  port: 19130','java:','  auth-type: online','advanced:','  bedrock:','    port: 19134')
    [IO.File]::WriteAllText("$Root/Velocity/plugins/Geyser-Velocity/config.yml", ($geyserLines -join [Environment]::NewLine))
    # Aucun saut de ligne final : couvre le cas qui a casse l'ancien configurateur.
    [IO.File]::WriteAllText("$Root/Velocity/plugins/floodgate/config.yml", $FloodgateConfig)
    [IO.File]::WriteAllText("$Root/Velocity/plugins/floodgate/key.pem", 'private-test-key')
}

function Assert-Configured {
    param([string]$Root)
    $flood = [IO.File]::ReadAllText("$Root/Velocity/plugins/floodgate/config.yml")
    if ([regex]::Matches($flood, '(?m)^send-floodgate-data:[ \t]*false\r?$').Count -ne 1) { throw "Floodgate option incorrecte dans $Root." }
    if ([regex]::Matches($flood, '(?m)^send-floodgate-data:').Count -ne 1) { throw "Cle Floodgate dupliquee dans $Root." }
    if ([IO.File]::ReadAllText("$Root/BedrockProxy/forwarding.secret") -ne 'fixture-forward') { throw 'Bedrock key mismatch' }
    $geyser = [IO.File]::ReadAllText("$Root/Velocity/plugins/Geyser-Velocity/config.yml")
    if ($geyser -cnotmatch '(?m)^  bedrock:\r?\n    port: 19134\r?$') { throw 'Nested bedrock modified.' }
    if ([regex]::Matches($geyser, '(?m)^  port:[ \t]*19133\r?$').Count -ne 1) { throw "Port Geyser incorrect dans $Root." }
    if ($geyser -notmatch '(?m)^  auth-type:[ \t]*floodgate\r?$') { throw "Auth-type Geyser incorrect dans $Root." }
    foreach ($server in 'Lobby','SMP') {
        if (Test-Path -LiteralPath "$Root/$server/plugins/edufloodgate-paper.jar") { throw 'Legacy jar still active.' }
        if (Test-Path -LiteralPath "$Root/$server/plugins/floodgate/key.pem") { throw 'Unexpected backend key copy.' }
    }
}

$fallbackRoots = @()
try {
    $duplicateFlood = @('send-floodgate-data: true',"username-prefix: '.'",'send-floodgate-data: false') -join [Environment]::NewLine
    New-Fixture -Root $fixture -FloodgateConfig $duplicateFlood
    foreach ($server in 'Lobby','SMP') { [IO.File]::WriteAllText("$fixture/$server/plugins/edufloodgate-paper.jar", 'legacy') }
    & $source -Reseau $fixture
    if (@(Get-ChildItem -LiteralPath "$fixture/Sauvegardes" -Recurse -Filter '*-edufloodgate-paper.jar').Count -ne 2) { throw 'Missing backups.' }
    Assert-Configured -Root $fixture
    $sourceHash = (Get-FileHash "$fixture/Velocity/plugins/floodgate/key.pem" -Algorithm SHA256).Hash

    & $source -Reseau $fixture
    Assert-Configured -Root $fixture
    if ((Get-FileHash "$fixture/Velocity/plugins/floodgate/key.pem" -Algorithm SHA256).Hash -ne $sourceHash) { throw 'Une seconde execution a modifie la cle du proxy.' }

    foreach ($eol in @("`r`n", "`n")) {
        $caseRoot = $fixture + '-eol-' + $eol.Length
        $fallbackRoots += $caseRoot
        $body = @('key-file-name: key.pem','metrics:','  enabled: true','config-version: 4','send-floodgate-data: false','') -join $eol
        New-Fixture -Root $caseRoot -FloodgateConfig $body
        & $source -Reseau $caseRoot
        Assert-Configured -Root $caseRoot
        if ([IO.File]::ReadAllText("$caseRoot/Velocity/plugins/floodgate/config.yml") -cne $body) { throw 'Floodgate line endings changed.' }
    }
    Write-Host 'PASS: Floodgate v4 with CRLF and LF final lines'
    $fixtureMissing = $fixture + '-missing'
    New-Fixture -Root $fixtureMissing -FloodgateConfig "username-prefix: '.'"
    & $source -Reseau $fixtureMissing
    Assert-Configured -Root $fixtureMissing

    # Teste le chemin par defaut depuis un script place dans le dossier reseau,
    # avec un dossier qui contient des espaces, comme D:\LarrySMP-Network (1).
    $fixtureFallback = $fixture + '-fallback path'
    $fallbackRoots += $fixtureFallback
    New-Fixture -Root $fixtureFallback -FloodgateConfig "username-prefix: '.'"
    $fallbackScript = Join-Path $fixtureFallback 'CONFIGURER-EDU-BEDROCK.ps1'
    Copy-Item -LiteralPath $source -Destination $fallbackScript
    & $fallbackScript
    Assert-Configured -Root $fixtureFallback

    # Un argument explicitement vide doit lui aussi retomber sur le dossier du script.
    $fixtureEmpty = $fixture + '-empty path'
    $fallbackRoots += $fixtureEmpty
    New-Fixture -Root $fixtureEmpty -FloodgateConfig "username-prefix: '.'"
    $emptyScript = Join-Path $fixtureEmpty 'CONFIGURER-EDU-BEDROCK.ps1'
    Copy-Item -LiteralPath $source -Destination $emptyScript
    & $emptyScript -Reseau ''
    Assert-Configured -Root $fixtureEmpty

    Write-Host 'PASS: Education 19133 and BedrockProxy forwarding'
    Write-Host 'PASS: duplicate Floodgate keys normalized'
    Write-Host 'PASS: missing send-floodgate-data added'
    Write-Host 'PASS: Geyser port/auth-type configured'
    Write-Host 'PASS: proxy-only mode and legacy Paper JAR backups'
    Write-Host 'PASS: repeated execution is idempotent'
    Write-Host 'PASS: default and empty network paths work with spaces'
}
finally {
    foreach ($path in @($fixture, ($fixture + '-missing')) + $fallbackRoots) {
        if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Recurse -Force }
    }
}