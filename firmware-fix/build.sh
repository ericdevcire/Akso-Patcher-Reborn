#!/bin/bash
# Rebuild the Akso firmware with the SD card fixes (src/), using the firmware
# sources and the GCC 8 toolchain shipped in Akso.app. The app is not modified.
# Output: build/axoloti.{bin,elf,map} and firmware.patch (diff against the app).
# usage: firmware-fix/build.sh [/path/to/Akso.app]
set -euo pipefail
APP="${1:-/Applications/Akso.app}"
HERE="$(cd "$(dirname "$0")" && pwd)"
RES="$APP/Contents/Resources"
EXT="$RES/external"
GCC="$EXT/gcc-arm/mac/gcc-arm-none-eabi-8-2019-q3-update/bin"
[ -d "$RES/firmware" ] || { echo "firmware not found: $RES/firmware" >&2; exit 1; }
[ -x "$GCC/arm-none-eabi-gcc" ] || { echo "toolchain not found: $GCC" >&2; exit 1; }

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
cp -R "$RES/firmware" "$TMP/orig"
cp -R "$RES/firmware" "$TMP/firmware"
(cd "$HERE/src" && find . -type f) | while read -r f; do cp "$HERE/src/$f" "$TMP/firmware/$f"; done

cd "$TMP/firmware"
rm -rf build && mkdir -p build/obj build/lst
PATH="$GCC:$PATH" make external="$EXT" -j8 > "$TMP/build.log" 2>&1 || { tail -30 "$TMP/build.log"; exit 1; }
grep -E '^ +(flash0|ram0a|ram1):' "$TMP/build.log" || true

mkdir -p "$HERE/build"
for f in axoloti.bin axoloti.elf axoloti.map; do cp "build/$f" "$HERE/build/$f"; done

# Readable diff of the changes, against the app's firmware.
cd "$TMP"
: > "$HERE/firmware.patch"
(cd "$HERE/src" && find . -type f | sort) | while read -r f; do
  f="${f#./}"
  diff -uN "orig/$f" "firmware/$f" --label "a/firmware/$f" --label "b/firmware/$f" >> "$HERE/firmware.patch" || true
done
echo "OK: $HERE/build/axoloti.bin ($(wc -c < "$HERE/build/axoloti.bin" | tr -d ' ') bytes)"
