#!/usr/bin/env bash
set -euo pipefail
cd /tmp
archive=bangla-model.tar.bz2
curl --fail --location --retry 3 --connect-timeout 30 --max-time 900 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09.tar.bz2 -o "$archive"
echo '1bc89d81ee33ba7ddef8454736aeeb55e3cc1593274272485c6da342202b4b18  bangla-model.tar.bz2' | sha256sum -c
tar xjf "$archive"
dir=/tmp/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09
# Normalize upstream sample without requiring ffmpeg or external packages.
python3 - <<'PYCODE'
import array, sys, wave
src_path = '/tmp/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09/test_wavs/0.wav'
with wave.open(src_path, 'rb') as src:
    assert src.getnchannels() == 1 and src.getsampwidth() == 2, 'Expected mono 16-bit WAV'
    rate = src.getframerate()
    samples = array.array('h'); samples.frombytes(src.readframes(src.getnframes()))
    if sys.byteorder != 'little': samples.byteswap()
out = array.array('h')
for i in range(len(samples) * 16000 // rate):
    x = i * rate / 16000
    j = int(x); f = x - j
    out.append(int(samples[j] * (1-f) + samples[min(j+1, len(samples)-1)] * f))
if sys.byteorder != 'little': out.byteswap()
with wave.open('/tmp/bn-test.wav', 'wb') as dst:
    dst.setnchannels(1); dst.setsampwidth(2); dst.setframerate(16000); dst.writeframes(out.tobytes())
PYCODE
