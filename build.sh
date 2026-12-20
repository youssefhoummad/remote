#!/bin/sh
# Builds the IR remote APK.
# Signing: set KS_PW_FILE to a file that holds the keystore password.
#   KS_PW_FILE=/path/to/pw ./build.sh 13 13.0
set -e
VC=${1:-13}
VN=${2:-13.0}
KS=${KS:-ir.keystore}
OUT=${OUT:-/downloads/ir-remote-v$VC.apk}
JAVA_HOME=${JAVA_HOME:-$HOME/jdk/jdk-17.0.21.1+2}
export JAVA_HOME
PATH=$JAVA_HOME/bin:$PATH
export PATH
BT=${BT:-$HOME/sdk/build-tools/34.0.0}
AJ=${AJ:-$HOME/sdk/platforms/android-34/android.jar}
: "${KS_PW_FILE:?set KS_PW_FILE to a file holding the keystore password}"
cd "$(dirname "$0")"
rm -rf out
mkdir -p out/cls
$BT/aapt2 compile --dir res -o out/res.zip
$BT/aapt2 link -o out/base.apk -I "$AJ" --manifest AndroidManifest.xml -R out/res.zip --auto-add-overlay --version-code "$VC" --version-name "$VN"
javac -encoding UTF-8 --release 11 -cp "$AJ" -d out/cls src/com/temzit/remote/*.java
test -f out/cls/com/temzit/remote/MainActivity.class
$BT/d8 --release --min-api 26 --lib "$AJ" --output out out/cls/com/temzit/remote/*.class
cp out/base.apk out/u.apk
(cd out && zip -q u.apk classes.dex)
$BT/zipalign -f 4 out/u.apk out/a.apk
$BT/apksigner sign --ks "$KS" --ks-pass "file:$KS_PW_FILE" --key-pass "file:$KS_PW_FILE" --ks-key-alias ir --out "$OUT" out/a.apk
$BT/apksigner verify --print-certs "$OUT"
$BT/aapt2 dump badging "$OUT" | head -1
ls -l "$OUT"
sha256sum "$OUT"
