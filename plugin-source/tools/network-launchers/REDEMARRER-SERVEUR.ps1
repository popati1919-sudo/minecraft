[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)]
    [ValidateSet('Velocity','Lobby','SMP')]
    [string]$Server
)
$ErrorActionPreference = 'Stop'
$root = (Get-Item -LiteralPath $PSScriptRoot -ErrorAction Stop).FullName
$serverDir = Join-Path $root $Server

if ($Server -eq 'Velocity') {
    $jar = Join-Path $serverDir 'velocity.jar'
    $port = 25565
    $javaArguments = '-Dlarpers.server=Velocity -Xms512M -Xmx1G -jar velocity.jar'
} else {
    $jar = Join-Path $serverDir 'paper.jar'
    $port = if ($Server -eq 'Lobby') { 25566 } else { 25567 }
    $eula = Join-Path $serverDir 'eula.txt'
    if (-not (Test-Path -LiteralPath $eula -PathType Leaf) -or -not (Select-String -LiteralPath $eula -Encoding UTF8 -Pattern '^[ \t]*eula[ \t]*=[ \t]*true[ \t]*$' -CaseSensitive -Quiet)) {
        throw "EULA absente ou non acceptee pour $Server : $eula"
    }
    $javaArguments = "-Dlarpers.server=$Server -Xms512M @larry-heap.args -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UseStringDeduplication -jar paper.jar --nogui"
}
if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) {
    throw "JAR requis absent pour $Server : $jar"
}
if (-not (Get-Command java.exe -ErrorAction SilentlyContinue) -and -not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw 'Java 25 est introuvable dans PATH.'
}

$marker = "-Dlarpers.server=$Server"
$running = @(Get-CimInstance -ClassName Win32_Process -ErrorAction Stop | Where-Object {
    $_.Name -match '^javaw?\.exe$' -and $_.CommandLine -and $_.CommandLine.Contains($marker)
})
if ($running.Count -gt 1) {
    throw "Plusieurs processus $Server sont detectes; aucun processus n a ete arrete."
}
if ($running.Count -eq 1) {
    $shell = New-Object -ComObject WScript.Shell
    if (-not $shell.AppActivate("Larry $Server")) {
        throw "Console Larry $Server introuvable. Arrete le serveur proprement depuis sa console puis relance."
    }
    Start-Sleep -Milliseconds 400
    $shell.SendKeys("stop{ENTER}")
    $pidToWait = [int]$running[0].ProcessId
    $deadline = (Get-Date).AddSeconds(120)
    do {
        Start-Sleep -Seconds 2
        $stillRunning = Get-Process -Id $pidToWait -ErrorAction SilentlyContinue
    } while ($stillRunning -and (Get-Date) -lt $deadline)
    if ($stillRunning) {
        throw "Arret non confirme pour $Server apres 120 secondes. Aucun redemarrage force."
    }
}

$tcpBusy = @(Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue)
if ($tcpBusy.Count -gt 0) {
    throw "Le port TCP $port est encore utilise. Aucun nouveau processus $Server ne sera lance."
}
if ($Server -eq 'Velocity' -and @(Get-NetUDPEndpoint -LocalPort 19132 -ErrorAction SilentlyContinue).Count -gt 0) {
    throw 'Le port UDP 19132 est encore utilise. Verifie l ancienne instance Velocity/Geyser.'
}

$commandShell = if ($env:ComSpec) { $env:ComSpec } else { 'cmd.exe' }
$command = "title Larry $Server & java $javaArguments"
Start-Process -FilePath $commandShell -WorkingDirectory $serverDir -ArgumentList @('/k', $command)
Write-Host "$Server redemarre dans une nouvelle console."
if ($Server -eq 'Velocity') {
    Write-Host 'Velocity expose Java TCP 25565 et Geyser/EduGeyser UDP 19132.'
} else {
    Write-Host "Le backend $Server reste prive sur 127.0.0.1:$port."
}