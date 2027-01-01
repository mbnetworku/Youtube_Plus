# brandbase.sh: makes the new base app (app_plus.apk) out of the kept one: new texts, language files, icons, logo and signs, and one YouTube bar less. Works on the unchanged copy app_plus_old.apk, so it can run again.
set -e; B30=/d/Android/re2/tools/sdk/build-tools/30.0.3/aapt.exe; J=D:/Android/re2/tools/sdk/platforms/android-34/android.jar; [ -f app_plus_old.apk ] || cp app_plus.apk app_plus_old.apk
# The pictures are packed into the small form that Android reads.
rm -rf icon2/x icon2/i.apk; cp icon/AndroidManifest.xml icon2/; ( cd icon2; $B30 package --min-sdk-version 29 -f -M AndroidManifest.xml -S res -I $J -F i.apk >/dev/null; mkdir x; cd x; /d/Android/re2/tools/jdk-17/bin/jar.exe xf ../i.apk )
rm -rf base; mkdir -p base/res/drawable base/assets/morphe/strings; X=icon2/x/res/drawable; [ -d $X ] || X=$(dirname $(find icon2/x/res -name b_dark.xml)); D=base/res/drawable
for k in dark light play play_black; do cp $X/b_$k.xml $D/morphe_adaptive_background_$k.xml; cp $X/f_$k.xml $D/morphe_adaptive_foreground_$k.xml; cp $X/m_$k.xml $D/morphe_adaptive_monochrome_$k.xml; done
cp $X/logo_dark.xml $D/morphe_header_dark.xml; cp $X/logo_light.xml $D/morphe_header_light.xml; cp $X/logo_big.xml $D/morphe_settings_logo.xml
for k in dark light; do cp $X/set_$k.xml $D/morphe_settings_icon_$k.xml; cp $X/set_bold_$k.xml $D/morphe_settings_icon_bold_$k.xml; done
for k in black dark light custom; do cp $X/note.xml $D/morphe_notification_icon_$k.xml; done; for k in play play_black; do cp $X/note_plus.xml $D/morphe_notification_icon_$k.xml; done
# The free place for an icon gets YouTube's classic one, which is still in the app.
mkdir -p classic; ( cd classic; /d/Android/re2/tools/jdk-17/bin/jar.exe xf ../app_plus_old.apk res/{rbD,eiq,9fn,wAv,jzc,kDT,fIv,v1R,tsU,Vd3}.png res/nk-.xml )
i=0; for q in hdpi:rbD:kDT mdpi:eiq:fIv xhdpi:9fn:v1R xxhdpi:wAv:tsU xxxhdpi:jzc:Vd3; do IFS=: read den bg fg <<< "$q"; mkdir -p base/res/mipmap-$den; cp classic/res/$bg.png base/res/mipmap-$den/morphe_adaptive_background_custom.png; cp classic/res/$fg.png base/res/mipmap-$den/morphe_adaptive_foreground_custom.png; done; cp classic/res/nk-.xml $D/morphe_adaptive_monochrome_custom.xml
# The two oldest icons take the places of two entries that nothing else uses.
cp $(find icon2/x/res -name old_tv.xml) base/res/BWP.xml; cp $(find icon2/x/res -name old_sign.xml) base/res/7x_.xml
for f in $(cd icon2/x; find res -name "*.xml"); do $B30 dump xmltree icon2/i.apk $f > v.txt; if grep -q "E: vector" v.txt && ! grep -q "viewportWidth(0x01010402)" v.txt; then echo "PICTURE WITHOUT SIZE: $f"; exit 1; fi; done
cp plus2/resources.arsc base/; cp trans/assets/morphe/strings/*.json base/assets/morphe/strings/; [ -f classes4_new.dex ] && cp classes4_new.dex base/classes4.dex
cp app_plus_old.apk app_plus.apk; cd base; L=$(find . -type f | sed 's|^\./||' | grep -v resources.arsc); for f in $L resources.arsc; do echo $f; done | xargs -n 40 $B30 remove ../app_plus.apk >/dev/null 2>&1 || true
echo $L | xargs -n 60 $B30 add ../app_plus.apk >/dev/null; $B30 add -0 "" ../app_plus.apk resources.arsc >/dev/null; cd ..; ls -la app_plus.apk app_plus_old.apk
