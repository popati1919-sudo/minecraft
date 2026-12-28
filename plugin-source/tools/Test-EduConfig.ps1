$ErrorActionPreference='Stop'
$source = Join-Path $PSScriptRoot 'CONFIGURER-EDU-BEDROCK.ps1'
$dest = Join-Path $env:RUNNER_TEMP ('Larry test '+[guid]::NewGuid().ToString('N'))
$geyserFixture = Join-Path $dest 'Velocity/plugins/Geyser-Velocity'
$floodFixture = Join-Path $dest 'Velocity/plugins/floodgate'
foreach($folder in @($geyserFixture,$floodFixture,"$dest/Lobby/plugins","$dest/SMP/plugins")){
    [IO.Directory]::CreateDirectory($folder) | Out-Null
}
[IO.File]::WriteAllText("$geyserFixture/config.yml","auth-type: online")
[IO.File]::WriteAllText("$floodFixture/config.yml","send-floodgate-data: false")
[IO.File]::WriteAllText("$floodFixture/key.pem","fixture")
function Get-CimInstance { [pscustomobject]@{ProcessId=123;CommandLine='javaw.exe -Xmx3G net.minecraft.client.main.Main'} }
. $source -Reseau $dest
if([IO.File]::ReadAllText("$geyserFixture/config.yml") -ne 'auth-type: floodgate'){throw 'Geyser'}
if([IO.File]::ReadAllText("$floodFixture/config.yml") -ne 'send-floodgate-data: true'){throw 'Floodgate'}
foreach($backend in 'Lobby','SMP'){
    if([IO.File]::ReadAllText("$dest/$backend/plugins/floodgate/key.pem") -ne 'fixture'){throw 'key'}
}
Assert-LarryStopped @() @()
Assert-LarryStopped @([pscustomobject]@{CommandLine='java -jar editor.jar'}) @(8765)
foreach($cmd in @('java -jar velocity.jar','java -jar paper.jar --nogui','java -jar "D:\Mes jeux\Velocity\velocity.jar"','java -Dlarpers.server=SMP','java -Dlarpers.server=Lobby')){
    try{Assert-LarryStopped @([pscustomobject]@{ProcessId=42;CommandLine=$cmd}) @();throw 'missed server'}
    catch{if($_.Exception.Message -notmatch 'PID 42'){throw}}
}
foreach($port in 25565,25566,25567){
    try{Assert-LarryStopped @() @($port);throw 'missed listener'}
    catch{if($_.Exception.Message -notmatch "TCP $port"){throw}}
}
Write-Host 'Larry configuration tests passed'
