#!/usr/bin/env bash
set -euo pipefail
mkdir -p app/libs
file=app/libs/sherpa-onnx-2.0.3.aar
expected=4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50
if [[ -f "$file" ]] && echo "$expected  $file" | sha256sum -c --status; then exit 0; fi
tmp="$file.tmp"
trap 'rm -f "$tmp"' EXIT
curl --fail --location --retry 3 --connect-timeout 30 --max-time 600 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar -o "$tmp"
echo "$expected  $tmp" | sha256sum -c
mv "$tmp" "$file"
