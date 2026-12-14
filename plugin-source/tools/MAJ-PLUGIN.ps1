param([Parameter(Mandatory=$true)][string]$ReseauExistant)
$ErrorActionPreference = 'Stop'
$oldRoot = (Resolve-Path -LiteralPath $ReseauExistant).Path
$newRoot = (Resolve-Path -LiteralPath $PSScriptRoot).Path
$oldRoot = [IO.Path]::GetFullPath($oldRoot).TrimEnd([char]92,[char]47)
$newRoot = [IO.Path]::GetFullPath($newRoot).TrimEnd([char]92,[char]47)
$sep=[IO.Path]::DirectorySeparatorChar
if ($oldRoot -eq $newRoot -or $newRoot.StartsWith($oldRoot+$sep,[StringComparison]::OrdinalIgnoreCase) -or $oldRoot.StartsWith($newRoot+$sep,[StringComparison]::OrdinalIgnoreCase)) { throw 'Extraire le nouveau ZIP dans un dossier distinct, hors du reseau existant.' }
if ((Get-Item -LiteralPath $oldRoot -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Racine du reseau liee: sauvegarde refusee.' }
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
# Full offline snapshot: all root files, worlds, plugins, proxy, configs, logs and keys.
# Only the previous full backups directory is excluded to prevent recursive copies.
$backupRoot=Join-Path $oldRoot 'Sauvegardes'
if (Test-Path -LiteralPath $backupRoot) {
    if ((Get-Item -LiteralPath $backupRoot -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Dossier Sauvegardes lie: sauvegarde refusee.' }
}
$files=New-Object 'System.Collections.Generic.List[System.IO.FileInfo]'
$dirs=New-Object 'System.Collections.Generic.List[string]'
function Collect-Network([string]$folder) {
    foreach ($item in Get-ChildItem -LiteralPath $folder -Force) {
        if ($item.FullName -eq $backupRoot) { continue }
        if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Lien detecte, sauvegarde complete impossible: $($item.FullName)" }
        if ($item.PSIsContainer) {
            $dirs.Add($item.FullName)
            Collect-Network $item.FullName
        } else { $files.Add($item) }
    }
}
Collect-Network $oldRoot
$bytes=0L
foreach ($file in $files) { $bytes+=$file.Length }
$driveRoot=[IO.Path]::GetPathRoot($oldRoot)
if ($driveRoot -match '^[A-Za-z]:\\$') {
    $drive=[IO.DriveInfo]::new($driveRoot)
    if ($drive.AvailableFreeSpace -lt ($bytes+64MB)) { throw "Espace libre insuffisant pour sauvegarder tout le reseau ($bytes octets requis, plus marge)." }
}
$backup=Join-Path $backupRoot ("Reseau-"+(Get-Date -Format 'yyyyMMdd-HHmmss')+"-"+[guid]::NewGuid().ToString('N'))
$staging=$backup+'.incomplete'
$copyRoot=Join-Path $staging 'Reseau'
[IO.Directory]::CreateDirectory($copyRoot)|Out-Null
$hashes=@{}
$manifest=New-Object 'System.Collections.Generic.List[object]'
try {
    foreach ($dir in $dirs) {
        $relative=$dir.Substring($oldRoot.Length+1)
        [IO.Directory]::CreateDirectory((Join-Path $copyRoot $relative))|Out-Null
    }
    foreach ($file in $files) {
        $relative=$file.FullName.Substring($oldRoot.Length+1)
        $copy=Join-Path $copyRoot $relative
        $hash=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash
        Copy-Item -LiteralPath $file.FullName -Destination $copy -Force
        if ((Get-FileHash -LiteralPath $copy -Algorithm SHA256).Hash -ne $hash) { throw "Sauvegarde non verifiee: $relative" }
        $hashes[$file.FullName]=$hash
        $manifest.Add([pscustomobject]@{Path=$relative;Bytes=$file.Length;SHA256=$hash})
    }
    $manifest | Export-Csv -LiteralPath (Join-Path $staging 'SHA256.csv') -NoTypeInformation -Encoding UTF8
    # Recheck every source before accepting the snapshot.
    foreach ($file in $hashes.Keys) {
        if (!(Test-Path -LiteralPath $file -PathType Leaf) -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $hashes[$file]) { throw "Fichier modifie pendant la copie: $file" }
    }
    Move-Item -LiteralPath $staging -Destination $backup
} catch {
    Write-Warning "Sauvegarde incomplete: $staging. Aucun JAR remplace."
    throw
}
Write-Host "Sauvegarde integrale verifiee: $backup ($($files.Count) fichiers)."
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
        [IO.File]::Replace("$jar.new",$jar,(Join-Path $backup "ancien-$server.jar"))
        $changed+= $server
    }
    $replaced=@($targets|ForEach-Object { [IO.Path]::GetFullPath((Join-Path $oldRoot "$_/plugins/LarpersCoin.jar")) })
    foreach ($file in $hashes.Keys) {
        if ($replaced -contains $file) { continue }
        if (!(Test-Path -LiteralPath $file -PathType Leaf) -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $hashes[$file]) { throw "Donnee modifiee pendant la mise a jour: $file" }
    }
} catch {
    foreach ($server in $changed) {
        $jar="$oldRoot/$server/plugins/LarpersCoin.jar"
        Copy-Item -LiteralPath "$backup/Reseau/$server/plugins/LarpersCoin.jar" -Destination "$jar.rollback" -Force
        [IO.File]::Replace("$jar.rollback",$jar,(Join-Path $backup "echec-$server.jar"))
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
