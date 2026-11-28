$ErrorActionPreference = "Stop"
$origin = "http://127.0.0.1:8765"
$cloudflared = Join-Path $PSScriptRoot "cloudflared.exe"
try {
    Invoke-WebRequest -UseBasicParsing -Uri $origin -TimeoutSec 5 | Out-Null
} catch {
    if (!$_.Exception.Response) { throw "Dashboard local inaccessible. Demarre le SMP puis ouvre $origin." }
}
if (!(Test-Path -LiteralPath $cloudflared)) {
    $download = [IO.Path]::GetTempFileName()
    try {
        Invoke-WebRequest -UseBasicParsing "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe" -OutFile $download
        Move-Item -LiteralPath $download -Destination $cloudflared -Force
    } finally { Remove-Item -LiteralPath $download -ErrorAction SilentlyContinue }
}
$secureWebhook = Read-Host "Webhook Discord (optionnel, Entree pour continuer)" -AsSecureString
$log = [IO.Path]::GetTempFileName()
$proc = $null
try {
    $proc = Start-Process -FilePath $cloudflared -ArgumentList @("tunnel","--url",$origin) -RedirectStandardError $log -NoNewWindow -PassThru
    $deadline = (Get-Date).AddSeconds(90)
    do {
        Start-Sleep -Milliseconds 500
        $output = [string](Get-Content -LiteralPath $log -Raw)
        $link = [regex]::Match($output,'https://[a-z0-9-]+\.trycloudflare\.com\b')
        if ($proc.HasExited) { throw "cloudflared s'est arrete. $output" }
    } until ($link.Success -or (Get-Date) -ge $deadline)
    if (!$link.Success) { throw "Adresse temporaire introuvable. $output" }
    Write-Host "Adresse du dashboard : $($link.Value)" -ForegroundColor Cyan
    if ($secureWebhook.Length -gt 0) {
        $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureWebhook)
        try {
            $webhook = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)
            if ($webhook -notmatch '^https://discord\.com/api/webhooks/\d+/[A-Za-z0-9_-]+$') { throw "Webhook invalide" }
            $payload = @{content="Dashboard Larry SMP : $($link.Value)"; allowed_mentions=@{parse=@()}} | ConvertTo-Json -Depth 4
            Invoke-RestMethod -Method Post -Uri ($webhook+"?wait=true") -ContentType "application/json" -Body $payload -TimeoutSec 10 | Out-Null
            Write-Host "Lien envoye sur Discord."
        } catch { Write-Warning "Notification Discord echouee. Le lien est disponible ci-dessus." }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr); $webhook=$null }
    }
    Write-Host "Laisse cette fenetre ouverte. Ctrl+C pour arreter le tunnel."
    while (!$proc.HasExited) { Start-Sleep -Seconds 1 }
} finally {
    if ($proc -and !$proc.HasExited) { $proc.Kill(); $proc.WaitForExit() }
    Remove-Item -LiteralPath $log -ErrorAction SilentlyContinue
}
