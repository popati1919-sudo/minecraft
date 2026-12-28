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
    $geyserLines = @('bedrock:','  port: 19132','  port: 19133','remote:','  auth-type: online')
    [IO.File]::WriteAllText("$Root/Velocity/plugins/Geyser-Velocity/config.yml", ($geyserLines -join [Environment]::NewLine))
    [IO.File]::WriteAllText("$Root/Velocity/plugins/floodgate/config.yml", $FloodgateConfig)
    [IO.File]::WriteAllText("$Root/Velocity/plugins/floodgate/key.pem", 'private-test-key')
}
try {
    $duplicateFlood = @('send-floodgate-data: false',"username-prefix: '.'",'send-floodgate-data: false') -join [Environment]::NewLine
    New-Fixture -Root $fixture -FloodgateConfig $duplicateFlood
    & $source -Reseau $fixture
    $flood = [IO.File]::ReadAllText("$fixture/Velocity/plugins/floodgate/config.yml")
    if ([regex]::Matches($flood, '(?m)^send-floodgate-data:[ \t]*true$').Count -ne 1) { throw 'Duplicate Floodgate keys were not normalized.' }
    if ([regex]::Matches($flood, '(?m)^send-floodgate-data:').Count -ne 1) { throw 'Floodgate key is still duplicated.' }
    $geyser = [IO.File]::ReadAllText("$fixture/Velocity/plugins/Geyser-Velocity/config.yml")
    if ([regex]::Matches($geyser, '(?m)^  port:[ \t]*19132$').Count -ne 1) { throw 'Geyser bedrock port was not normalized.' }
    if ($geyser -notmatch '(?m)^  auth-type:[ \t]*floodgate$') { throw 'Geyser remote auth-type was not set.' }
    $sourceHash = (Get-FileHash "$fixture/Velocity/plugins/floodgate/key.pem" -Algorithm SHA256).Hash
    foreach ($server in 'Lobby','SMP') {
        $backendKey = "$fixture/$server/plugins/floodgate/key.pem"
        if (-not (Test-Path $backendKey)) { throw "Missing key on $server." }
        if ((Get-FileHash $backendKey -Algorithm SHA256).Hash -ne $sourceHash) { throw "Mismatched key on $server." }
    }
    & $source -Reseau $fixture
    $flood2 = [IO.File]::ReadAllText("$fixture/Velocity/plugins/floodgate/config.yml")
    if ([regex]::Matches($flood2, '(?m)^send-floodgate-data:').Count -ne 1) { throw 'Second run created duplicate Floodgate keys.' }
    if ((Get-FileHash "$fixture/Velocity/plugins/floodgate/key.pem" -Algorithm SHA256).Hash -ne $sourceHash) { throw 'Second run changed the proxy key.' }

    $fixtureMissing = $fixture + '-missing'
    $missingFlood = @("username-prefix: '.'") -join [Environment]::NewLine
    New-Fixture -Root $fixtureMissing -FloodgateConfig $missingFlood
    & $source -Reseau $fixtureMissing
    $missingResult = [IO.File]::ReadAllText("$fixtureMissing/Velocity/plugins/floodgate/config.yml")
    if ($missingResult -notmatch '(?m)^send-floodgate-data:[ \t]*true$') { throw 'Missing Floodgate setting was not added.' }
    Write-Host 'PASS: duplicate keys normalized'
    Write-Host 'PASS: missing send-floodgate-data added'
    Write-Host 'PASS: Geyser port/auth-type configured'
    Write-Host 'PASS: key hashes match on Velocity, Lobby and SMP'
    Write-Host 'PASS: repeated execution is idempotent'
}
finally {
    if (Test-Path $fixture) { Remove-Item -LiteralPath $fixture -Recurse -Force }
    if (Test-Path ($fixture + '-missing')) { Remove-Item -LiteralPath ($fixture + '-missing') -Recurse -Force }
}
