#!/usr/bin/env bash
# Runs instrumented tests; failures become GitHub annotations.
set -uo pipefail
adb shell settings put global window_animation_scale 0
# Emulator system dialogs (first immersive-mode notice, slow System UI) cover the app and swallow touches.
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
adb logcat -c
gradle --stacktrace connectedDebugAndroidTest > instrumented.log 2>&1
status=$?
echo "--- screenshots"
adb logcat -d -s VShot:I -v raw
echo "--- end screenshots"
adb logcat -d -s Veltrix:* AndroidRuntime:E TestRunner:* > logcat.log || true
if [ "$status" -ne 0 ]; then
  {
    grep -hE -A40 '<failure' app/build/outputs/androidTest-results/connected/debug/*.xml 2>/dev/null | head -c 2500
    grep -E -A3 'What went wrong|^e:| FAILED|There (was|were)' instrumented.log | head -c 700
    grep -E 'Veltrix|FATAL|Caused by|Exception' logcat.log | tail -30 | head -c 1500
  } > summary.txt
  echo "::error title=instrumented::$(sed -e 's/%/%25/g' summary.txt | awk '{printf "%s%%0A",$0}')"
fi
if [ "$status" -ne 0 ]; then exit "$status"; fi

# Smoke test of the minified release build: it must start and Android must connect its service.
gradle -PemulatorAbi assembleRelease > release.log 2>&1 || { echo "::error title=release build::see release.log"; exit 1; }
adb uninstall id.veltrix.app >/dev/null 2>&1
adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -c
adb shell am start -W -n id.veltrix.app/.ui.MainActivity   # the only exported launcher screen
adb shell settings put secure enabled_accessibility_services id.veltrix.app/id.veltrix.app.target.VeltrixAccessibilityService
adb shell settings put secure accessibility_enabled 1
sleep 10
adb logcat -d -s Veltrix:* AndroidRuntime:E > release-logcat.log
echo "--- release logcat"; tail -40 release-logcat.log; echo "--- pid: $(adb shell pidof id.veltrix.app)"
if grep -q "FATAL EXCEPTION" release-logcat.log || ! grep -q "accessibility connected" release-logcat.log; then
  echo "::error title=release smoke::$(tail -20 release-logcat.log | head -c 3000 | tr '\n' ' ')"
  exit 1
fi
echo "--- memory (release, main screen)"
adb shell dumpsys meminfo id.veltrix.app | grep -E "TOTAL PSS|TOTAL:|Java Heap|Native Heap|Code:|Graphics" | head -12
echo "release smoke OK"
