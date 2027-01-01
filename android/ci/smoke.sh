#!/bin/bash
# 仮想Androidで、カエルのタップからAIを開くところまでを確かめる。
set -u
PKG=io.github.junichiro999222.kaeru; OUT=shots; mkdir -p $OUT
trap 'adb logcat -d > $OUT/logcat.txt' EXIT
die() { echo "::error::$1"; adb exec-out screencap -p > $OUT/fail.png; adb logcat -d | grep -E 'KAERU|AndroidRuntime' | tail -25 | sed 's/^/::error::/'; exit 1; }
wait_log() { for _ in $(seq 40); do L=$(adb logcat -d -s KAERU:* | grep -E "$1" | tail -1); [ -n "$L" ] && { echo "$L"; return 0; }; sleep .5; done; return 1; }
at() { wait_log "KAERU *: $1 [0-9]" | sed -E "s/.*: $1 ([0-9]+) ([0-9]+).*/\1 \2/"; }
adb install -r "$1" || die "install"
adb shell dumpsys package $PKG | grep -q 'android.permission.INTERNET' && die "INTERNET permission is present"
adb shell am start -W -n $PKG/.MainActivity; sleep 2; adb exec-out screencap -p > $OUT/1-setup.png
adb logcat -c
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.FrogService
adb shell settings put secure accessibility_enabled 1
FROG=$(at frog); [ -n "$FROG" ] || die "frog did not appear"
adb shell am start -W -a android.settings.SETTINGS; sleep 3; adb exec-out screencap -p > $OUT/2-frog.png
adb shell input tap $FROG
wait_log 'panel words=' || die "no words read"
WORD=$(at word); ASK=$(at ask); DEST=$(at dest)
adb shell input tap $WORD; sleep 1; adb exec-out screencap -p > $OUT/3-pick.png
adb shell input tap $ASK
wait_log 'open web' || die "web not opened"; sleep 10; adb exec-out screencap -p > $OUT/4-web.png
TOP=$(adb shell dumpsys activity activities | grep -m1 -i 'ResumedActivity'); echo "::notice::after ask: $TOP"
adb shell input keyevent BACK; sleep 1; adb shell am force-stop com.android.chrome; adb shell am start -W -a android.settings.SETTINGS; sleep 2
adb logcat -c; adb shell input tap $FROG; wait_log 'panel words=' || die "second capture failed"
adb shell input tap $(at dest); sleep .5; adb shell input tap $(at dest); sleep .5
adb shell input tap $(at word); sleep .5; adb shell input tap $(at ask)
wait_log 'open share app=false' || die "share not opened"; sleep 3; adb exec-out screencap -p > $OUT/5-share.png
adb logcat -d | grep -q "FATAL EXCEPTION" && adb logcat -d | grep -A3 "FATAL EXCEPTION" | grep -q $PKG && die "app crashed"
echo "::notice::smoke passed"
