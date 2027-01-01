# Compile our code, put it and MicroG into a copy of the app, and sign it.
# "bash build2.sh name" also rebuilds the code with the app's name in it (s13, s14), "hooks" the hooked app code (s12), "settings" only the settings page and its neighbours (s14), "bar" the bottom bar code (s15), "windows" the code of YouTube's windows (s10), "preview" the code of the previews on Home (s9), "all" everything. Several words can be given.
set -e
trap 'echo "BUILD STOPPED"' ERR
# Where the finished app goes (without the ending .apk).
OUT=${OUT:-/d/Android/youtube-microg/YouTube-Plus}
# The old file goes first, so that a stopped build never looks like a good one.
rm -f "$OUT.apk"
# A video playing in the emulator makes the build very slow: stop the app there first.
timeout 5 /d/Android/re2/tools/sdk/platform-tools/adb.exe -s ${SERIAL:-emulator-5580} shell am force-stop app.ytplus.android.youtube >/dev/null 2>&1 || true
T=/d/Android/re2/tools; W=D:/Android/re2/tools; BT=$T/sdk/build-tools/30.0.3; export JAVA_HOME="$T/jdk-17"; export PATH="$T/jdk-17/bin:$BT:$PATH"
J=$W/sdk/platforms/android-34/android.jar; SRC=/d/Android/youtube-microg/source; LIB=D:/Android/youtube-microg/library/jump3r
( rm -rf cls dex stubcls; mkdir cls dex stubcls
  javac -nowarn -encoding UTF-8 --release 8 -cp $J -d stubcls $(find stubs -name '*.java') 2>&1 | grep -E 'error' || true
  javac -nowarn -encoding UTF-8 --release 8 -cp "$J;stubcls" -sourcepath "$LIB" -d cls $(find $SRC -name '*.java' | sed 's|^/d/|D:/|') > javac.txt 2>&1 || { cat javac.txt; exit 1; }
  jar cf stub.jar -C stubcls . ; jar cf cls.jar -C cls . ; java -cp $W/sdk/build-tools/30.0.3/lib/d8.jar com.android.tools.r8.D8 --min-api 29 --lib $J --classpath stub.jar --output dex cls.jar; cp dex/classes.dex classes17.dex ) & JOBS=$!
PARTS=" $* "
case "$PARTS" in *" preview "*|*" all "*) ( cd asm; java -cp "$W/apktool.jar;." Asm ../s9 ../classes9.dex ) & JOBS="$JOBS $!" ;; esac
case "$PARTS" in *" windows "*|*" all "*) ( cd asm; java -cp "$W/apktool.jar;." Asm ../s10 ../classes10.dex ) & JOBS="$JOBS $!" ;; esac
case "$PARTS" in *" hooks "*|*" all "*) ( cd asm; java -cp "$W/apktool.jar;." Asm ../s12 ../classes12.dex ) & JOBS="$JOBS $!" ;; esac
case "$PARTS" in *" name "*|*" all "*) ( cd asm; java -cp "$W/apktool.jar;." Asm ../s13 ../classes13.dex ) & JOBS="$JOBS $!" ;; esac
case "$PARTS" in *" name "*|*" settings "*|*" all "*) ( cd asm; java -cp "$W/apktool.jar;." Asm ../s14 ../classes14.dex ) & JOBS="$JOBS $!" ;; esac
case "$PARTS" in *" bar "*|*" all "*) ( cd asm; java -cp "$W/apktool.jar;." Asm ../s15 ../classes15.dex ) & JOBS="$JOBS $!" ;; esac
# Every part must have worked, else there is no app.
for j in $JOBS; do wait $j || { echo "BUILD STOPPED"; exit 1; }; done
echo "code ready after $SECONDS s"
DEX="classes9.dex classes10.dex classes12.dex classes13.dex classes14.dex classes15.dex classes17.dex"; ls -la $DEX
# lib32 holds Google's own 32-bit parts of the same YouTube version, so that one app file works on 32-bit and 64-bit devices.
FIRST="assets/first_day/cold_config_group assets/first_day/hot_config_group assets/licences/jump3r.txt assets/licences/microg.txt assets/download_page.txt"
rm -rf add; mkdir -p add/assets; cp $DEX man/AndroidManifest.xml add/; cp -r $SRC/assets/first_day $SRC/assets/licences $SRC/assets/download_page.txt add/assets/; cp /d/Android/youtube-microg/microg-8.0.2-icon-arm64-v8a.apk add/assets/microg.apk
if [ ! -f bare.apk ] || [ app_plus.apk -nt bare.apk ] || [ "$(cat bare.txt 2>/dev/null)" != "$DEX" ]; then cp app_plus.apk bare.tmp; aapt.exe remove bare.tmp $DEX AndroidManifest.xml assets/microg.apk $FIRST >/dev/null 2>&1 || true; ( cd lib32; aapt.exe add ../bare.tmp lib/armeabi-v7a/*.so >/dev/null ); mv bare.tmp bare.apk; echo "$DEX" > bare.txt; fi
cp bare.apk new.apk; cd add
aapt.exe add ../new.apk AndroidManifest.xml $DEX assets/microg.apk $FIRST >/dev/null; cd ..
echo "packed after $SECONDS s"
rm -f $OUT.apk; bash sign.sh new.apk $OUT.apk; echo "signed after $SECONDS s"
