param([string]$Reseau = $PSScriptRoot)
$ErrorActionPreference = 'Stop'
$root=(Resolve-Path -LiteralPath $Reseau).Path
# Java clients, IDEs and Gradle daemons can remain open.
function Assert-LarryStopped($Processes, $Listeners){
    $active = @()
    foreach($proc in $Processes){
        $cmd = [string]$proc.CommandLine
        $role = $null
        if($cmd -match '(?:^|[\s"])-Dlarpers\.server=(Lobby|SMP)(?=[\s"]|$)'){
            $role = $Matches[1]
        }elseif($cmd -match '(?:^|\s)-jar\s+(?:"(?:[^"]*[\\/])?|(?:\S*[\\/])?)(velocity|paper)(?:-[^\\/"\s]+)?\.jar"?(?:\s|$)'){
            $role = $Matches[1]
        }elseif($cmd -match '(?:^|\s)(?:com\.velocitypowered\.proxy\.Velocity|io\.papermc\.paperclip\.Main)(?:\s|$)'){
            $role = 'Velocity/Paper'
        }
        if($role){$active += "$role (PID $($proc.ProcessId))"}
    }
    foreach($port in @($Listeners | Sort-Object -Unique)){
        if($port -in 25565,25566,25567){$active += "TCP $port"}
    }
    if($active.Count){
        throw ("Configuration suspendue : "+($active -join ', ')+". Tape end dans Velocity et stop dans chaque console Paper ouverte. Attends leur fermeture puis recommence.")
    }
}
$javaProcesses = @(Get-CimInstance -ClassName Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction Stop)
$tcpPorts = @([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() | ForEach-Object { $_.Port })
Assert-LarryStopped -Processes $javaProcesses -Listeners $tcpPorts
$geyser=Join-Path $root 'Velocity/plugins/Geyser-Velocity/config.yml'
$flood=Join-Path $root 'Velocity/plugins/floodgate/config.yml'
$key=Join-Path $root 'Velocity/plugins/floodgate/key.pem'
foreach($path in @($geyser,$flood,$key)){
    if(!(Test-Path -LiteralPath $path -PathType Leaf)){throw "Fichier manquant : $path. Lance Velocity une fois, puis arrete-le."}
}
# Edit existing scalar settings only. Do not replace the whole YAML file, prefixes,
# Education sessions, NetherNet identity, player linking, UUID scheme or proxy key.
function Set-Scalar([string]$body,[string]$name,[string]$value){
    $regex=[regex]::new('(?m)^([ \t]*'+[regex]::Escape($name)+'[ \t]*:[ \t]*)[^\r\n]*')
    if($regex.Matches($body).Count -ne 1){throw "Reglage $name absent ou ambigu. Verifie la configuration generee."}
    return $regex.Replace($body,('$'+'{1}'+$value),1)
}
$utf8=[System.Text.UTF8Encoding]::new($false)
$g=[IO.File]::ReadAllText($geyser)
$f=[IO.File]::ReadAllText($flood)
$nextG=Set-Scalar $g 'auth-type' 'floodgate'
$nextF=Set-Scalar $f 'send-floodgate-data' 'true'
# New EduGeyser versions use only NetherNet; older generated configs may have a transport key.
if([regex]::IsMatch($nextG,'(?m)^[ \t]*transport[ \t]*:')){
    $nextG=Set-Scalar $nextG 'transport' 'nethernet'
}
$backup=Join-Path $root ('Sauvegardes/Edu-config-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
$targets=@()
foreach($server in @('Lobby','SMP')){
    $folder=Join-Path $root "$server/plugins"
    if(!(Test-Path -LiteralPath $folder -PathType Container)){throw "Backend absent : $folder"}
    $targets+= [pscustomobject]@{Server=$server;Path=(Join-Path $folder 'floodgate/key.pem')}
}
[IO.Directory]::CreateDirectory($backup)|Out-Null
Copy-Item -LiteralPath $geyser -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $flood -Destination (Join-Path $backup 'floodgate-config.yml')
foreach($target in $targets){
    if(Test-Path -LiteralPath $target.Path){Copy-Item -LiteralPath $target.Path -Destination (Join-Path $backup ($target.Server+'-key.pem'))}
}
function Write-Config([string]$path,[string]$body){
    $tmp=$path+'.larry-new'
    try{
        [IO.File]::WriteAllText($tmp,$body,$utf8)
        $previous=Join-Path $backup ('replace-'+[IO.Path]::GetFileName([IO.Path]::GetDirectoryName($path))+'-config.yml')
        [IO.File]::Replace($tmp,$path,$previous)
    }finally{if(Test-Path -LiteralPath $tmp){Remove-Item -LiteralPath $tmp -Force}}
}
try{
    if($g -cne $nextG){Write-Config $geyser $nextG}
    if($f -cne $nextF){Write-Config $flood $nextF}
    $hash=(Get-FileHash -LiteralPath $key -Algorithm SHA256).Hash
    foreach($target in $targets){
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target.Path))|Out-Null
        if(!(Test-Path -LiteralPath $target.Path) -or (Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $hash){
            Copy-Item -LiteralPath $key -Destination $target.Path -Force
        }
        if((Get-FileHash -LiteralPath $target.Path -Algorithm SHA256).Hash -ne $hash){throw "Cle non conforme : $($target.Server)"}
    }
}catch{
    Write-Warning "Configuration interrompue. Sauvegarde des fichiers precedents : $backup. Ne demarre pas le reseau avant verification."
    throw
}
Write-Host "EduFloodgate configure sur Velocity, Lobby et SMP. Cle du proxy inchangee."
Write-Host "Sauvegarde : $backup"
Write-Host "Demarre Lobby, SMP, puis Velocity. Bedrock : port 19132 TCP et UDP."
Write-Host "Education : utilise l'identifiant de connexion affiche par EduGeyser. Teste avec geyser connectiontest dans la console Velocity."
