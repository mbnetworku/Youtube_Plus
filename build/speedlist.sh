# Makes the speed list for a finished app (speedlist.sh APP.apk), on the PC, with Google's own program from the Android tools. No phone and no emulator is needed.
# merged.txt is the list by names (Google's list and what was recorded here). The program turns it into the form that fits exactly these code files.
W=$(cygpath -m "$PWD"); T=D:/Android/re2/tools; export MSYS2_ARG_CONV_EXCL='*'
sed 's/^HPL\(.*\);->\*$/HPL\1;->**(**)**/' merged.txt > list4pc.txt; rm -f new.prof
/d/Android/re2/tools/jdk-17/bin/java.exe -Xmx3g -cp "$T/sdk/cmdline-tools/latest/lib/profgen-classpath.jar" com.android.tools.profgen.cli.MainKt bin $W/list4pc.txt -a $(cygpath -m "$(realpath "${1:-try.apk}")") -o $W/new.prof -om $W/new.profm -pf v0_1_5_s; ls -la new.prof
