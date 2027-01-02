#!/bin/bash
set -x
P=shop.fileboxbd.backup; OUT=$PWD/filmout; mkdir -p $OUT
grant() { adb shell appops set --uid $P MANAGE_EXTERNAL_STORAGE allow; adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell dumpsys deviceidle whitelist +$P; }
look() { adb shell am broadcast -a com.android.systemui.demo -e command enter; adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1000; adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false; adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4; adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false; }
walk() { timeout $2 adb shell am instrument -w -e class shop.fileboxbd.autobackup.Film#$1 $P.test/androidx.test.runner.AndroidJUnitRunner; }
adb wait-for-device; adb root; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure show_ime_with_hard_keyboard 0; adb shell settings put global sysui_demo_allowed 1; adb shell settings put global auto_time 0
for i in $(seq 1 60); do adb shell "mkdir -p /sdcard/DCIM && touch /sdcard/DCIM/.t && rm /sdcard/DCIM/.t" && break; sleep 3; done; sleep 10
for d in $(ls seed); do adb push seed/$d /sdcard/ | tail -1; done
adb shell "mkdir -p /sdcard/.fake-telegram /sdcard/film; echo 700 > /sdcard/.fake-telegram/slow"
adb install -r wa.apk; adb install -r -g $(ls app/build/outputs/apk/debug/*universal*.apk); adb install -r $(ls app/build/outputs/apk/androidTest/debug/*.apk); grant; sleep 40; look
walk start 700
NOW=$(date +%s)
for d in 9 7 6 4 3 2 1; do adb shell date @$((NOW - d * 86400)); adb shell "echo $d >> /sdcard/Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt14"; walk chatCopy 200; done
adb shell date @$(date +%s); look
walk rest 1100
adb logcat -d | grep FileBoxTest | tail -100 > $OUT/log.txt
adb pull /sdcard/film $OUT/; adb shell rm -rf /sdcard/film
adb shell pm clear $P; adb shell rm -rf /sdcard/DCIM /sdcard/Study /sdcard/Documents /sdcard/Download /sdcard/Movies; adb shell "echo 250 > /sdcard/.fake-telegram/slow"; grant; look
walk newPhone 400
adb pull /sdcard/film/12-newphone.mp4 $OUT/film/; adb logcat -d | grep FileBoxTest | tail -60 >> $OUT/log.txt; ls -la $OUT/film
exit 0
