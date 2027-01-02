#!/bin/bash
# 仮想Androidで、いかちゃんのタップからAIを開くところまでを確かめる。
set -u
# 仮想端末が返事をしなくなっても、テスト全体が止まらないようにする
# 固まったら shots/frozen を残して終える（ワークフローが新しい仮想端末でやり直す）
adb() {
  local t=40; [ "$1" = install ] && t=120
  timeout -k 5 $t "$(type -P adb)" "$@" </dev/null; local r=$?
  if [ $r = 124 ] || [ $r = 137 ]; then touch shots/frozen; echo "::warning::emulator froze: adb $*" >&2; trap - EXIT; kill $$; exit 1; fi
  return $r
}
PKG=io.github.junichiro999222.kaeru; CODE=io.github.junichiro999222.ika; OUT=shots; mkdir -p $OUT; rm -f $OUT/frozen
$(type -P adb) logcat -s 'IKA:*' > $OUT/ika.txt 2>/dev/null </dev/null & LOG=$!
trap 'adb logcat -d > $OUT/logcat.txt; kill $LOG' EXIT
die() { echo "::error::$1"; adb exec-out screencap -p > $OUT/fail.png; adb logcat -d | grep -E 'IKA|AndroidRuntime' | tail -25 | sed 's/^/::error::/'; exit 1; }
wait_log() { for _ in $(seq 40); do L=$(adb logcat -d -s IKA:* | grep -E "$1" | tail -1); [ -n "$L" ] && { echo "$L"; return 0; }; sleep .5; done; return 1; }
at() { wait_log "IKA *: $1 [0-9]" | sed -E "s/.*: $1 ([0-9]+) ([0-9]+).*/\1 \2/"; }
shot() { adb exec-out screencap -p > $OUT/$1.png; }
tap() { adb shell input tap $1; sleep .6; }
# ほかのアプリの「応答していません」がタップを奪わないようにする（自分のフリーズは最後にログで調べる）
adb shell settings put global hide_error_dialogs 1
# テスト用の端末は動きがオフなので、ひとことがはねる様子を撮るためにオンにする
adb shell settings put global animator_duration_scale 1
settings() { adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 2; }
capture() { adb logcat -c; adb shell input tap $IKA_AT; wait_log 'panel words=' || die "no words read ($1)"; wait_log 'shut [0-9]' >/dev/null; }
adb shell settings put system user_rotation 0; adb uninstall $PKG >/dev/null 2>&1; adb logcat -c
# 公開中の版に上書きできるか（同じ鍵で署名されているか）
if gh release download -p ika.apk -O prev.apk --clobber && adb install prev.apk >/dev/null; then
  if adb install -r "$1" >/dev/null; then echo "::notice::updated over $(gh release view --json tagName -q .tagName)"; else echo "::warning::cannot update over the published version"; fi
  adb uninstall $PKG >/dev/null
