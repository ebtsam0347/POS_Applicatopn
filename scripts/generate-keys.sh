#!/usr/bin/env bash
# Creates the RSA key pair that signs sign-in tokens. Run once before the first start.
set -euo pipefail
dir="$(cd "$(dirname "$0")/.." && pwd)/deploy/keys"
mkdir -p "$dir"
if [ -f "$dir/jwt-private.pem" ]; then echo "Keys already exist in $dir - nothing to do."; exit 0; fi
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$dir/jwt-private.pem"
openssl rsa -in "$dir/jwt-private.pem" -pubout -out "$dir/jwt-public.pem"
chmod 600 "$dir/jwt-private.pem"
echo "Created keys in $dir. Keep jwt-private.pem secret and include it in your backups."
