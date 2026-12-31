#!/usr/bin/env bash
# Runs the on-device tests on the CI emulator, then collects screenshots and any crash into ui-out/.
set -u
# Offline on purpose: the app has to work without a connection, and tests shouldn't hit recipe sites.
adb shell svc wifi disable
adb shell svc data disable
adb shell mkdir -p /sdcard/Pictures/instaprep
adb logcat -G 16M
adb logcat -c
gradle connectedDebugAndroidTest --stacktrace > ui-test.log 2>&1
code=$?
tail -60 ui-test.log
mkdir -p ui-out
adb pull /sdcard/Pictures/instaprep/. ui-out/ || true
adb logcat -d -b crash > ui-out/crash.txt || true
adb logcat -d -v raw -s CalorieCheck:I > ui-out/calorie-check.txt || true
{ grep -E "^e: |FAILED|What went wrong|Exception|error:" ui-test.log; echo ----; tail -200 ui-test.log; } > ui-out/log.txt
find app/build/outputs/androidTest-results -name '*.xml' -exec cp {} ui-out/ \; || true
exit $code