fi
adb install -r "$1" || die "install"
adb shell am start -W -n $PKG/$CODE.MainActivity; sleep 2; shot 1-setup
adb shell input swipe 540 1900 540 700 400; sleep 1; shot 1b-sizes; adb shell input swipe 540 700 540 2200 300; adb shell input swipe 540 700 540 2200 300
adb logcat -c
adb shell settings put secure enabled_accessibility_services $PKG/$CODE.IkaService
adb shell settings put secure accessibility_enabled 1
IKA_AT=$(at squid); [ -n "$IKA_AT" ] || die "squid did not appear"
adb shell am force-stop com.android.settings; settings; shot 1c-squid
# ✕に落とすと終了し、アプリを開くと戻る
set -- $(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1 | tr x ' '); D=$(adb shell wm density | grep -oE '[0-9]+' | tail -1); W=$1; H=$2; S=$((56*D/160))
adb logcat -c; (adb shell input swipe $IKA_AT $((W/2)) $((H/2)) 2500) & sleep 1.5; shot 2a-drag; wait $!; sleep 1
adb logcat -d -s IKA:* | grep -q quit && die "quit without reaching the bin"
# はらうと、指を離した場所より先まで進んで止まる
set -- $(at rest); [ -n "${2:-}" ] || die "squid did not rest"; X=$1; adb logcat -c; adb shell input swipe $1 $2 $(($1+150)) $2 100
wait_log 'glide from' || die "did not glide"; set -- $(at rest); echo "::notice::glided to $1 from finger $((X+150))"; [ "$1" -gt $((X+200)) ] && [ "$1" -lt $W ] || die "glide distance"; shot 2a2-glided
(adb shell input swipe $1 $2 $((W/2)) $((H-110*D/160)) 1500) & sleep 1.2; shot 2b-bin; wait $!
wait_log 'quit' || die "drop on bin did not quit"; shot 2c-gone
adb shell am start -W -n $PKG/$CODE.MainActivity >/dev/null; IKA_AT=$(at squid); [ -n "$IKA_AT" ] || die "squid did not come back"; sleep 1; shot 2d-main
# ロック画面では消え、解除すると戻る
settings; adb logcat -c; adb shell locksettings set-pin 1234 >/dev/null; adb shell input keyevent SLEEP; wait_log ' locked' || die "did not hide on screen off"; sleep 1
adb shell input keyevent WAKEUP; sleep 2; shot 2e-lock
adb shell dumpsys window windows | grep -A12 'kaeru' | grep -q 'isVisible=true' && echo "::warning::a window is visible on the lock screen"
adb shell wm dismiss-keyguard; sleep 1; adb shell input text 1234; adb shell input keyevent ENTER; wait_log 'unlocked' || die "did not come back after unlock"; sleep 1; shot 2f-unlocked
adb shell locksettings clear --old 1234 >/dev/null
# 長押しで設定
settings; adb shell input swipe $IKA_AT $IKA_AT 1000; sleep 2
adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -q MainActivity || die "long press did not open settings"
# 日本語の画面も単語ごとに選べる（自分の設定画面で確かめる）
capture japanese; N=$(wait_log 'panel words=' | sed -E 's/.* ja=([0-9]+).*/\1/'); echo "::notice::japanese words $N"; shot 2g-japanese; [ "${N:-0}" -ge 15 ] || die "japanese not read"
set -- $(at word); adb shell input swipe $1 $2 $(($1+450)) $(($2+20)) 600; sleep .5; shot 2h-japanese-pick; tap "$(at shut)"
adb shell input swipe 540 1900 540 500 400; sleep 1; shot 2i-notes
settings; capture float; ASK=$(at ask)
tap "$(at word)"; shot 3-pick
B=$(at bar); set -- $B; adb shell input swipe $1 $2 $1 $(($2-900)) 400; sleep .5; shot 3b-bar-moved
set -- $ASK; tap "$1 $(($2-900))"
wait_log 'open float' || die "float not opened"; wait_log 'loaded ' >/dev/null || die "ChatGPT not loaded"; for i in 1 2 3 4 5; do shot 4-busy$i; done; sleep 12; shot 4-float
wait_log 'seated' >/dev/null || die "squid did not move into the bar"
wait_log 'state ready' || echo "::warning::answer did not finish"; wait_log 'show "answer' >/dev/null || wait_log 'show "answer' >/dev/null || die "did not scroll to the answer"; sleep 1; shot 4a-ready
set -- $(at grip); adb shell input swipe $1 $2 $(($1-250)) $(($2-250)) 500; wait_log 'resized' || die "resize not saved"; sleep 1
set -- $(at title); adb shell input swipe $1 $2 $(($1+100)) $(($2-400)) 500; sleep 1; shot 4b-moved
# キーボードをよける（下に戻してから入力欄を触る）
set -- $(at title); adb shell input swipe $1 $2 $1 $(($2+600)) 500; sleep 1.5
tap "$(at composer)"; wait_log 'keyboard [1-9]' || { shot 4c-keyboard; die "window did not avoid the keyboard"; }; sleep 1.5; shot 4c-keyboard
adb shell input tap $((W/2)) 250; sleep 2
# 最小化すると細長いタブになり、動かせて、元に戻る
P=$(at fold); adb logcat -c; tap "$P"; wait_log 'IKA *: folded' || die "did not fold"; sleep 1; shot 5a-folded
set -- $(at close); [ $1 -gt $((W*85/100)) ] && [ $2 -gt $((H*85/100)) ] || die "tab is not at the bottom right ($1 $2)"
set -- $(at title); adb shell input swipe $1 $2 $(($1-150)) $(($2-500)) 500; sleep 1.5; shot 5b-folded-moved
P=$(at fold); adb logcat -c; tap "$P"; wait_log 'unfolded' || die "did not unfold"; sleep 1; shot 5c-unfolded
# 帯の中のいかちゃんから続けて質問しても、✕で閉じてから質問しても、同じ会話に続く
again() { tap "$(at word)"; tap "$(at ask)"; for _ in 1 2 3; do wait_log "same chat users=$1" && break; done; sleep 2; shot $2; adb logcat -d -s IKA:* | grep -q "same chat users=$1" || die "not the same chat ($2)"; }
HOME_AT=$IKA_AT; IKA_AT=$(at seat); capture from-bar; shot 6a-over-float; again 2 6b-second
P=$(at close); adb logcat -c; tap "$P"; wait_log 'home' || die "squid did not come home"; sleep 1; shot 6c-closed
# 「チャットをひらく」は、何も選ばなくても開き、質問を送らず、前の会話が残っている
IKA_AT=$HOME_AT; capture chat-only; tap "$(at talk)"; wait_log 'chat only' || die "chat did not open alone"; wait_log 'seated' >/dev/null || die "squid did not move into the bar (chat only)"; sleep 4; shot 6c2-chat-only
adb logcat -d -s IKA:* | grep -q 'state busy' && die "chat only sent a question"
P=$(at close); adb logcat -c; tap "$P"; wait_log 'home' || die "squid did not come home"; sleep 1
capture after-close; again 3 6d-third
# ↻ で新しく始まり、続けて質問できる
P=$(at again); adb logcat -c; tap "$P"; wait_log 'restart' || die "did not restart"; wait_log 'state ready' || wait_log 'state ready' || die "ChatGPT did not come back"; sleep 1; shot 6e-restarted
IKA_AT=$(at seat); capture after-restart; again 1 6f-after-restart
# 歯車で設定
IKA_AT=$(at seat); capture gear; tap "$(at set)"; sleep 1
adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -q MainActivity || die "gear did not open settings"
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 2; settings
adb logcat -c; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$CODE.IkaService
IKA_AT=$(at squid); capture landscape; tap "$(at word)"; shot 7a-wide-pick; tap "$(at ask)"
wait_log 'open float' || die "float not opened in landscape"; sleep 12; shot 7b-wide-float
# はじめて開くときも、質問なしで ChatGPT が出て、そのあと質問できる
adb shell settings put system user_rotation 0; sleep 2; settings
adb logcat -c; adb shell settings put secure enabled_accessibility_services '""'; sleep 1; adb shell settings put secure enabled_accessibility_services $PKG/$CODE.IkaService
IKA_AT=$(at squid); capture chat-first; shot 8a-buttons; tap "$(at talk)"; wait_log 'chat only' || die "chat did not open alone (first)"
wait_log 'state ready' || wait_log 'state ready' || die "ChatGPT did not load (chat only)"; sleep 2; shot 8b-chat-first
IKA_AT=$(at seat); capture chat-first-ask; again 1 8c-first-ask
grep -q "IKA .*: resend" $OUT/ika.txt && echo "::notice::an unsent question was sent again"
adb logcat -d -b crash | grep -q $PKG && die "app crashed"
adb logcat -d -b events | grep am_anr | grep -q $PKG && die "app froze"
echo "::notice::smoke passed"
