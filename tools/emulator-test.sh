#!/usr/bin/env bash
# Runs instrumented tests; failures become GitHub annotations.
set -uo pipefail
adb shell settings put global window_animation_scale 0
adb logcat -c
gradle --stacktrace connectedDebugAndroidTest > instrumented.log 2>&1
status=$?
adb logcat -d -s Veltrix:* AndroidRuntime:E TestRunner:* > logcat.log || true
if [ "$status" -ne 0 ]; then
  {
    grep -hE -A40 '<failure' app/build/outputs/androidTest-results/connected/debug/*.xml 2>/dev/null | head -c 2500
    grep -E -A3 'What went wrong|^e:| FAILED|There (was|were)' instrumented.log | head -c 700
    grep -E 'Veltrix|FATAL|Caused by|Exception' logcat.log | tail -30 | head -c 1500
  } > summary.txt
  echo "::error title=instrumented::$(sed -e 's/%/%25/g' summary.txt | awk '{printf "%s%%0A",$0}')"
fi
exit "$status"
