#!/data/data/com.termux/files/usr/bin/bash
# Run ONCE, from inside the repo folder. Makes the permanent signing key and stores it in GitHub secrets.
set -e
if [ -f nexus.jks ]; then echo "nexus.jks sudah ada, berhenti supaya key tidak tertimpa."; exit 1; fi
PASS=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 20)
keytool -genkeypair -keystore nexus.jks -alias nexus -keyalg RSA -keysize 2048 -validity 36500 \
  -storepass "$PASS" -keypass "$PASS" -dname "CN=Nexus, O=Nexus, C=ID"
base64 -w0 nexus.jks | gh secret set KEYSTORE_BASE64
gh secret set KEYSTORE_PASSWORD --body "$PASS"
# Backup: without this file + password you can never update the app again.
mkdir -p ~/storage/shared/NexusKey 2>/dev/null || mkdir -p ~/NexusKey
DEST=~/storage/shared/NexusKey; [ -d "$DEST" ] || DEST=~/NexusKey
cp nexus.jks "$DEST/"; echo "$PASS" > "$DEST/password.txt"
rm nexus.jks
echo; echo "SELESAI. Backup key ada di: $DEST  (SIMPAN, jangan hilang, jangan upload ke GitHub)"
