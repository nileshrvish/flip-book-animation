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
# ONNX Runtime for the on-phone image model (Java API). The voice engine needs its own
# libonnxruntime.so (1.28.2), so this copy is renamed to libonnxruntime_img.so and its JNI
# library is patched to load that name. Needs patchelf (pip install patchelf).
ORT_VERSION="1.32.0"
if [ ! -f "$APP/jniLibs/arm64-v8a/libonnxruntime_img.so" ] || [ ! -f "$ROOT/app/libs/onnxruntime-android-classes.jar" ]; then
  echo "Downloading ONNX Runtime $ORT_VERSION for Android ..."
  curl -fSL -o "$TMP/ort.aar" \
    "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/$ORT_VERSION/onnxruntime-android-$ORT_VERSION.aar"
  mkdir -p "$TMP/ort" "$ROOT/app/libs"
  (cd "$TMP/ort" && unzip -q ../ort.aar)
  cp "$TMP/ort/classes.jar" "$ROOT/app/libs/onnxruntime-android-classes.jar"
  for abi in arm64-v8a armeabi-v7a; do
    cp "$TMP/ort/jni/$abi/libonnxruntime.so" "$APP/jniLibs/$abi/libonnxruntime_img.so"
    cp "$TMP/ort/jni/$abi/libonnxruntime4j_jni.so" "$APP/jniLibs/$abi/libonnxruntime4j_jni.so"
    patchelf --set-soname libonnxruntime_img.so "$APP/jniLibs/$abi/libonnxruntime_img.so"
    patchelf --replace-needed libonnxruntime.so libonnxruntime_img.so "$APP/jniLibs/$abi/libonnxruntime4j_jni.so"
  done
fi
echo "Done."
