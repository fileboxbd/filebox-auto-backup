#!/bin/bash
# Runs the app on an emulator the way a person would. Telegram is replaced by a stand-in (debug build only).
set -x
P=shop.fileboxbd.backup; OUT=$PWD/shots; mkdir -p $OUT
grant() { adb shell appops set --uid $P MANAGE_EXTERNAL_STORAGE allow; adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell dumpsys deviceidle whitelist +$P; }
adb wait-for-device; adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell settings put global hide_error_dialogs 1 # the emulator's own launcher is slow at first
adb shell getprop ro.product.cpu.abilist
# The shared storage comes up a little after the phone itself.
for i in $(seq 1 60); do adb shell "mkdir -p /sdcard/DCIM && touch /sdcard/DCIM/.t && rm /sdcard/DCIM/.t" && break; sleep 3; done
sleep 10
for d in $(ls seed); do adb push seed/$d /sdcard/ | tail -2; done
WANT=$(find seed -type f | wc -l); HAVE=$(adb shell "find /sdcard/DCIM /sdcard/Documents /sdcard/Download /sdcard/Movies /sdcard/MyOddFolder /sdcard/Pictures /sdcard/Recordings /sdcard/Study /sdcard/Android/media/com.whatsapp -type f" | wc -l)
echo "files wanted $WANT, on the phone $HAVE"; [ "$HAVE" -ge "$WANT" ] || { echo "test files are missing"; exit 1; }
adb shell "am broadcast -a android.intent.action.MEDIA_MOUNTED -d file:///sdcard" >/dev/null
adb push wa.apk /data/local/tmp/wa.apk; adb install -r wa.apk
adb install -r -g $(ls app/build/outputs/apk/debug/*universal*.apk); adb install -r $(ls app/build/outputs/apk/androidTest/debug/*.apk)
grant
run() { adb logcat -c; timeout $2 adb shell am instrument -w -e class shop.fileboxbd.autobackup.$1 $P.test/androidx.test.runner.AndroidJUnitRunner | tee $OUT/$1.txt; adb logcat -d -b crash > $OUT/$1-crash.txt; adb logcat -d | grep -E "AndroidRuntime|FileBoxTest|FileBoxRestore|WM-Worker.*fileboxbd" | tail -400 > $OUT/$1-log.txt; adb pull /sdcard/Android/data/$P/files/shots $OUT/ ; }
run FirstPhone 1500
adb shell ls -la /sdcard/Android/media/com.whatsapp/WhatsApp/Databases "/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp\ Images" > $OUT/wa-after.txt
# A reset phone: app data and the phone's own files are gone, only "Telegram" is left.
adb shell pm clear $P; adb shell rm -rf /sdcard/DCIM /sdcard/Study /sdcard/Documents /sdcard/Download /sdcard/Movies; grant
run NewPhone 900
adb shell find /sdcard/DCIM /sdcard/Documents /sdcard/Download /sdcard/Study -type f > $OUT/after-restore.txt
( cd seed; find DCIM Documents Download Study -type f | sort | xargs -d '\n' sha256sum ) > $OUT/sha-before.txt
adb shell "cd /sdcard; find DCIM Documents Download Study -type f | sort | tr '\n' '\0' | xargs -0 sha256sum" > $OUT/sha-after.txt
diff <(sort -k2 $OUT/sha-before.txt) <(tr -d '\r' < $OUT/sha-after.txt | sort -k2) > $OUT/sha-diff.txt; echo "difference lines: $(wc -l < $OUT/sha-diff.txt)"
exit 0
