# Creates the RSA key pair that signs sign-in tokens. Run once before the first start.
# Needs openssl (comes with Git for Windows: C:\Program Files\Git\usr\bin\openssl.exe).
$ErrorActionPreference = "Stop"
$dir = Join-Path $PSScriptRoot "..\deploy\keys"
New-Item -ItemType Directory -Force -Path $dir | Out-Null
if (Test-Path (Join-Path $dir "jwt-private.pem")) { Write-Host "Keys already exist in $dir - nothing to do."; exit 0 }
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out (Join-Path $dir "jwt-private.pem")
openssl rsa -in (Join-Path $dir "jwt-private.pem") -pubout -out (Join-Path $dir "jwt-public.pem")
Write-Host "Created keys in $dir. Keep jwt-private.pem secret and include it in your backups."
