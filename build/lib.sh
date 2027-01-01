# Helpers for testing the app on the emulator.
export MSYS_NO_PATHCONV=1
A=/d/Android/re2/tools/sdk/platform-tools/adb.exe; s=emulator-5580; P=app.morphe.android.youtube
sh_(){ $A -s $s shell "$@"; }
shot(){ $A -s $s exec-out screencap -p > $1.png; }
# Restart the app on its home screen.
home(){ sh_ "am force-stop $P; monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 25"; }
# Print the activity or window in front, to see what a tap opened.
front(){ sh_ "dumpsys activity activities | grep -m1 topResumedActivity"; }
# List video rows on screen as "top bottom title".
rows(){ sh_ "uiautomator dump /data/local/tmp/ui.xml >/dev/null; cat /data/local/tmp/ui.xml" > ui.xml; node -e 'const x=require("fs").readFileSync("ui.xml","utf8");for(const m of x.matchAll(/content-desc="([^"]*play video)"[^>]*bounds="\[0,(\d+)\]\[1080,(\d+)\]"/g))console.log(m[2],m[3],m[1].slice(0,40))'; }
crashes(){ sh_ "logcat -d | grep -cE 'FATAL EXCEPTION|HomeCards|ANR in $P'"; }
# Change the app's own settings on the emulator (the app is stopped first).
setp(){ local d=/data/data/$P/shared_prefs; sh_ "am force-stop $P; cat $d/morphe_prefs.xml" > prefs.xml; node setprefs.js prefs.xml "$@"; $A -s $s push prefs.xml /data/local/tmp/mp.xml >/dev/null; sh_ "cat /data/local/tmp/mp.xml > $d/morphe_prefs.xml"; }
# Print the texts on screen with their centre points.
ui(){ sh_ "uiautomator dump /data/local/tmp/ui.xml >/dev/null; cat /data/local/tmp/ui.xml" > ui.xml; node -e 'const x=require("fs").readFileSync("ui.xml","utf8");for(const m of x.matchAll(/<node [^>]*>/g)){const g=k=>(m[0].match(new RegExp(" "+k+"=\"([^\"]*)\""))||[])[1]||"";const t=g("text")||g("content-desc");const b=g("bounds").match(/\d+/g);if(t&&b)console.log((+b[0]+ +b[2])>>1,(+b[1]+ +b[3])>>1,t.slice(0,70))}' | head -${1:-12}; }
# Wait (up to $2 seconds) until a text is on screen, then tap it. The text must match from its start.
tapt(){ local i l; for i in $(seq 1 ${2:-15}); do l=$(ui 99 | grep -E "^[0-9]+ [0-9]+ $1" | head -1); if [ -n "$l" ]; then set -- $l; sh_ "input tap $1 $2"; echo "tapped: $l"; return 0; fi; done; echo "not found: $1"; return 1; }
