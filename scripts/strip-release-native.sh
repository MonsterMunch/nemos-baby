#!/usr/bin/env bash
# Strip the ARM64 executable before Android packaging. Store detached symbols outside app/.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the pinned Android NDK}"
bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
objcopy="$bin/llvm-objcopy"
strip="$bin/llvm-strip"
readelf="$bin/llvm-readelf"
engine=app/src/main/jniLibs/arm64-v8a/libdory.so
symbols=native-symbols
test -s "$engine"
mkdir -p "$symbols"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

entry() { "$readelf" -h "$1" | awk '/Entry point address:/ {print $NF}'; }
buildid() { "$readelf" -n "$1" | awk '/Build ID:/ {print $NF; exit}'; }
needed() { "$readelf" -d "$1" | grep -E '\(NEEDED\)|\(SONAME\)' || true; }

# Keep the executable itself usable and the symbols keyed to its exact ELF build.
before="$(stat -c '%s' "$engine")"
entry_before="$(entry "$engine")"
id_before="$(buildid "$engine")"
needed "$engine" > "$work/needed-before"
test -n "$entry_before"
"$objcopy" --only-keep-debug "$engine" "$symbols/libdory.so.debug"
test -s "$symbols/libdory.so.debug"
cp "$engine" "$work/libdory.so"
"$strip" --strip-unneeded "$work/libdory.so"
"$objcopy" --add-gnu-debuglink="$symbols/libdory.so.debug" "$work/libdory.so"
after="$(stat -c '%s' "$work/libdory.so")"
test "$after" -lt "$before"
test "$(entry "$work/libdory.so")" = "$entry_before"
test "$(buildid "$work/libdory.so")" = "$id_before"
needed "$work/libdory.so" > "$work/needed-after"
cmp "$work/needed-before" "$work/needed-after"
"$readelf" -SW "$work/libdory.so" > "$work/sections"
if grep -Eq '\.(debug_|zdebug_|symtab)([[:alnum:]_]*|[[:space:]])' "$work/sections"; then
    echo "Release engine still has debug or static symbol sections" >&2
    exit 1
fi
install -m 755 "$work/libdory.so" "$engine"
{
    printf 'Original bytes: %s\nStripped bytes: %s\nBuild ID: %s\nEntry: %s\n' "$before" "$after" "$id_before" "$entry_before"
    sha256sum "$engine" "$symbols/libdory.so.debug"
} | tee "$symbols/native-release-metadata.txt"
