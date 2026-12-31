#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set Android NDK path}"
REV=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
SRC="$PWD/.tinyasr"
if [[ ! -d "$SRC/.git" ]]; then
  git init "$SRC"
  git -C "$SRC" remote add origin https://github.com/dkaraush/tinyasr.git
fi
git -C "$SRC" fetch --depth=1 origin "$REV"
git -C "$SRC" checkout --detach --force FETCH_HEAD
test "$(git -C "$SRC" rev-parse HEAD)" = "$REV"
python3 scripts/tinyasr-confidence.py "$SRC"
TOOL="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$TOOL/aarch64-linux-android31-clang"
rustup target add aarch64-linux-android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC"
cargo build --manifest-path "$SRC/Cargo.toml" --lib --release --target aarch64-linux-android --features c-api
DEST="$PWD/app/src/main/jniLibs/arm64-v8a"
ASSETS="$PWD/app/src/main/assets/tinyasr"
mkdir -p "$DEST" "$ASSETS"
"$CC" -shared -O2 -fPIC -Wl,-z,max-page-size=16384 -Wl,--no-undefined -I"$SRC/include" scripts/tinyasr-jni.c "$SRC/target/aarch64-linux-android/release/libtinyasr.a" -ldl -llog -lm -latomic -o "$DEST/libnemo_asr.so"
# Model weights are pinned and fetched once by TinyAsrPacks at app runtime.
# Only the native engine and attribution assets belong in the APK.
cp "$SRC/LICENSE" "$ASSETS/LICENSE.txt"
curl -fL --retry 2 --max-time 60 https://raw.githubusercontent.com/snakers4/silero-vad/master/LICENSE -o "$ASSETS/Silero-LICENSE.txt"
printf '%s\n' 'TinyASR: https://github.com/dkaraush/tinyasr' 'Models: https://huggingface.co/TelegramMessenger/TinyASR' 'Silero VAD: https://github.com/snakers4/silero-vad (MIT)' > "$ASSETS/NOTICE.txt"
