$ErrorActionPreference = 'Stop'
$failed = $false
$java = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'")
foreach ($group in @('BedrockProxy Velocity','Lobby SMP')) {
    $waiting = @()
    foreach ($name in $group.Split(' ')) {
        $targets = @($java | Where-Object { $_.CommandLine -match "(?:^|\s)-Dlarpers\.server=$name(?:\s|$)" })
        if ($targets.Count -eq 0) { Write-Host "$name deja arrete ou lance sans le marqueur Larry."; continue }
        if ($targets.Count -gt 1) { Write-Warning "Plusieurs instances de $name. Arret manuel requis."; $failed=$true; continue }
        $number = $targets[0].ProcessId
        $folder = Join-Path $PSScriptRoot $name
        $file = Join-Path $folder ".larry-stop-$number"
        Write-Host "Arret propre de $name ($number)..."
        [IO.File]::WriteAllText($file,'stop')
        $waiting += [pscustomobject]@{Id=$number;Name=$name;File=$file}
    }
    foreach ($job in $waiting) {
        $process = Get-Process -Id $job.Id -ErrorAction SilentlyContinue
        if ($process -and !$process.WaitForExit(120000)) {
            Write-Warning "Arret non confirme pour $($job.Name). Aucun arret force."
            $failed=$true
        }
        if (Test-Path -LiteralPath $job.File) { Remove-Item -LiteralPath $job.File -Force }
    }
}
if ($failed) { exit 1 }
