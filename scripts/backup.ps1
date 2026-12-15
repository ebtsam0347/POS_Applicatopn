# Nightly database backup. Schedule it with Windows Task Scheduler (README).
# Keeps 30 days in .\backups, optionally copies to a USB drive and to the cloud with rclone.
param(
  [string]$UsbFolder = "",        # e.g. "E:\POS-Backups" (skipped if the drive isn't plugged in)
  [int]$KeepDays = 30
)
$ErrorActionPreference = "Stop"
$root = Resolve-Path (Join-Path $PSScriptRoot "..")
$out = Join-Path $root "backups"
New-Item -ItemType Directory -Force -Path $out | Out-Null
$stamp = Get-Date -Format "yyyy-MM-dd_HHmm"
$file = Join-Path $out "pos_$stamp.dump"

Push-Location $root
try {
  # Dump inside the container, then copy the file out (PowerShell pipes would corrupt binary data).
  docker compose exec -T postgres pg_dump -U pos -d pos -Fc -f /tmp/pos_backup.dump
  docker compose cp postgres:/tmp/pos_backup.dump $file
  docker compose exec -T postgres rm -f /tmp/pos_backup.dump
} finally { Pop-Location }

if ((Get-Item $file).Length -lt 1024) { throw "Backup file is too small - the dump failed." }
Write-Host "Backup written: $file"

Get-ChildItem $out -Filter "pos_*.dump" | Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-$KeepDays) } | Remove-Item

if ($UsbFolder -and (Test-Path (Split-Path $UsbFolder -Qualifier))) {
  New-Item -ItemType Directory -Force -Path $UsbFolder | Out-Null
  Copy-Item $file $UsbFolder
  Write-Host "Copied to $UsbFolder"
}

$envFile = Join-Path $root ".env"
$remote = (Get-Content $envFile | Where-Object { $_ -match "^BACKUP_RCLONE_REMOTE=" }) -replace "^BACKUP_RCLONE_REMOTE=", ""
if ($remote) {
  # rclone crypt remote recommended so the cloud copy is encrypted.
  rclone copy $file $remote
  Write-Host "Copied to $remote"
}
