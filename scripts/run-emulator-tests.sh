#!/usr/bin/env bash
set -euo pipefail
step() {
    local label="$1"; shift
    echo "Running $label"
    if "$@" > /tmp/pa-setup.log 2>&1; then cat /tmp/pa-setup.log
    else
        python3 -c "import sys; print('::error::Setup step '+sys.argv[1]+' failed: '+open('/tmp/pa-setup.log').read()[-6000:].replace('%','%25').replace('\\n','%0A').replace('\\r','%0D'))" "$label"
        exit 1
    fi
}
step assemble ./gradlew assembleDebug --stacktrace
step install adb install -r app/build/outputs/apk/debug/app-debug.apk
step create-temp adb shell mkdir -p /data/local/tmp/pa-bn-model
for f in encoder.onnx decoder.onnx joiner.onnx tokens.txt; do
    step "push-$f" adb push "/tmp/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09/$f" "/data/local/tmp/pa-bn-model/$f"
done
step push-audio adb push /tmp/bn-test.wav /data/local/tmp/pa-bn.wav
step create-model-dir adb shell run-as com.personalassistant.debug mkdir -p no_backup/speech/bn-2026-02-09
for f in encoder.onnx decoder.onnx joiner.onnx tokens.txt; do
    step "copy-$f" adb shell run-as com.personalassistant.debug cp "/data/local/tmp/pa-bn-model/$f" "no_backup/speech/bn-2026-02-09/$f"
done
step copy-audio adb shell run-as com.personalassistant.debug cp /data/local/tmp/pa-bn.wav files/bn-test.wav
./gradlew connectedDebugAndroidTest --stacktrace > /tmp/android-test.log 2>&1 || { tail -120 /tmp/android-test.log; exit 1; }
python3 -c "import glob,xml.etree.ElementTree as E; cases=[c for p in glob.glob('app/build/outputs/androidTest-results/connected/**/*.xml',recursive=True) for c in E.parse(p).getroot().iter('testcase') if c.get('name')=='bundledFixtureTranscribesLocallyWithoutAnApiKey']; assert cases and all(c.find('skipped') is None and c.find('failure') is None and c.find('error') is None for c in cases), 'Real Bengali model test missing or skipped'"
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.personalassistant.debug/com.personalassistant.MainActivity > /tmp/app-launch.log 2>&1
sleep 10
adb shell pidof com.personalassistant.debug >> /tmp/app-launch.log 2>&1 || { adb logcat -d > /tmp/app-logcat.log; exit 1; }
adb shell dumpsys activity activities >> /tmp/app-launch.log 2>&1
