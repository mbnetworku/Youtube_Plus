# Last build step, after build2.sh: puts the speed list (new.prof) into the finished app and signs it again.
# The list is only valid for exactly these code files: after a change in the code it has to be made again (see speedlist.sh).
set -e
# Where the finished app goes (without the ending .apk).
OUT=${OUT:-/d/Android/youtube-microg/YouTube-Plus}
T=/d/Android/re2/tools; W=D:/Android/re2/tools; BT=$T/sdk/build-tools/30.0.3; export JAVA_HOME="$T/jdk-17"
rm -rf addp; mkdir -p addp/assets/art-profile addp/assets/dexopt; cp new.prof addp/assets/art-profile/baseline.prof; cp new10.prof addp/assets/dexopt/baseline.prof; cp new10.profm addp/assets/dexopt/baseline.profm; cp new.apk newp.apk; cd addp
"$BT/aapt.exe" remove ../newp.apk assets/art-profile/baseline.prof assets/dexopt/baseline.prof assets/dexopt/baseline.profm >/dev/null 2>&1 || true
"$BT/aapt.exe" add -0 prof ../newp.apk assets/art-profile/baseline.prof assets/dexopt/baseline.prof assets/dexopt/baseline.profm >/dev/null; cd ..
rm -f $OUT.apk; bash sign.sh newp.apk $OUT.apk
# The same list as a separate file: install-on-phone.ps1 gives it to Android together with the app, so that every Android version uses it at once.
rm -rf dm; mkdir dm; cp new.prof dm/primary.prof; "$T/jdk-17/bin/jar" cfM list.dm -C dm primary.prof; cp list.dm $OUT.dm; ls -la $OUT.apk $OUT.dm
