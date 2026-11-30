#!/usr/bin/env bash
set -euo pipefail
cd /tmp
archive=bangla-model.tar.bz2
curl --fail --location --retry 3 --connect-timeout 30 --max-time 900 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09.tar.bz2 -o "$archive"
echo '1bc89d81ee33ba7ddef8454736aeeb55e3cc1593274272485c6da342202b4b18  bangla-model.tar.bz2' | sha256sum -c
tar xjf "$archive"
dir=/tmp/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09
# Normalize upstream sample to the exact 16 kHz, 16-bit mono WAV used by the app.
ffmpeg -y -loglevel error -i "$dir/test_wavs/0.wav" -ar 16000 -ac 1 -c:a pcm_s16le /tmp/bn-ffmpeg.wav
python3 - <<'PY'
import wave
with wave.open('/tmp/bn-ffmpeg.wav', 'rb') as src:
    frames = src.readframes(src.getnframes())
with wave.open('/tmp/bn-test.wav', 'wb') as dst:
    dst.setnchannels(1); dst.setsampwidth(2); dst.setframerate(16000); dst.writeframes(frames)
PY
