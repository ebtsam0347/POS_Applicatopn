# First push of the POS code to GitHub. Usage: push-to-github.bat [repo URL]
# Needs Git for Windows; GitHub sign-in opens in the browser the first time.
param([string]$RepoUrl = 'https://github.com/ebtsam0347/POS_Applicatopn.git')
$ErrorActionPreference = 'Continue'
$root = Split-Path $PSScriptRoot -Parent
Set-Location $root
New-Item -ItemType Directory -Force -Path (Join-Path $root 'logs') | Out-Null
Start-Transcript -Path (Join-Path $root 'logs\push.log') -Force | Out-Null
if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
  Write-Host 'Git is not installed. Install it with:  winget install Git.Git' -ForegroundColor Red; exit 1
}
if (-not $RepoUrl) { $RepoUrl = Read-Host 'GitHub repository URL (e.g. https://github.com/you/urban-grid-pos.git)' }
if (-not (Test-Path .git)) { git init -b main | Out-Null }
if (-not (git config user.name)) { git config user.name 'Anwar ur Rehman' }
if (-not (git config user.email)) { git config user.email (Read-Host 'Your GitHub email (for commits)') }
git add -A
git status --short | Select-Object -First 15
$msgFile = Join-Path $root 'logs\commit-message.txt'
$msg = if (Test-Path $msgFile) { Get-Content $msgFile -Raw } else { "POS update $(Get-Date -Format 'yyyy-MM-dd HH:mm')" }
git commit -m $msg.Trim() 2>$null
if ((git remote) -contains 'origin') { git remote set-url origin $RepoUrl } else { git remote add origin $RepoUrl }
git push -u origin main 2>&1 | Write-Host
if ($LASTEXITCODE -ne 0) {
  # The GitHub repo already has a commit (README/licence): join the histories, then push.
  git pull origin main --allow-unrelated-histories --no-edit 2>&1 | Write-Host
  git push -u origin main 2>&1 | Write-Host
}
if ($LASTEXITCODE -eq 0) { Write-Host "PUSH OK: $RepoUrl" -ForegroundColor Green } else { Write-Host 'PUSH FAILED' -ForegroundColor Red }
git log --oneline -3 | Write-Host
Stop-Transcript | Out-Null
