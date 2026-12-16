# Puts new code live: takes a backup first, then rebuilds and restarts. Data stays.
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
$logs = Join-Path $root 'logs'
New-Item -ItemType Directory -Force -Path $logs | Out-Null
$status = Join-Path $logs 'prod-status.txt'
Set-Content $status ''
function S($m) { $line = "$(Get-Date -Format 'HH:mm:ss') $m"; Add-Content $status $line; Write-Host $line }

S 'backup before the update...'
try {
  & (Join-Path $PSScriptRoot 'backup.ps1') *> (Join-Path $logs 'prod-backup.log')
} catch {
  S "FAIL: backup failed, nothing was changed: $($_.Exception.Message)"; exit 1
}
S 'backup done'
Push-Location $root
try {
  & docker compose up -d --build *> (Join-Path $logs 'prod-build.log')
  if ($LASTEXITCODE -ne 0) { S 'FAIL: docker compose up, see logs\prod-build.log'; exit 1 }
  $since = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
  $up = $false
  for ($i = 0; $i -lt 60 -and -not $up; $i++) {
    Start-Sleep -Seconds 5
    $up = [bool]((docker compose logs --since $since backend 2>$null) -match 'Started PosApplication')
  }
  S "backend up=$up"
  if (-not $up) { S 'FAIL: the backend did not come back; see "docker compose logs backend". The backup is in backups\'; exit 1 }
} finally { Pop-Location }
S 'READY: update is live'
