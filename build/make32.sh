# After makelist.sh: makes the small app file for devices with a 32-bit system out of the finished one. "bash make32.sh OUT.apk"
# The 64-bit parts and MicroG are left out. Neither can run there. The code files are the same, so the speed list fits too.
set -e
BT=/d/Android/re2/tools/sdk/build-tools/30.0.3; cp newp.apk new32.apk
"$BT/aapt.exe" remove new32.apk assets/microg.apk $("$BT/aapt.exe" list newp.apk | tr -d '\r' | grep '^lib/arm64-v8a/') >/dev/null 2>&1
"$BT/aapt.exe" list new32.apk | grep -qE '^lib/arm64|microg\.apk' && { echo "STOP: the 64-bit parts are still there"; exit 1; }
bash sign.sh new32.apk "$1"; ls -la "$1"
