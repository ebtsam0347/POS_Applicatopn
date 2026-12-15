# Runs the backend test suite (needs Docker Desktop running for Testcontainers).
# Result: logs\test-status.txt and the full output in logs\backend-test.log.
$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
$logs = Join-Path $root 'logs'
New-Item -ItemType Directory -Force -Path $logs | Out-Null
$status = Join-Path $logs 'test-status.txt'
Set-Content -Path $status -Value "$(Get-Date -Format HH:mm:ss) started"
$cands = @()
foreach ($b in 'C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Microsoft', 'C:\Program Files\Zulu', 'C:\Program Files\Amazon Corretto') {
  if (Test-Path $b) { $cands += Get-ChildItem $b -Directory | Where-Object { $_.Name -match '(25|26)' -and (Test-Path (Join-Path $_.FullName 'bin\javac.exe')) } }
}
if ($cands.Count -eq 0) { Add-Content $status 'FAIL: no JDK 25/26 found'; exit 1 }
$env:JAVA_HOME = ($cands | Sort-Object Name | Select-Object -First 1).FullName
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
Push-Location (Join-Path $root 'backend')
& .\mvnw.cmd -B test *> (Join-Path $logs 'backend-test.log')
$code = $LASTEXITCODE
Pop-Location
Add-Content $status "$(Get-Date -Format HH:mm:ss) tests exit=$code"
