# Development helper: builds backend + frontend, starts a dev database (Docker),
# the backend (port 18090) and the Vite dev server (http://localhost:5173).
# Progress and results are written to ..\logs\.
$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
$logs = Join-Path $root 'logs'
New-Item -ItemType Directory -Force -Path $logs | Out-Null
$status = Join-Path $logs 'status.txt'
Set-Content -Path $status -Value ''
function S([string]$m) { $line = "$(Get-Date -Format HH:mm:ss) $m"; Write-Host $line; Add-Content -Path $status -Value $line }

# 1. JDK 25 or 26 (Maven uses JAVA_HOME, not the java on PATH)
$cands = @()
foreach ($b in 'C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Microsoft', 'C:\Program Files\Zulu', 'C:\Program Files\Amazon Corretto') {
  if (Test-Path $b) { $cands += Get-ChildItem $b -Directory | Where-Object { $_.Name -match '(25|26)' -and (Test-Path (Join-Path $_.FullName 'bin\javac.exe')) } }
}
S "JAVA_HOME before: $env:JAVA_HOME"
if ($cands.Count -eq 0) {
  S 'FAIL: no JDK 25/26 with javac found. Folders seen:'
  foreach ($b in 'C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium') { if (Test-Path $b) { Get-ChildItem $b -Directory | ForEach-Object { S "  $($_.FullName)" } } }
  exit 1
}
$jdk = ($cands | Sort-Object Name | Select-Object -First 1).FullName
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$env:Path"
S "JAVA_HOME now: $jdk"

# Stop an earlier dev run (backend jar + Vite of this folder)
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*pos-app*pos-0.1.0*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
Get-CimInstance Win32_Process -Filter "Name='node.exe'" | Where-Object { $_.CommandLine -like '*pos-app*frontend*vite*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
Start-Sleep 2

# 2. Backend build (tests run separately)
Push-Location (Join-Path $root 'backend')
& .\mvnw.cmd -B -DskipTests package *> (Join-Path $logs 'backend-build.log')
$code = $LASTEXITCODE
Pop-Location
S "backend build exit=$code"
if ($code -ne 0) { S 'FAIL: backend build, see logs\backend-build.log'; exit 1 }

# 3. Frontend build
Push-Location (Join-Path $root 'frontend')
& npm.cmd run build *> (Join-Path $logs 'frontend-build.log')
$code = $LASTEXITCODE
& npm.cmd run lint *> (Join-Path $logs 'frontend-lint.log')
S "frontend lint exit=$LASTEXITCODE"
Pop-Location
S "frontend build exit=$code"
if ($code -ne 0) { S 'FAIL: frontend build, see logs\frontend-build.log' }

foreach ($p in 55432, 18090, 5173) {
  $c = Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue
  if ($c) { S "WARN: port $p already used by PID $($c[0].OwningProcess) ($((Get-Process -Id $c[0].OwningProcess -ErrorAction SilentlyContinue).ProcessName))" }
}

# 4. Dev database in Docker on port 55432
& docker version *> (Join-Path $logs 'docker.log')
if ($LASTEXITCODE -ne 0) { S 'FAIL: Docker not running/installed, see logs\docker.log'; exit 1 }
$ports = & docker port pos-dev-db 2>$null
if ($ports -and -not ($ports -match '55432')) { & docker rm -f pos-dev-db *>> (Join-Path $logs 'docker.log') }
$exists = & docker ps -a --filter 'name=^pos-dev-db$' -q
if (-not $exists) {
  & docker run -d --name pos-dev-db -e POSTGRES_DB=pos -e POSTGRES_USER=pos -e POSTGRES_PASSWORD=pos -e TZ=Asia/Karachi -p 127.0.0.1:55432:5432 postgres:17-alpine *>> (Join-Path $logs 'docker.log')
} else {
  & docker start pos-dev-db *>> (Join-Path $logs 'docker.log')
}
$ok = $false
for ($i = 0; $i -lt 60; $i++) { & docker exec pos-dev-db pg_isready -U pos -d pos *> $null; if ($LASTEXITCODE -eq 0) { $ok = $true; break }; Start-Sleep 2 }
S "database ready=$ok"
if (-not $ok) { S 'FAIL: database did not start'; exit 1 }

# 5. Backend on 18090
$jar = Get-ChildItem (Join-Path $root 'backend\target') -Filter 'pos-*.jar' | Where-Object { $_.Name -notlike '*original*' } | Select-Object -First 1
$env:DB_HOST = '127.0.0.1'; $env:DB_PORT = '55432'; $env:DB_PASSWORD = 'pos'; $env:SERVER_PORT = '18090'
$env:POS_COOKIE_SECURE = 'false'; $env:POS_BOOTSTRAP_ADMIN_PASSWORD = 'FirstStart2026'
# Shopify connection from .env, if it has one (the token never goes into git).
$dotenv = Join-Path $root '.env'
if (Test-Path $dotenv) {
  foreach ($line in Get-Content $dotenv) {
    if ($line -match '^\s*(POS_SHOPIFY_[A-Z_]+)\s*=\s*(.*)$' -and $Matches[2].Trim()) {
      Set-Item -Path "env:$($Matches[1])" -Value $Matches[2].Trim()
      S "loaded $($Matches[1]) from .env"
    }
  }
}
$proc = Start-Process -PassThru -FilePath "$jdk\bin\java.exe" -ArgumentList '-jar', "`"$($jar.FullName)`"" -WorkingDirectory (Join-Path $root 'backend') -RedirectStandardOutput (Join-Path $logs 'backend.log') -RedirectStandardError (Join-Path $logs 'backend-err.log') -WindowStyle Minimized
$up = $false
$blog = Join-Path $logs 'backend.log'
for ($i = 0; $i -lt 90; $i++) {
  Start-Sleep 2
  if ($proc.HasExited) { break }
  if ((Test-Path $blog) -and (Select-String -Path $blog -Pattern 'Started PosApplication' -Quiet)) { $up = $true; break }
}
S "backend up=$up"
if (-not $up) { S 'FAIL: backend did not start, see logs\backend.log'; exit 1 }

# 6. Vite dev server on 5173
$env:POS_API_TARGET = 'http://127.0.0.1:18090'
Start-Process -FilePath 'cmd.exe' -ArgumentList '/c', 'npm.cmd run dev -- --strictPort > ..\logs\vite.log 2>&1' -WorkingDirectory (Join-Path $root 'frontend') -WindowStyle Minimized
Start-Sleep 8
S 'READY: open http://localhost:5173 (user admin / FirstStart2026 on first sign-in)'
