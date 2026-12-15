# Restores a backup into the running database. REPLACES all current data.
# Usage: .\scripts\restore.ps1 -File .\backups\pos_2026-12-15_0200.dump
param([Parameter(Mandatory = $true)][string]$File)
$ErrorActionPreference = "Stop"
if (-not (Test-Path $File)) { throw "File not found: $File" }
$answer = Read-Host "This replaces ALL current data with $File. Type RESTORE to continue"
if ($answer -ne "RESTORE") { Write-Host "Cancelled."; exit 1 }
$root = Resolve-Path (Join-Path $PSScriptRoot "..")
Push-Location $root
try {
  docker compose stop backend
  docker compose cp $File postgres:/tmp/pos_restore.dump
  docker compose exec -T postgres pg_restore -U pos -d pos --clean --if-exists --no-owner /tmp/pos_restore.dump
  docker compose exec -T postgres rm -f /tmp/pos_restore.dump
  docker compose start backend
  Write-Host "Restored. Check the trial balance and today's bills."
} finally { Pop-Location }
