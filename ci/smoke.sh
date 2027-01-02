#!/bin/bash
# Opens the release APK and looks whether the login page comes up.
set -x
P=shop.fileboxbd.backup; mkdir -p smoke
adb wait-for-device; adb shell settings put global hide_error_dialogs 1; sleep 30
adb install -r $(ls app/build/outputs/apk/release/*universal*.apk) || exit 1
adb logcat -c; adb shell monkey -p $P -c android.intent.category.LAUNCHER 1
for i in $(seq 1 30); do sleep 4; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml smoke/u.xml; grep -q "কোড পাঠান" smoke/u.xml && break; done
adb exec-out screencap -p > smoke/opened.png
adb logcat -d -b crash > smoke/crash.txt; adb logcat -d | grep -E "fileboxbd|tdjni|DLTD" | tail -100 > smoke/log.txt
grep -q "কোড পাঠান" smoke/u.xml
