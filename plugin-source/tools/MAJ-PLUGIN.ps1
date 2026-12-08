param([Parameter(Mandatory=$true)][string]$ReseauExistant)
$ErrorActionPreference = 'Stop'
$oldRoot = (Resolve-Path -LiteralPath $ReseauExistant).Path
if ($oldRoot -eq $PSScriptRoot) { throw 'Extraire le nouveau ZIP dans un dossier distinct du reseau existant.' }
$targets = @('Lobby','SMP')

# Offline migration, strictly limited to the authentication server.
if (Get-Process -Name java,javaw -ErrorAction SilentlyContinue) { throw 'Arrete toutes les JVM avant la migration du lobby.' }
$lobbyDir = Join-Path $oldRoot 'Lobby'
$properties = Join-Path $lobbyDir 'server.properties'
$bukkit = Join-Path $lobbyDir 'bukkit.yml'
$config = Join-Path $lobbyDir 'plugins/LarpersCoin/config.yml'
foreach ($file in @($properties,$bukkit,$config)) { if (!(Test-Path -LiteralPath $file -PathType Leaf)) { throw "Configuration requise absente: $file" } }
if ((Get-Item -LiteralPath $lobbyDir).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Lobby est un lien: migration refusee.' }
$props = [IO.File]::ReadAllText($properties)
if ($props -notmatch '(?m)^server-port=25566\s*
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}

Copy-Item -LiteralPath $properties -Destination "$backup/Lobby/server.properties"
Copy-Item -LiteralPath $bukkit -Destination "$backup/Lobby/bukkit.yml"
[IO.File]::WriteAllText($bukkit,$bk,$utf8)
[IO.File]::WriteAllText($properties,$props,$utf8)
foreach ($name in $legacy) {
    $dir=Join-Path $lobbyDir $name
    if (Test-Path -LiteralPath $dir) { Remove-Item -LiteralPath $dir -Recurse -Force -ErrorAction Stop; Write-Host "Ancien monde Lobby supprime: $name" }
}
Write-Host 'Lobby void actif au prochain demarrage. Comptes et monde SMP conserves.'

Write-Host "Mise a jour terminee. Sauvegarde: $backup"
 -or [IO.File]::ReadAllText($config) -notmatch '(?m)^\s+auth-only:\s*true\s*
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
) { throw 'Le dossier Lobby ne correspond pas au serveur d authentification attendu.' }
if ($props -notmatch '(?m)^level-name=(world|larry_auth_void)\s*
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
) { throw 'Nom de monde personnalise: migration automatique refusee.' }
$legacy = @('world','world_nether','world_the_end')
foreach ($name in $legacy) {
    $dir = Join-Path $lobbyDir $name
    if (!(Test-Path -LiteralPath $dir)) { continue }
    $item = Get-Item -LiteralPath $dir -Force
    if (!$item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw "Dossier monde invalide: $dir" }
    if (Get-ChildItem -LiteralPath $dir -Force -Recurse | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint } | Select-Object -First 1) { throw "Lien detecte dans $dir" }
    if (Test-Path -LiteralPath (Join-Path $dir 'session.lock')) {
        $lock = [IO.File]::Open((Join-Path $dir 'session.lock'),'Open','ReadWrite','None');$lock.Dispose()
    }
}
$bk = [IO.File]::ReadAllText($bukkit)
if ($bk -match '(?m)^  larry_auth_void:\s*
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
) { 
    if ($bk -notmatch '(?m)^  larry_auth_void:\s*\r?\n    generator:\s*LarpersCoin:empty\s*
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
) { throw 'Generateur void non confirme.' }
} elseif ($bk -match '(?m)^  world:\s*\r?\n    generator:\s*LarpersCoin:empty\s*
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
) {
    $bk = [regex]::Replace($bk,'(?m)^  world:(?=\s*\r?\n    generator:\s*LarpersCoin:empty\s*$)','  larry_auth_void:')
} else { throw 'Section worlds de bukkit.yml inconnue: migration refusee.' }
$nl=[Environment]::NewLine
if ($bk -match '(?m)^  allow-end:') { $bk=[regex]::Replace($bk,'(?m)^  allow-end:[^\r\n]*','  allow-end: false') }
elseif ($bk -match '(?m)^settings:[ \t]*\r?
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
) { $bk=[regex]::Replace($bk,'(?m)^settings:[ \t]*\r?
foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
,('settings:'+$nl+'  allow-end: false')) }
else { $bk='settings:'+$nl+'  allow-end: false'+$nl+$bk }
$props=[regex]::Replace($props,'(?m)^level-name=[^\r\n]*','level-name=larry_auth_void')
if ($props -match '(?m)^allow-nether=') { $props=[regex]::Replace($props,'(?m)^allow-nether=[^\r\n]*','allow-nether=false') }
else { $props += $nl+'allow-nether=false'+$nl }

foreach ($server in $targets) {
    $old = Join-Path $oldRoot $server
    foreach ($path in @("$old/plugins/LarpersCoin.jar","$old/plugins/LarpersCoin","$PSScriptRoot/$server/plugins/LarpersCoin.jar")) {
        if (!(Test-Path -LiteralPath $path)) { throw "Element requis absent: $path" }
    }
    if (Test-Path "$old/world/session.lock") {
        $lock = [System.IO.File]::Open("$old/world/session.lock",'Open','ReadWrite','None')
        $lock.Dispose()
    }
}
$backup = Join-Path $oldRoot ("Sauvegardes/Plugin-" + [guid]::NewGuid().ToString('N'))
# Conserver les options et les personnalisations des lanceurs existants.
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($launcher in @('START-NETWORK.bat','REDEMARRER-SERVEUR.ps1')) {
    $path = Join-Path $oldRoot $launcher
    if (!(Test-Path -LiteralPath $path)) { continue }
    $original = [IO.File]::ReadAllText($path)
    $updated = $original
    foreach ($server in $targets) {
        $heap = Join-Path "$oldRoot/$server" 'larry-heap.args'
        $pattern = "(-Dlarpers\.server=$server\s+)-Xms\d+[kKmMgG]?\s+(-Xmx\d+[kKmMgG]?)"
        $match = [regex]::Match($updated,$pattern)
        if (!(Test-Path -LiteralPath $heap)) {
            $setting = if ($match.Success) { $match.Groups[2].Value } else { [IO.File]::ReadAllText("$PSScriptRoot/$server/larry-heap.args").Trim() }
            [IO.File]::WriteAllText($heap,$setting,$utf8)
        }
        $updated = [regex]::Replace($updated,$pattern,'${1}-Xms512M @larry-heap.args')
    }
    if ($updated -ne $original) {
        [IO.Directory]::CreateDirectory($backup) | Out-Null
        Copy-Item -LiteralPath $path -Destination "$backup/$launcher"
        [IO.File]::WriteAllText($path,$updated,$utf8)
    }
}
foreach ($server in $targets) {
    $dest = New-Item -ItemType Directory -Path "$backup/$server" -Force
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin" -Destination $dest.FullName -Recurse
    Copy-Item -LiteralPath "$oldRoot/$server/plugins/LarpersCoin.jar" -Destination $dest.FullName
}
foreach ($server in $targets) {
    $jar = "$oldRoot/$server/plugins/LarpersCoin.jar"
    $tmp = "$jar.new"
    Copy-Item -LiteralPath "$PSScriptRoot/$server/plugins/LarpersCoin.jar" -Destination $tmp -Force
    [System.IO.File]::Replace($tmp,$jar,"$backup/$server/remplacement.jar")
}
Write-Host "Mise a jour terminee. Sauvegarde: $backup"
