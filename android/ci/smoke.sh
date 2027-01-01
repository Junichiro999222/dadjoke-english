#!/bin/bash
# 仮想Androidで、いかちゃんのタップからAIを開くところまでを確かめる。
set -u
# 仮想端末が返事をしなくなっても、テスト全体が止まらないようにする
adb() { timeout -k 5 90 "$(type -P adb)" "$@" </dev/null; local r=$?; [ $r = 124 ] && echo "::warning::adb timed out: $*" >&2; return $r; }
PKG=io.github.junichiro999222.kaeru; OUT=shots; mkdir -p $OUT
trap 'adb logcat -d > $OUT/logcat.txt' EXIT
die() { echo "::error::$1"; adb exec-out screencap -p > $OUT/fail.png; adb logcat -d | grep -E 'KAERU|AndroidRuntime' | tail -25 | sed 's/^/::error::/'; exit 1; }
wait_log() { for _ in $(seq 40); do L=$(adb logcat -d -s KAERU:* | grep -E "$1" | tail -1); [ -n "$L" ] && { echo "$L"; return 0; }; sleep .5; done; return 1; }
at() { wait_log "KAERU *: $1 [0-9]" | sed -E "s/.*: $1 ([0-9]+) ([0-9]+).*/\1 \2/"; }
shot() { adb exec-out screencap -p > $OUT/$1.png; }
tap() { adb shell input tap $1; sleep .6; }
# ほかのアプリの「応答していません」がタップを奪わないようにする（自分のフリーズは最後にログで調べる）
adb shell settings put global hide_error_dialogs 1
settings() { adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 2; }
capture() { adb logcat -c; adb shell input tap $FROG; wait_log 'panel words=' || die "no words read ($1)"; wait_log 'shut [0-9]' >/dev/null; }
adb shell settings put system user_rotation 0; adb uninstall $PKG >/dev/null 2>&1; adb logcat -c
adb install -r "$1" || die "install"
adb shell am start -W -n $PKG/.MainActivity; sleep 2; shot 1-setup
adb shell input swipe 540 1900 540 700 400; sleep 1; shot 1b-sizes; adb shell input swipe 540 700 540 2200 300; adb shell input swipe 540 700 540 2200 300
dest() { adb logcat -c; adb shell am start -W -n $PKG/.MainActivity >/dev/null; tap "$(at to$1)"; }
adb logcat -c
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.FrogService
adb shell settings put secure accessibility_enabled 1
FROG=$(at squid); [ -n "$FROG" ] || die "squid did not appear"
adb shell am force-stop com.android.settings; settings; shot 1c-squid
# ✕に落とすと終了し、アプリを開くと戻る
set -- $(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' '); D=$(adb shell wm density | grep -oE '[0-9]+' | tail -1); W=$1; H=$2; S=$((56*D/160))
adb logcat -c; (adb shell input swipe $FROG $((W/2)) $((H/2)) 2500) & sleep 1.5; shot 2a-drag; wait $!; sleep 1
adb logcat -d -s KAERU:* | grep -q quit && die "quit without reaching the bin"
set -- $((W/2)) $((H/2)); (adb shell input swipe $1 $2 $((W/2)) $((H-110*D/160)) 1500) & sleep 1.2; shot 2b-bin; wait $!
wait_log 'quit' || die "drop on bin did not quit"; shot 2c-gone
adb shell am start -W -n $PKG/.MainActivity >/dev/null; FROG=$(at squid); [ -n "$FROG" ] || die "squid did not come back"; sleep 1; shot 2d-main
# ロック画面では消え、解除すると戻る
settings; adb logcat -c; adb shell locksettings set-pin 1234 >/dev/null; adb shell input keyevent SLEEP; wait_log ' locked' || die "did not hide on screen off"; sleep 1
adb shell input keyevent WAKEUP; sleep 2; shot 2e-lock
adb shell dumpsys window windows | grep -A12 'kaeru' | grep -q 'isVisible=true' && echo "::warning::a window is visible on the lock screen"
adb shell wm dismiss-keyguard; sleep 1; adb shell input text 1234; adb shell input keyevent ENTER; wait_log 'unlocked' || die "did not come back after unlock"; sleep 1; shot 2f-unlocked
adb shell locksettings clear --old 1234 >/dev/null
# 長押しで設定
settings; adb shell input swipe $FROG $FROG 1000; sleep 2
adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -q MainActivity || die "long press did not open settings"
settings; capture float; ASK=$(at ask)
tap "$(at word)"; shot 3-pick
B=$(at bar); set -- $B; adb shell input swipe $1 $2 $1 $(($2-900)) 400; sleep .5; shot 3b-bar-moved
set -- $ASK; tap "$1 $(($2-900))"
wait_log 'open float' || die "float not opened"; wait_log 'loaded ' >/dev/null || die "ChatGPT not loaded"; sleep 12; shot 4-float
set -- $(at grip); adb shell input swipe $1 $2 $(($1-250)) $(($2-250)) 500; wait_log 'resized' || die "resize not saved"
set -- $(at title); adb shell input swipe $1 $2 $(($1+100)) $(($2-400)) 500; sleep 1; shot 4b-moved
capture over-float; shot 5-over-float; tap "$(at set)"; sleep 1
adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -q MainActivity || die "gear did not open settings"
dest 1; settings; capture web; tap "$(at word)"; tap "$(at ask)"; wait_log 'open web' || die "browser not opened"; sleep 2; adb shell am force-stop com.android.chrome
dest 3; settings; capture share; tap "$(at word)"; tap "$(at ask)"; wait_log 'open share app=false' || die "share not opened"; sleep 1; adb shell input keyevent BACK
dest 0; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 2; settings
adb logcat -c; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$PKG.FrogService
FROG=$(at squid); capture landscape; tap "$(at word)"; shot 6-wide-pick; tap "$(at ask)"
wait_log 'open float' || die "float not opened in landscape"; sleep 12; shot 7-wide-float
adb logcat -d -b crash | grep -q $PKG && die "app crashed"
adb logcat -d -b events | grep am_anr | grep -q $PKG && die "app froze"
echo "::notice::smoke passed"
