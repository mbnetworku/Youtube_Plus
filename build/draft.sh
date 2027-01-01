# Checks only our Java code (fast): bash draft.sh
T=/d/Android/re2/tools; W=D:/Android/re2/tools; export PATH="$T/jdk-17/bin:$PATH"; J=$W/sdk/platforms/android-34/android.jar
rm -rf d_cls d_stub; mkdir d_cls d_stub; javac -nowarn -encoding UTF-8 --release 8 -cp $J -d d_stub $(find stubs -name '*.java') 2>&1 | grep -A3 error
javac -nowarn -encoding UTF-8 --release 8 -cp "$J;d_stub" -sourcepath "D:/Android/youtube-microg/library/jump3r" -d d_cls $(find /d/Android/youtube-microg/source -name '*.java' | sed 's|^/d/|D:/|') 2>&1 | grep -A4 "error" | head -40; ls d_cls/app/local/design/BarChoice.class d_cls/app/morphe/extension/shared/ui/glass/liquid/LightGlass.class; rm -rf d_cls d_stub
