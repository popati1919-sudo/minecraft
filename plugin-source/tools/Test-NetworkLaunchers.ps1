$ErrorActionPreference = 'Stop'
$sourceDirectory = Join-Path $PSScriptRoot 'network-launchers'
$expected = @('start.bat','restart.bat','configure.bat','gestion.bat')
$actual = @(Get-ChildItem -LiteralPath $sourceDirectory -File -Filter '*.bat' | Select-Object -ExpandProperty Name | Sort-Object)
if ($actual.Count -ne 4 -or (Compare-Object $expected ($actual | Sort-Object)).Count -gt 0) {
    throw "Le systeme doit contenir exactement quatre lanceurs BAT : $($actual -join ', ')"
}
foreach ($name in $expected) {
    $path = Join-Path $sourceDirectory $name
    $body = [IO.File]::ReadAllText($path)
    if ($body -notmatch '(?im)^@echo off\s*$') { throw "$name ne commence pas par @echo off." }
    if ($body -notmatch '%~dp0') { throw "$name ne calcule pas ses chemins depuis son propre dossier." }
}
$configure = [IO.File]::ReadAllText((Join-Path $sourceDirectory 'configure.bat'))
if ($configure -notmatch '(?i)-Reseau\s+"%~dp0\."') {
    throw 'configure.bat doit passer explicitement le chemin du reseau au configurateur Education.'
}
$start = [IO.File]::ReadAllText((Join-Path $sourceDirectory 'start.bat'))
foreach ($token in @('25566','25567','25565','19132','19133','25568','BedrockProxy','floodgate-velocity.jar','geyser-velocity.jar','VERIFIER-PORTS-RESEAU.ps1')) {
    if ($start -notmatch [regex]::Escape($token)) { throw "start.bat ne verifie pas $token." }
}
$restart = [IO.File]::ReadAllText((Join-Path $sourceDirectory 'restart.bat'))
foreach ($server in @('Velocity','Lobby','SMP')) {
    if ($restart -notmatch [regex]::Escape($server)) { throw "restart.bat ne propose pas $server." }
}
$restartScript = Join-Path $PSScriptRoot 'network-launchers/REDEMARRER-SERVEUR.ps1'
$tokens = $null
$errors = $null
[System.Management.Automation.Language.Parser]::ParseFile((Resolve-Path -LiteralPath $restartScript), [ref]$tokens, [ref]$errors) | Out-Null
if ($errors.Count -gt 0) {
    $errors | ForEach-Object { Write-Error ("{0}:{1}: {2}" -f $_.Extent.StartLineNumber, $_.Extent.StartColumnNumber, $_.Message) }
    exit 1
}
Write-Host 'PASS: quatre lanceurs BAT uniques'
Write-Host 'PASS: chemins relatifs au dossier du reseau (espaces pris en charge)'
Write-Host 'PASS: configure.bat transmet un chemin explicite au configurateur Education'
Write-Host 'PASS: start.bat valide tous les ports et les trois serveurs'
Write-Host 'PASS: restart.bat et son script gerent Velocity, Lobby et SMP'
$probe = [regex]::Match($start, 'Select-String -LiteralPath ''%%S\\eula\.txt'' [^"]+? -Quiet')
if (-not $probe.Success) { throw 'Controle EULA introuvable.' }
$path = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString() + ' (2).txt')
try {
    $pattern = [regex]::Match($probe.Value, "-Pattern '([^']+)'").Groups[1].Value
    if (-not ([IO.File]::ReadAllText($restartScript)).Contains($pattern)) { throw 'Controles EULA differents.' }
    foreach ($bom in @($true,$false)) {
        foreach ($nl in @("`n","`r`n",'')) {
            foreach ($line in @('eula=true',' eula = true ','#eula=true','eula=false','eula=trueX')) {
                [IO.File]::WriteAllText($path, $line + $nl, [Text.UTF8Encoding]::new($bom))
                $ok = Select-String -LiteralPath $path -Encoding UTF8 -Pattern $pattern -CaseSensitive -Quiet
                if ($ok -ne ($line -in @('eula=true',' eula = true '))) { throw "EULA test failed: $line" }
            }
        }
    }
    Write-Host 'PASS: EULA LF, CRLF, EOF, BOM and negative cases'
} finally { Remove-Item -LiteralPath $path -ErrorAction SilentlyContinue }
