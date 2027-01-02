#!/usr/bin/env bash
set -euo pipefail

echo "=============================================="
echo "  Y-web v4.2 - Keystore Generator"
echo "=============================================="

if ! command -v keytool >/dev/null 2>&1; then
  echo "Error: keytool not found. In Termux run: pkg install openjdk-17 -y"
  exit 1
fi

KEYSTORE_FILE="${1:-yweb-release.jks}"
if [ -f "$KEYSTORE_FILE" ]; then
  echo "Warning: $KEYSTORE_FILE already exists. Remove or pass a different filename."
  exit 1
fi

read -r -p "Key Alias [default: yweb_key]: " KEY_ALIAS
KEY_ALIAS="${KEY_ALIAS:-yweb_key}"

read -r -p "Developer Name (CN) [default: Yasser]: " DEV_CN
DEV_CN="${DEV_CN:-Yasser}"

read -r -p "Organization (O) [default: Y-web]: " DEV_O
DEV_O="${DEV_O:-Y-web}"

read -r -p "Country Code (C) [default: YE]: " DEV_C
DEV_C="${DEV_C:-YE}"

read -r -s -p "Keystore Password (min 6 chars): " STORE_PASS
echo ""
read -r -s -p "Confirm Keystore Password: " STORE_PASS_CONFIRM
echo ""

if [ "$STORE_PASS" != "$STORE_PASS_CONFIRM" ] || [ "${#STORE_PASS}" -lt 6 ]; then
  echo "Error: Passwords do not match or are shorter than 6 characters."
  exit 1
fi

read -r -s -p "Key Password (leave empty to match Keystore password): " KEY_PASS
echo ""
KEY_PASS="${KEY_PASS:-$STORE_PASS}"

keytool -genkeypair -v \
  -keystore "$KEYSTORE_FILE" \
  -storetype PKCS12 \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -alias "$KEY_ALIAS" \
  -storepass "$STORE_PASS" \
  -keypass "$KEY_PASS" \
  -dname "CN=$DEV_CN, O=$DEV_O, C=$DEV_C"

cat > keystore.properties <<EOF
storeFile=$KEYSTORE_FILE
storePassword=$STORE_PASS
keyAlias=$KEY_ALIAS
keyPassword=$KEY_PASS
EOF
chmod 600 "$KEYSTORE_FILE" keystore.properties

echo ""
echo "Done: $KEYSTORE_FILE and keystore.properties created locally."
echo "Do NOT commit either file to GitHub!"
echo "For GitHub Actions Secrets, set:"
echo "  - KEYSTORE_BASE64 : output of -> base64 -w 0 $KEYSTORE_FILE"
echo "  - KEYSTORE_PASSWORD"
echo "  - KEY_ALIAS ($KEY_ALIAS)"
echo "  - KEY_PASSWORD"
