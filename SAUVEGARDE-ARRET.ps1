# Sauvegarde cohérente hors ligne du réseau Larry SMP (Windows).
# Arrêter Velocity, Lobby et SMP avec stop avant utilisation.
param(
    [Parameter(Mandatory=$true)][string]$ServerRoot,
    [Parameter(Mandatory=$true)][string]$BackupRoot
)
$ErrorActionPreference = 'Stop'
$source = (Resolve-Path -LiteralPath $ServerRoot).Path.TrimEnd('\')
$destination = [IO.Path]::GetFullPath($BackupRoot).TrimEnd('\')
if ($source -eq $destination -or $destination.StartsWith($source + '\', [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Le dossier de sauvegarde doit être extérieur au réseau.'
}
# Politique conservatrice : ne pas copier si une JVM tourne, même sans rapport.
if (Get-Process -Name java,javaw -ErrorAction SilentlyContinue) {
    throw 'Arrêter toutes les JVM avant la sauvegarde. Ne pas utiliser kill.'
}
foreach ($component in @('Velocity','Lobby','SMP')) {
    if (!(Test-Path -LiteralPath (Join-Path $source $component) -PathType Container)) {
        throw "Composant réseau manquant : $component"
    }
}
New-Item -ItemType Directory -Path $destination -Force | Out-Null
$id = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8)
$staging = Join-Path $destination ('.partial-' + $id)
$final = Join-Path $destination ('LarrySMP-' + $id)
New-Item -ItemType Directory -Path $staging | Out-Null
try {
    & robocopy $source $staging /E /COPY:DAT /DCOPY:DAT /R:1 /W:1 /XJ /SL /NP
    if ($LASTEXITCODE -ge 8) { throw "Robocopy erreur $LASTEXITCODE" }
    if (Get-Process -Name java,javaw -ErrorAction SilentlyContinue) {
        throw 'Une JVM a redémarré pendant la copie : sauvegarde non validée.'
    }
    $manifest = @(Get-ChildItem -LiteralPath $staging -File -Recurse -Force | ForEach-Object {
        [PSCustomObject]@{
            Path = $_.FullName.Substring($staging.Length + 1)
            SHA256 = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash
            Bytes = $_.Length
        }
    })
    $manifest | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath (Join-Path $staging 'BACKUP-MANIFEST.json') -Encoding UTF8
    Move-Item -LiteralPath $staging -Destination $final
    Write-Host "Sauvegarde terminée : $final"
    Write-Host 'Contient des secrets et mots de passe hachés : conserver sur un disque privé.'
} catch {
    Write-Warning "Sauvegarde incomplète, conservée dans $staging"
    throw
}
