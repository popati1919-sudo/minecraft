param([Parameter(Mandatory=$true)][string]$ReseauExistant)
$ErrorActionPreference = 'Stop'
$oldRoot = (Resolve-Path -LiteralPath $ReseauExistant).Path
$newRoot = (Resolve-Path -LiteralPath $PSScriptRoot).Path
if ($oldRoot -eq $newRoot) { throw 'Extraire le nouveau ZIP dans un dossier distinct.' }
if (Get-Process -Name java,javaw -ErrorAction SilentlyContinue) { throw 'Arrete proprement Lobby, SMP, Velocity et les autres processus Java avant la mise a jour.' }
$targets = @('Lobby','SMP')
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$newRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    $properties = Join-Path $old 'server.properties'
    if (!(Test-Path -LiteralPath $properties -PathType Leaf)) { throw "Configuration absente: $properties" }
    $port = if ($server -eq 'Lobby') { '25566' } else { '25567' }
    if ([IO.File]::ReadAllText($properties) -notmatch "(?m)^server-port=$port[ \t]*\r?$") { throw "Mauvais serveur: $old" }
    foreach ($folder in @($old,"$old/plugins","$old/plugins/LarpersCoin")) {
        if ((Get-Item -LiteralPath $folder -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Lien refuse: $folder" }
    }
    if (Get-ChildItem -LiteralPath "$old/plugins/LarpersCoin" -Recurse -Force | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint } | Select-Object -First 1) { throw "Lien dans les donnees: $old" }
    foreach ($world in Get-ChildItem -LiteralPath $old -Directory -Force) {
        $lockPath=Join-Path $world.FullName 'session.lock'
        if (Test-Path -LiteralPath $lockPath) {
            $lock=[IO.File]::Open($lockPath,'Open','ReadWrite','None'); $lock.Dispose()
        }
    }
}
$backup=Join-Path $oldRoot ("Sauvegardes/Plugin-"+(Get-Date -Format 'yyyyMMdd-HHmmss')+"-"+[guid]::NewGuid().ToString('N'))
$hashes=@{}
# Backup BOTH servers before replacing either JAR. Never overwrite configs, accounts or worlds.
foreach ($server in $targets) {
    $old=Join-Path $oldRoot $server
    $dest=New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$old/plugins/LarpersCoin" -Destination $dest.FullName -Recurse -Force
    Copy-Item -LiteralPath "$old/plugins/LarpersCoin.jar" -Destination $dest.FullName
    foreach ($file in Get-ChildItem -LiteralPath "$old/plugins/LarpersCoin" -File -Recurse -Force) {
        $relative=$file.FullName.Substring(("$old/plugins/LarpersCoin").Length).TrimStart([char]92,[char]47)
        $copy=Join-Path "$backup/$server/LarpersCoin" $relative
        $hash=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash
        if (!(Test-Path -LiteralPath $copy -PathType Leaf) -or (Get-FileHash -LiteralPath $copy -Algorithm SHA256).Hash -ne $hash) { throw "Sauvegarde non verifiee: $relative" }
        $hashes[$file.FullName]=$hash
    }
    if ((Get-FileHash -LiteralPath "$old/plugins/LarpersCoin.jar").Hash -ne (Get-FileHash -LiteralPath "$backup/$server/LarpersCoin.jar").Hash) { throw 'Sauvegarde JAR invalide.' }
}
# Stage and validate all replacements first.
$changed=@()
try {
    foreach ($server in $targets) {
        $jar="$oldRoot/$server/plugins/LarpersCoin.jar"
        $source="$newRoot/$server/plugins/LarpersCoin.jar"
        Copy-Item -LiteralPath $source -Destination "$jar.new" -Force
        if ((Get-FileHash -LiteralPath "$jar.new").Hash -ne (Get-FileHash -LiteralPath $source).Hash) { throw 'Copie JAR invalide.' }
    }
    foreach ($server in $targets) {
        $jar="$oldRoot/$server/plugins/LarpersCoin.jar"
        [IO.File]::Replace("$jar.new",$jar,"$backup/$server/remplacement.jar")
        $changed+= $server
    }
    foreach ($file in $hashes.Keys) {
        if (!(Test-Path -LiteralPath $file -PathType Leaf) -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $hashes[$file]) { throw "Donnee modifiee pendant la mise a jour: $file" }
    }
} catch {
    foreach ($server in $changed) {
        $jar="$oldRoot/$server/plugins/LarpersCoin.jar"
        Copy-Item -LiteralPath "$backup/$server/LarpersCoin.jar" -Destination "$jar.rollback" -Force
        [IO.File]::Replace("$jar.rollback",$jar,$null)
    }
    throw
} finally {
    foreach ($server in $targets) {
        $tmp="$oldRoot/$server/plugins/LarpersCoin.jar.new"
        if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Force }
    }
}
Write-Host "Mise a jour JAR uniquement terminee. Donnees verifiees, mondes et configurations intacts."
Write-Host "Sauvegarde locale: $backup"
