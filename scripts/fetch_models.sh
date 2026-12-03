#!/usr/bin/env bash
# Downloads the offline voice model (Kokoro-82M, int8, multi-language: English + Hindi)
# and the sherpa-onnx Android native libraries into the app module.
set -euo pipefail

SHERPA_VERSION="2.0.3"
MODEL="kokoro-int8-multi-lang-v1_0"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP="$ROOT/app/src/main"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

ASSETS="$APP/assets/kokoro"
if [ ! -f "$ASSETS/model.int8.onnx" ]; then
  echo "Downloading $MODEL ..."
  curl -fSL -o "$TMP/model.tar.bz2" \
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$MODEL.tar.bz2"
  tar xjf "$TMP/model.tar.bz2" -C "$TMP"
  mkdir -p "$ASSETS"
  cp "$TMP/$MODEL/model.int8.onnx" "$TMP/$MODEL/voices.bin" "$TMP/$MODEL/tokens.txt" "$TMP/$MODEL/LICENSE" "$ASSETS/"
fi

if [ ! -f "$APP/jniLibs/arm64-v8a/libsherpa-onnx-jni.so" ]; then
  echo "Downloading sherpa-onnx $SHERPA_VERSION Android libraries ..."
  curl -fSL -o "$TMP/android.tar.bz2" \
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$SHERPA_VERSION/sherpa-onnx-v$SHERPA_VERSION-android.tar.bz2"
  tar xjf "$TMP/android.tar.bz2" -C "$TMP"
  for abi in arm64-v8a armeabi-v7a; do
    mkdir -p "$APP/jniLibs/$abi"
    cp "$TMP/jniLibs/$abi/libsherpa-onnx-jni.so" "$TMP/jniLibs/$abi/libonnxruntime.so" "$APP/jniLibs/$abi/"
  done
fi
echo "Done."
