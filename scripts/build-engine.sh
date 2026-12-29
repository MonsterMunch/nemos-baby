#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to an installed Android NDK}"
REV=c7a2009584dce855eb7dece379010e89f1ceb521
SRC="$PWD/.engine"
if [[ ! -d "$SRC/.git" ]]; then git clone --branch nemotron-academia --single-branch https://github.com/shan18/llama.cpp.git "$SRC"; fi
git -C "$SRC" checkout --detach "$REV"
cmake -S "$SRC" -B "$SRC/build-android" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DGGML_NATIVE=OFF \
  -DGGML_OPENMP=OFF -DGGML_VULKAN=OFF -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod \
  -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_SERVER=ON \
  -DLLAMA_BUILD_TOOLS=ON -DLLAMA_BUILD_APP=OFF -DLLAMA_BUILD_UI=OFF \
  -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_OPENSSL=OFF -DLLAMA_CURL=OFF
cmake --build "$SRC/build-android" --target llama-server -j 4
DEST=app/src/main/jniLibs/arm64-v8a
mkdir -p "$DEST"
install -m 755 "$SRC/build-android/bin/llama-server" "$DEST/libdory.so"
mkdir -p app/src/main/assets
cp "$SRC/LICENSE" app/src/main/assets/llama.cpp-LICENSE.txt
