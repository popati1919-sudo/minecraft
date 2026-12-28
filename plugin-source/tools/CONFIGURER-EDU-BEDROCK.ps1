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
        if($port -in 25564,25565,25566,25567){$active += "TCP $port"}
    }
    if($active.Count){
        throw ("Configuration suspendue : "+($active -join ', ')+". Tape end dans Velocity et stop dans chaque console Paper ouverte. Attends leur fermeture puis recommence.")
    }
}
$javaProcesses = @(Get-CimInstance -ClassName Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction Stop)
$tcpPorts = @([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() | ForEach-Object { $_.Port })
Assert-LarryStopped -Processes $javaProcesses -Listeners $tcpPorts
$eduGeyser=Join-Path $root 'Velocity/plugins/Geyser-Velocity/config.yml'
$eduFlood=Join-Path $root 'Velocity/plugins/floodgate/config.yml'
$key=Join-Path $root 'Velocity/plugins/floodgate/key.pem'
$geyser=Join-Path $root 'Bedrock-Velocity/plugins/Geyser-Velocity/config.yml'
$flood=Join-Path $root 'Bedrock-Velocity/plugins/floodgate/config.yml'
$bedrockKey=Join-Path $root 'Bedrock-Velocity/plugins/floodgate/key.pem'
foreach($path in @($eduGeyser,$eduFlood,$key,$geyser,$flood,$bedrockKey)){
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
$eg=[IO.File]::ReadAllText($eduGeyser)
$ef=[IO.File]::ReadAllText($eduFlood)
$g=[IO.File]::ReadAllText($geyser)
$f=[IO.File]::ReadAllText($flood)
function Set-BedrockPort([string]$body,[string]$port){
    # Parse only the bedrock YAML block; tolerate comments, blank lines and CRLF/LF.
    $lines=[System.Collections.Generic.List[string]]::new()
    foreach($line in ($body -split '\r?\n')){$lines.Add($line)}
    $section=-1
    $sectionIndent=-1
    for($i=0;$i -lt $lines.Count;$i++){
        if($lines[$i] -match '^([ \t]*)bedrock[ \t]*:[ \t]*(?:#.*)?
$nextEG=Set-Scalar $eg 'auth-type' 'floodgate'
$nextEG=Set-BedrockPort $nextEG '19133'
if([regex]::IsMatch($nextEG,'(?m)^[ \t]*transport[ \t]*:')){$nextEG=Set-Scalar $nextEG 'transport' 'nethernet'}
$nextEF=Set-Scalar $ef 'send-floodgate-data' 'true'
$nextG=Set-Scalar $g 'auth-type' 'floodgate'
$nextG=Set-BedrockPort $nextG '19132'
$nextF=Set-Scalar $f 'send-floodgate-data' 'true'
$backup=Join-Path $root ('Sauvegardes/Edu-config-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
$targets=@()
foreach($server in @('Lobby','SMP')){
    $folder=Join-Path $root "$server/plugins"
    if(!(Test-Path -LiteralPath $folder -PathType Container)){throw "Backend absent : $folder"}
    $targets+= [pscustomobject]@{Server=$server;Path=(Join-Path $folder 'floodgate/key.pem')}
}
[IO.Directory]::CreateDirectory($backup)|Out-Null
Copy-Item -LiteralPath $eduGeyser -Destination (Join-Path $backup 'edu-geyser-config.yml')
Copy-Item -LiteralPath $eduFlood -Destination (Join-Path $backup 'edu-floodgate-config.yml')
Copy-Item -LiteralPath $geyser -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $flood -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $key -Destination (Join-Path $backup 'education-floodgate-key.pem')
Copy-Item -LiteralPath $bedrockKey -Destination (Join-Path $backup 'bedrock-floodgate-key.pem')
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
    if($eg -cne $nextEG){Write-Config $eduGeyser $nextEG}
    if($ef -cne $nextEF){Write-Config $eduFlood $nextEF}
    if($g -cne $nextG){Write-Config $geyser $nextG}
    if($f -cne $nextF){Write-Config $flood $nextF}
    $hash=(Get-FileHash -LiteralPath $key -Algorithm SHA256).Hash
    Copy-Item -LiteralPath $key -Destination $bedrockKey -Force
    if((Get-FileHash -LiteralPath $bedrockKey -Algorithm SHA256).Hash -ne $hash){throw "Cle Floodgate non conforme sur Bedrock-Velocity"}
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
Write-Host "Geyser/Floodgate officiels configures sur Bedrock-Velocity (19132)."
Write-Host "Sauvegarde : $backup"
Write-Host "EduGeyser/EduFloodgate conserves sur Velocity Education (19133). Cle Floodgate partagee avec les backends."
Write-Host "Education : utilise l'identifiant de connexion affiche par EduGeyser. Teste avec geyser connectiontest dans la console Velocity."
){
            if($section -ne -1){throw "Section bedrock absente ou ambigue dans une configuration Geyser."}
            $section=$i
            $sectionIndent=$Matches[1].Length
        }
    }
    if($section -eq -1){throw "Section bedrock introuvable dans une configuration Geyser."}
    $ports=@()
    for($i=$section+1;$i -lt $lines.Count;$i++){
        $line=$lines[$i]
        if($line -match '^([ \t]*)(\S.*)
$nextEG=Set-Scalar $eg 'auth-type' 'floodgate'
$nextEG=Set-BedrockPort $nextEG '19133'
if([regex]::IsMatch($nextEG,'(?m)^[ \t]*transport[ \t]*:')){$nextEG=Set-Scalar $nextEG 'transport' 'nethernet'}
$nextEF=Set-Scalar $ef 'send-floodgate-data' 'true'
$nextG=Set-Scalar $g 'auth-type' 'floodgate'
$nextG=Set-BedrockPort $nextG '19132'
$nextF=Set-Scalar $f 'send-floodgate-data' 'true'
$backup=Join-Path $root ('Sauvegardes/Edu-config-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
$targets=@()
foreach($server in @('Lobby','SMP')){
    $folder=Join-Path $root "$server/plugins"
    if(!(Test-Path -LiteralPath $folder -PathType Container)){throw "Backend absent : $folder"}
    $targets+= [pscustomobject]@{Server=$server;Path=(Join-Path $folder 'floodgate/key.pem')}
}
[IO.Directory]::CreateDirectory($backup)|Out-Null
Copy-Item -LiteralPath $eduGeyser -Destination (Join-Path $backup 'edu-geyser-config.yml')
Copy-Item -LiteralPath $eduFlood -Destination (Join-Path $backup 'edu-floodgate-config.yml')
Copy-Item -LiteralPath $geyser -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $flood -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $key -Destination (Join-Path $backup 'education-floodgate-key.pem')
Copy-Item -LiteralPath $bedrockKey -Destination (Join-Path $backup 'bedrock-floodgate-key.pem')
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
    if($eg -cne $nextEG){Write-Config $eduGeyser $nextEG}
    if($ef -cne $nextEF){Write-Config $eduFlood $nextEF}
    if($g -cne $nextG){Write-Config $geyser $nextG}
    if($f -cne $nextF){Write-Config $flood $nextF}
    $hash=(Get-FileHash -LiteralPath $key -Algorithm SHA256).Hash
    Copy-Item -LiteralPath $key -Destination $bedrockKey -Force
    if((Get-FileHash -LiteralPath $bedrockKey -Algorithm SHA256).Hash -ne $hash){throw "Cle Floodgate non conforme sur Bedrock-Velocity"}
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
Write-Host "Geyser/Floodgate officiels configures sur Bedrock-Velocity (19132)."
Write-Host "Sauvegarde : $backup"
Write-Host "EduGeyser/EduFloodgate conserves sur Velocity Education (19133). Cle Floodgate partagee avec les backends."
Write-Host "Education : utilise l'identifiant de connexion affiche par EduGeyser. Teste avec geyser connectiontest dans la console Velocity."
 -and $Matches[1].Length -le $sectionIndent){break}
        if($line -match '^([ \t]+)port[ \t]*:[ \t]*(.*)
$nextEG=Set-Scalar $eg 'auth-type' 'floodgate'
$nextEG=Set-BedrockPort $nextEG '19133'
if([regex]::IsMatch($nextEG,'(?m)^[ \t]*transport[ \t]*:')){$nextEG=Set-Scalar $nextEG 'transport' 'nethernet'}
$nextEF=Set-Scalar $ef 'send-floodgate-data' 'true'
$nextG=Set-Scalar $g 'auth-type' 'floodgate'
$nextG=Set-BedrockPort $nextG '19132'
$nextF=Set-Scalar $f 'send-floodgate-data' 'true'
$backup=Join-Path $root ('Sauvegardes/Edu-config-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
$targets=@()
foreach($server in @('Lobby','SMP')){
    $folder=Join-Path $root "$server/plugins"
    if(!(Test-Path -LiteralPath $folder -PathType Container)){throw "Backend absent : $folder"}
    $targets+= [pscustomobject]@{Server=$server;Path=(Join-Path $folder 'floodgate/key.pem')}
}
[IO.Directory]::CreateDirectory($backup)|Out-Null
Copy-Item -LiteralPath $eduGeyser -Destination (Join-Path $backup 'edu-geyser-config.yml')
Copy-Item -LiteralPath $eduFlood -Destination (Join-Path $backup 'edu-floodgate-config.yml')
Copy-Item -LiteralPath $geyser -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $flood -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $key -Destination (Join-Path $backup 'education-floodgate-key.pem')
Copy-Item -LiteralPath $bedrockKey -Destination (Join-Path $backup 'bedrock-floodgate-key.pem')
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
    if($eg -cne $nextEG){Write-Config $eduGeyser $nextEG}
    if($ef -cne $nextEF){Write-Config $eduFlood $nextEF}
    if($g -cne $nextG){Write-Config $geyser $nextG}
    if($f -cne $nextF){Write-Config $flood $nextF}
    $hash=(Get-FileHash -LiteralPath $key -Algorithm SHA256).Hash
    Copy-Item -LiteralPath $key -Destination $bedrockKey -Force
    if((Get-FileHash -LiteralPath $bedrockKey -Algorithm SHA256).Hash -ne $hash){throw "Cle Floodgate non conforme sur Bedrock-Velocity"}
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
Write-Host "Geyser/Floodgate officiels configures sur Bedrock-Velocity (19132)."
Write-Host "Sauvegarde : $backup"
Write-Host "EduGeyser/EduFloodgate conserves sur Velocity Education (19133). Cle Floodgate partagee avec les backends."
Write-Host "Education : utilise l'identifiant de connexion affiche par EduGeyser. Teste avec geyser connectiontest dans la console Velocity."
){$ports+= $i}
    }
    if($ports.Count -ne 1){throw "bedrock.port absent ou ambigu dans la section bedrock de Geyser."}
    $idx=$ports[0]
    $lines[$idx]=[regex]::Replace($lines[$idx],'(^[ \t]+port[ \t]*:[ \t]*).*',('
$nextEG=Set-Scalar $eg 'auth-type' 'floodgate'
$nextEG=Set-BedrockPort $nextEG '19133'
if([regex]::IsMatch($nextEG,'(?m)^[ \t]*transport[ \t]*:')){$nextEG=Set-Scalar $nextEG 'transport' 'nethernet'}
$nextEF=Set-Scalar $ef 'send-floodgate-data' 'true'
$nextG=Set-Scalar $g 'auth-type' 'floodgate'
$nextG=Set-BedrockPort $nextG '19132'
$nextF=Set-Scalar $f 'send-floodgate-data' 'true'
$backup=Join-Path $root ('Sauvegardes/Edu-config-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
$targets=@()
foreach($server in @('Lobby','SMP')){
    $folder=Join-Path $root "$server/plugins"
    if(!(Test-Path -LiteralPath $folder -PathType Container)){throw "Backend absent : $folder"}
    $targets+= [pscustomobject]@{Server=$server;Path=(Join-Path $folder 'floodgate/key.pem')}
}
[IO.Directory]::CreateDirectory($backup)|Out-Null
Copy-Item -LiteralPath $eduGeyser -Destination (Join-Path $backup 'edu-geyser-config.yml')
Copy-Item -LiteralPath $eduFlood -Destination (Join-Path $backup 'edu-floodgate-config.yml')
Copy-Item -LiteralPath $geyser -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $flood -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $key -Destination (Join-Path $backup 'education-floodgate-key.pem')
Copy-Item -LiteralPath $bedrockKey -Destination (Join-Path $backup 'bedrock-floodgate-key.pem')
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
    if($eg -cne $nextEG){Write-Config $eduGeyser $nextEG}
    if($ef -cne $nextEF){Write-Config $eduFlood $nextEF}
    if($g -cne $nextG){Write-Config $geyser $nextG}
    if($f -cne $nextF){Write-Config $flood $nextF}
    $hash=(Get-FileHash -LiteralPath $key -Algorithm SHA256).Hash
    Copy-Item -LiteralPath $key -Destination $bedrockKey -Force
    if((Get-FileHash -LiteralPath $bedrockKey -Algorithm SHA256).Hash -ne $hash){throw "Cle Floodgate non conforme sur Bedrock-Velocity"}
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
Write-Host "Geyser/Floodgate officiels configures sur Bedrock-Velocity (19132)."
Write-Host "Sauvegarde : $backup"
Write-Host "EduGeyser/EduFloodgate conserves sur Velocity Education (19133). Cle Floodgate partagee avec les backends."
Write-Host "Education : utilise l'identifiant de connexion affiche par EduGeyser. Teste avec geyser connectiontest dans la console Velocity."
+'{1}'+$port))
    return ($lines -join [Environment]::NewLine)
}
$nextEG=Set-Scalar $eg 'auth-type' 'floodgate'
$nextEG=Set-BedrockPort $nextEG '19133'
if([regex]::IsMatch($nextEG,'(?m)^[ \t]*transport[ \t]*:')){$nextEG=Set-Scalar $nextEG 'transport' 'nethernet'}
$nextEF=Set-Scalar $ef 'send-floodgate-data' 'true'
$nextG=Set-Scalar $g 'auth-type' 'floodgate'
$nextG=Set-BedrockPort $nextG '19132'
$nextF=Set-Scalar $f 'send-floodgate-data' 'true'
$backup=Join-Path $root ('Sauvegardes/Edu-config-'+(Get-Date -Format 'yyyyMMdd-HHmmss')+'-'+[guid]::NewGuid().ToString('N'))
$targets=@()
foreach($server in @('Lobby','SMP')){
    $folder=Join-Path $root "$server/plugins"
    if(!(Test-Path -LiteralPath $folder -PathType Container)){throw "Backend absent : $folder"}
    $targets+= [pscustomobject]@{Server=$server;Path=(Join-Path $folder 'floodgate/key.pem')}
}
[IO.Directory]::CreateDirectory($backup)|Out-Null
Copy-Item -LiteralPath $eduGeyser -Destination (Join-Path $backup 'edu-geyser-config.yml')
Copy-Item -LiteralPath $eduFlood -Destination (Join-Path $backup 'edu-floodgate-config.yml')
Copy-Item -LiteralPath $geyser -Destination (Join-Path $backup 'geyser-config.yml')
Copy-Item -LiteralPath $flood -Destination (Join-Path $backup 'floodgate-config.yml')
Copy-Item -LiteralPath $key -Destination (Join-Path $backup 'education-floodgate-key.pem')
Copy-Item -LiteralPath $bedrockKey -Destination (Join-Path $backup 'bedrock-floodgate-key.pem')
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
    if($eg -cne $nextEG){Write-Config $eduGeyser $nextEG}
    if($ef -cne $nextEF){Write-Config $eduFlood $nextEF}
    if($g -cne $nextG){Write-Config $geyser $nextG}
    if($f -cne $nextF){Write-Config $flood $nextF}
    $hash=(Get-FileHash -LiteralPath $key -Algorithm SHA256).Hash
    Copy-Item -LiteralPath $key -Destination $bedrockKey -Force
    if((Get-FileHash -LiteralPath $bedrockKey -Algorithm SHA256).Hash -ne $hash){throw "Cle Floodgate non conforme sur Bedrock-Velocity"}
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
Write-Host "Geyser/Floodgate officiels configures sur Bedrock-Velocity (19132)."
Write-Host "Sauvegarde : $backup"
Write-Host "EduGeyser/EduFloodgate conserves sur Velocity Education (19133). Cle Floodgate partagee avec les backends."
Write-Host "Education : utilise l'identifiant de connexion affiche par EduGeyser. Teste avec geyser connectiontest dans la console Velocity."
