# Hourly offline backup scheduler. Never kills or stops a running server.
param(
 [Parameter(Mandatory=$true)][string]$ServerRoot,
 [Parameter(Mandatory=$true)][string]$BackupRoot
)
$ErrorActionPreference='Stop'
$source=(Resolve-Path -LiteralPath $ServerRoot).Path
$dest=[IO.Path]::GetFullPath($BackupRoot)
$script=Join-Path $PSScriptRoot 'SAUVEGARDE-ARRET.ps1'
if (!(Test-Path -LiteralPath $script -PathType Leaf)) { throw 'Script de sauvegarde absent' }
if ($source.Contains('"') -or $dest.Contains('"') -or $script.Contains('"')) { throw 'Chemin invalide' }
if ($source.TrimEnd('\') -eq $dest.TrimEnd('\') -or $dest.StartsWith($source.TrimEnd('\')+'\',[StringComparison]::OrdinalIgnoreCase)) { throw 'Sauvegarde hors du réseau obligatoire' }
$action=New-ScheduledTaskAction -Execute 'powershell.exe' -Argument ('-NoProfile -NonInteractive -File "'+$script+'" -ServerRoot "'+$source+'" -BackupRoot "'+$dest+'"')
$trigger=New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) -RepetitionInterval (New-TimeSpan -Hours 1)
$settings=New-ScheduledTaskSettingsSet -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Hours 2)
Register-ScheduledTask -TaskName 'LarrySMP-Backup-Hourly-Offline' -Action $action -Trigger $trigger -Settings $settings -Description 'Sauvegarde hors ligne uniquement; échoue si une JVM tourne.' -User ([System.Security.Principal.WindowsIdentity]::GetCurrent().Name) -RunLevel Limited -Force
Write-Host 'Tâche horaire installée. Elle ne sauvegarde que si toutes les JVM sont arrêtées. Vérifier le résultat dans le Planificateur de tâches.'
