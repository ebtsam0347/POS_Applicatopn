# First-time setup of the live system on the shop PC (Docker Desktop must be running).
# Safe to run again: it keeps an existing .env, data and keys, and just rebuilds and restarts.
#   1. .env with a strong database password and a first-start admin password
#   2. docker compose up (database, backend, web with HTTPS)
#   3. nightly backup at 02:00 (Windows Task Scheduler, this user)
#   4. the HTTPS certificate the tills must trust, copied to deploy\
# Progress: logs\prod-status.txt; first sign-in details: deploy\FIRST-LOGIN.txt (keep it private).
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot -Parent
$logs = Join-Path $root 'logs'
New-Item -ItemType Directory -Force -Path $logs, (Join-Path $root 'deploy') | Out-Null
$status = Join-Path $logs 'prod-status.txt'
Set-Content $status ''
function S($m) { $line = "$(Get-Date -Format 'HH:mm:ss') $m"; Add-Content $status $line; Write-Host $line }

function RandomText([int]$n, [string]$chars) {
  $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
  $bytes = New-Object byte[] $n
  $rng.GetBytes($bytes)
  -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
}

# ---- 0. Docker
docker version *> $null
if ($LASTEXITCODE -ne 0) { S 'FAIL: Docker is not running. Start Docker Desktop and run this again.'; exit 1 }
S 'docker ok'

# ---- 1. .env
$envFile = Join-Path $root '.env'
if (-not (Test-Path $envFile)) { Copy-Item (Join-Path $root '.env.example') $envFile; S 'created .env from .env.example' }
$lines = [System.Collections.Generic.List[string]](Get-Content $envFile)
function Get-EnvValue($key) { ($lines | Where-Object { $_ -match "^$key=" } | Select-Object -First 1) -replace "^$key=", '' }
function Set-EnvValue($key, $value) {
  $i = -1
  for ($j = 0; $j -lt $lines.Count; $j++) { if ($lines[$j] -match "^$key=") { $i = $j } }
  if ($i -ge 0) { $lines[$i] = "$key=$value" } else { $lines.Add("$key=$value") }
}
$alnum = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789'
$firstLogin = $null
$db = Get-EnvValue 'DB_PASSWORD'
if (-not $db -or $db -like 'change-me*') { Set-EnvValue 'DB_PASSWORD' (RandomText 32 $alnum); S 'set a random DB_PASSWORD' }
if (-not (Get-EnvValue 'POS_BOOTSTRAP_ADMIN_PASSWORD')) {
  $firstLogin = (RandomText 12 $alnum)
  Set-EnvValue 'POS_BOOTSTRAP_ADMIN_PASSWORD' $firstLogin
  S 'set a first-start admin password (see deploy\FIRST-LOGIN.txt)'
}
$site = Get-EnvValue 'POS_SITE_ADDRESS'
if (-not $site -or $site -eq 'localhost') {
  $ip = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
         Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' -and $_.PrefixOrigin -ne 'WellKnown' -and $_.InterfaceAlias -notmatch 'vEthernet|WSL|Docker|Loopback' } |
         Select-Object -First 1).IPAddress
  if ($ip) { Set-EnvValue 'POS_SITE_ADDRESS' $ip; $site = $ip; S "site address set to this PC's network address $ip" }
  else { $site = 'localhost'; S 'WARN: no network address found; the site is https://localhost (this PC only)' }
}
Set-Content $envFile $lines -Encoding ascii
if ($firstLogin) {
  Set-Content (Join-Path $root 'deploy\FIRST-LOGIN.txt') @"
Urban Grid POS - first sign-in
Open:      https://$site
Username:  admin
Password:  $firstLogin
You will be asked to choose a new password straight away. Delete this file after that.
"@
}

# ---- 2. Start
Push-Location $root
try {
  S 'building and starting (the first time takes several minutes)...'
  & docker compose up -d --build *> (Join-Path $logs 'prod-build.log')
  if ($LASTEXITCODE -ne 0) { S 'FAIL: docker compose up, see logs\prod-build.log'; exit 1 }
  $up = $false
  for ($i = 0; $i -lt 60 -and -not $up; $i++) {
    Start-Sleep -Seconds 5
    $up = [bool]((docker compose logs backend 2>$null) -match 'Started PosApplication')
  }
  S "backend up=$up"
  if (-not $up) { S 'FAIL: the backend did not start; see "docker compose logs backend"'; exit 1 }

  # ---- 4. HTTPS certificate for the tills
  Start-Sleep -Seconds 3
  docker compose cp web:/data/caddy/pki/authorities/local/root.crt (Join-Path $root 'deploy\caddy-root.crt') *> $null
  if ($LASTEXITCODE -eq 0) { S 'certificate copied to deploy\caddy-root.crt (install it on every till: README)' }
  else { S 'WARN: certificate not ready yet; run prod-setup again in a minute to copy it' }
} finally { Pop-Location }

# ---- 3. Nightly backup
$backup = Join-Path $root 'scripts\backup.ps1'
$usb = Get-EnvValue 'BACKUP_USB_FOLDER'
$taskArgs = "-NoProfile -ExecutionPolicy Bypass -File `"$backup`"" + $(if ($usb) { " -UsbFolder `"$usb`"" } else { '' })
try {
  $action = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument $taskArgs -WorkingDirectory $root
  $trigger = New-ScheduledTaskTrigger -Daily -At 2am
  $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable
  Register-ScheduledTask -TaskName 'Urban Grid POS backup' -Action $action -Trigger $trigger -Settings $settings -Force -ErrorAction Stop | Out-Null
  S 'nightly backup scheduled at 02:00 (Task Scheduler: "Urban Grid POS backup"; runs late if the PC was off)'
} catch {
  S "WARN: could not schedule the backup ($($_.Exception.Message)); see README -> Backups to do it by hand"
}

S "READY: open https://$site"
