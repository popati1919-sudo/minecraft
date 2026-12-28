# Active EULA=true for every existing Minecraft server eula.txt below this folder.
# Compatible with Windows PowerShell 5.1.
[CmdletBinding()]
param(
    [string]$Root = $PSScriptRoot
)

$ErrorActionPreference = "Stop"
$Root = (Resolve-Path -LiteralPath $Root).Path

$files = Get-ChildItem -LiteralPath $Root -Filter "eula.txt" -File -Recurse |
    Where-Object { $_.FullName -notmatch '[\\/]\.git[\\/]' }

if (-not $files) {
    Write-Host "Aucun eula.txt trouvé sous : $Root" -ForegroundColor Yellow
    Write-Host "Démarre chaque serveur une première fois, puis relance ce script."
    exit 0
}

$changed = 0
foreach ($file in $files) {
    $lines = @(Get-Content -LiteralPath $file.FullName)
    $found = $false
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match '^\s*eula\s*=') {
            $lines[$i] = 'eula=true'
            $found = $true
        }
    }
    if (-not $found) {
        $lines += 'eula=true'
    }

    $text = ($lines -join [Environment]::NewLine) + [Environment]::NewLine
    $backup = $file.FullName + '.bak'
    Copy-Item -LiteralPath $file.FullName -Destination $backup -Force
    [System.IO.File]::WriteAllText($file.FullName, $text, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "EULA accepté : $($file.FullName)" -ForegroundColor Green
    $changed++
}

Write-Host ""
Write-Host "$changed fichier(s) EULA réglé(s) sur eula=true." -ForegroundColor Cyan
Write-Host "Sauvegardes créées avec l'extension .bak."
Write-Host "L'acceptation de la EULA doit être faite par le propriétaire du serveur.";
