#!/bin/bash
# 仮想Androidで、カエルのタップからAIを開くところまでを確かめる。
set -u
PKG=io.github.junichiro999222.kaeru; OUT=shots; mkdir -p $OUT
trap 'adb logcat -d > $OUT/logcat.txt' EXIT
die() { echo "::error::$1"; adb exec-out screencap -p > $OUT/fail.png; adb logcat -d | grep -E 'KAERU|AndroidRuntime' | tail -25 | sed 's/^/::error::/'; exit 1; }
wait_log() { for _ in $(seq 40); do L=$(adb logcat -d -s KAERU:* | grep -E "$1" | tail -1); [ -n "$L" ] && { echo "$L"; return 0; }; sleep .5; done; return 1; }
at() { wait_log "KAERU *: $1 [0-9]" | sed -E "s/.*: $1 ([0-9]+) ([0-9]+).*/\1 \2/"; }
shot() { adb exec-out screencap -p > $OUT/$1.png; }
tap() { adb shell input tap $1; sleep .6; }
settings() { adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 2; }
capture() { adb logcat -c; adb shell input tap $FROG; wait_log 'panel words=' || die "no words read ($1)"; wait_log 'set [0-9]' >/dev/null; }
adb shell settings put system user_rotation 0; adb uninstall $PKG >/dev/null 2>&1; adb logcat -c
adb install -r "$1" || die "install"
adb shell am start -W -n $PKG/.MainActivity; sleep 2; shot 1-setup
adb shell input swipe 540 1900 540 700 400; sleep 1; shot 1b-sizes
adb logcat -c
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.FrogService
adb shell settings put secure accessibility_enabled 1
FROG=$(at frog); [ -n "$FROG" ] || die "frog did not appear"
settings; capture float; ASK=$(at ask)
tap "$(at word)"; shot 2-pick; tap "$ASK"
wait_log 'open float' || die "float not opened"
wait_log 'loaded ' | sed 's/^/::notice::/'; sleep 12; shot 3-float
adb logcat -d -s KAERU:* | grep -E 'http |neterr|loaded' | sort | uniq -c | head -5 | sed 's/^/::notice::/'
T=$(at title); G=$(at grip); P=$(at page)
set -- $G; adb shell input swipe $1 $2 $(($1-250)) $(($2-250)) 500
wait_log 'resized' | sed 's/^/::notice::/' || die "resize"; [ -n "$(wait_log 'resized')" ] || die "resize not saved"; sleep 1
set -- $T; adb shell input swipe $1 $2 $(($1+100)) $(($2-600)) 500; sleep 1; shot 4-moved
# 窓を開いたままでもカエルが使え、撮った画面に窓が写り込まない
set -- $(adb shell dumpsys window windows | tr -d '\r' | sed -n '/カエル先生のChatGPT/,/mFrame/p' | grep -m1 -oE ' frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+')
if [ $# = 4 ]; then adb shell input tap $((($1+$3)/2)) $(($4-160)); sleep 3; adb shell dumpsys input_method | grep -q 'mInputShown=true' && echo "::notice::keyboard shown" || echo "::warning::keyboard not shown"; shot 4b-keyboard; adb shell input keyevent BACK; sleep 1; else echo "::warning::float frame not found"; fi
capture over-float; shot 5-over-float
tap "$(at set)"; sleep 1; shot 6-settings
adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -q MainActivity || die "settings not opened"
settings; capture web
tap "$(at dest)"; tap "$(at word)"; tap "$(at ask)"
wait_log 'open web' || die "browser not opened"; sleep 3
adb shell am force-stop com.android.chrome; settings; capture share
tap "$(at dest)"; tap "$(at dest)"; tap "$(at word)"; tap "$(at ask)"
wait_log 'open share app=false' || die "share not opened"; sleep 2; shot 7-share
# 横画面
adb shell input keyevent BACK; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3; settings
set -- $(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' '); D=$(adb shell wm density | grep -oE '[0-9]+' | tail -1); S=$((56*D/160))
FROG="$(($2-S/2)) $((($1-S)*30/100+S/2))"
capture landscape; tap "$(at dest)"; shot 8-wide-pick; tap "$(at word)"; tap "$(at ask)"
wait_log 'open float' || die "float not opened in landscape"; sleep 14; shot 9-wide-float
capture flip; tap "$(at flip)"; shot 8b-flipped
adb logcat -d -b crash | grep -q $PKG && die "app crashed"
echo "::notice::smoke passed"
