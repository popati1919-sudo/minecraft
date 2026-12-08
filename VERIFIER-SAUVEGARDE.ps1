param([Parameter(Mandatory=$true)][string]$BackupPath)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath $BackupPath).Path.TrimEnd('\')
$manifest = @(Get-Content -LiteralPath (Join-Path $root 'BACKUP-MANIFEST.json') -Raw | ConvertFrom-Json)
if (!$manifest.Count) { throw 'Manifeste vide' }
$seen = @{}
foreach ($entry in $manifest) {
    $path = [IO.Path]::GetFullPath((Join-Path $root $entry.Path))
    if (!$path.StartsWith($root + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Chemin invalide' }
    if ($seen.ContainsKey($path)) { throw 'Entrée dupliquée' }
    $seen[$path] = $true
    $item = Get-Item -LiteralPath $path
    if ($item.PSIsContainer -or $item.Length -ne $entry.Bytes -or (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $entry.SHA256) { throw "Fichier invalide : $path" }
}
$extra = @(Get-ChildItem -LiteralPath $root -File -Recurse -Force | Where-Object { $_.FullName -ne (Join-Path $root 'BACKUP-MANIFEST.json') -and !$seen.ContainsKey($_.FullName) })
if ($extra.Count) { throw 'Fichiers hors manifeste détectés' }
Write-Host "Intégrité vérifiée : $($manifest.Count) fichiers. Tester le démarrage sur une copie isolée."
