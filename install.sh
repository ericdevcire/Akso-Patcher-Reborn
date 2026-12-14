#!/bin/bash
# Installs (or removes) the Akso fixes.
#
# usage:
#   ./install.sh              installs everything (application + libraries)
#                             (if Akso.app is missing, downloads the original app
#                             from this project's GitHub Release first)
#   ./install.sh --app        application only (akso-fix.jar, quarantine)
#   ./install.sh --libs       libraries only (fixes + REBORN objects in Factory)
#   ./install.sh --jre        replaces the bundled Java 11 with Temurin 21 (x86_64, Metal rendering)
#   ./install.sh --jre-restore puts the original Java 11 back
#   ./install.sh --firmware   installs the firmware with the SD card fixes in the app
#                             (then flash it from Akso: it offers the update on connect)
#   ./install.sh --firmware-restore puts the original firmware back in the app
#   ./install.sh --uninstall  removes akso-fix.jar, restores Java and reverts the library changes
#
# Variables: AKSO_APP (default /Applications/Akso.app), AKSO_LIB (default ~/Library/Akso)
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
APP="${AKSO_APP:-/Applications/Akso.app}"
LIB="${AKSO_LIB:-$HOME/Library/Akso}"
RES="$APP/Contents/Resources"
BRANCH="3.0.1"
# Replacement JRE: fixed version and checksum (https://adoptium.net).
JRE_URL="https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jre_x64_mac_hotspot_21.0.13.1_2.tar.gz"
JRE_SHA256="10cee6ba4cd83fd4613a3f0bb3ef9dddd68c68d5f3ccfcc7e456707c9e1eafe0"
# Original Akso 3.0.1 app (macOS), kept in this project's GitHub Release in case
# Zrna Research's download disappears. Same app, minus ST's STM32CubeProgrammer.
APP_URL="https://github.com/ericdevcire/Akso-Patcher-Reborn/releases/download/akso-3.0.1/Akso-3.0.1-macOS.zip"
APP_SHA256="7b74bc88d6a0a6cd991b072e4f80ee161c56a5a0f915618e3b55ceda00944373"
# Default install location of ST's STM32CubeProgrammer (needed only for DFU firmware flashing).
STPROG="/Applications/STMicroelectronics/STM32Cube/STM32CubeProgrammer/STM32CubeProgrammer.app"
MODE="${1:---all}"

say() { printf '\033[1m%s\033[0m\n' "$*"; }
die() { printf 'Error: %s\n' "$*" >&2; exit 1; }

if pgrep -x Akso >/dev/null; then die "Akso is running: quit it first."; fi

download_app() {
  say "Akso.app not found: downloading the original app (~340 MB) from this project's Release"
  local tmp; tmp="$(mktemp -d)"
  curl -fL --progress-bar -o "$tmp/akso.zip" "$APP_URL" || { rm -rf "$tmp"; die "download failed: $APP_URL"; }
  echo "$APP_SHA256  $tmp/akso.zip" | shasum -a 256 -c - >/dev/null || { rm -rf "$tmp"; die "wrong SHA-256 checksum"; }
  ditto -x -k "$tmp/akso.zip" "$tmp/x"
  [ -d "$tmp/x/Akso.app" ] || { rm -rf "$tmp"; die "unexpected archive"; }
  mkdir -p "$(dirname "$APP")"
  ditto "$tmp/x/Akso.app" "$APP"
  rm -rf "$tmp"
  echo "  original Akso app installed in $APP"
}

link_stprog() {
  # The DFU firmware upload script expects ST's programmer inside the app.
  local dst="$RES/external/STM32CubeProgrammer/mac/STM32CubeProgrammer.app"
  [ -e "$dst" ] && return
  if [ -d "$STPROG" ]; then
    mkdir -p "$(dirname "$dst")"
    ln -s "$STPROG" "$dst"
    echo "  STM32CubeProgrammer linked for DFU firmware upload"
  else
    echo "  note: STM32CubeProgrammer not found. Only needed to flash the firmware over DFU:"
    echo "        install it from st.com, then run ./install.sh --app again."
  fi
}

install_app() {
  [ -d "$APP" ] || download_app
  [ -d "$APP" ] || die "application not found: $APP"
  say "Application: $APP"
  # Akso is not signed: without this, macOS refuses to open it.
  xattr -dr com.apple.quarantine "$APP" 2>/dev/null || true
  # macOS 10.14+ silently feeds zeros from all audio inputs (mic & external interfaces)
  # unless NSMicrophoneUsageDescription is declared in Contents/Info.plist.
  local plist="$APP/Contents/Info.plist"
  if [ -f "$plist" ] && ! /usr/libexec/PlistBuddy -c "Print :NSMicrophoneUsageDescription" "$plist" >/dev/null 2>&1; then
    /usr/libexec/PlistBuddy -c "Add :NSMicrophoneUsageDescription string 'Akso needs audio input access for Live (Host) mode.'" "$plist"
    echo "  NSMicrophoneUsageDescription added to Info.plist (for Host Audio Input)"
  fi
  cp "$HERE/app-fix/akso-fix.jar" "$RES/akso-fix.jar"
  rm -rf "$RES/akso-fix-src" "$RES/akso-fix-src.java"
  cp -R "$HERE/app-fix/src" "$RES/akso-fix-src"
  link_stprog
  if grep -q '"akso-fix.jar"' "$RES/config.json"; then
    echo "  config.json already loads akso-fix.jar"
  else
    [ -f "$RES/config.json.orig" ] || cp "$RES/config.json" "$RES/config.json.orig"
    # akso-fix.jar must come before Axoloti.jar on the classpath to replace the original classes.
    sed -i '' 's/"Axoloti.jar"/"akso-fix.jar",\
    "Axoloti.jar"/' "$RES/config.json"
    grep -q '"akso-fix.jar"' "$RES/config.json" || die "could not modify config.json"
    echo "  akso-fix.jar added to the classpath (backup: config.json.orig)"
  fi
  # Ad-hoc sign the outer bundle (without --deep, preserving the bundled JRE's own signature)
  # so macOS TCC can identify org.zrna.akso and prompt for Microphone / Audio Input access
  # instead of rejecting kTCCServiceMicrophone with errSecCSUnsigned (-67062).
  codesign --force --sign - "$APP" 2>/dev/null \
    && echo "  Akso.app ad-hoc signed (required by macOS TCC for Host Audio Input)" \
    || echo "  warning: codesign failed; macOS may block Host Audio Input"
}

ensure_repo() {
  local r="$1"
  if [ ! -d "$LIB/$r/.git" ]; then
    say "Cloning $r ($BRANCH)"
    mkdir -p "$LIB"
    # HTTP/1.1: cloning over HTTP/2 often fails on these large repositories.
    if git -c http.version=HTTP/1.1 clone -b "$BRANCH" "https://github.com/zrna-research/$r.git" "$LIB/$r"; then
      return
    fi
    rm -rf "$LIB/$r"
    # Offline, or the upstream repository is gone: use the full copy bundled in
    # this repository (it already contains the fixes).
    [ -d "$HERE/libraries/$r/objects" ] || die "could not clone $r, and no full copy of it in libraries/"
    say "Clone failed: installing $r from the copy in libraries/$r"
    cp -R "$HERE/libraries/$r" "$LIB/$r"
    # Akso expects a git repository on branch $BRANCH.
    git -C "$LIB/$r" init -q -b "$BRANCH"
    git -C "$LIB/$r" add -A
    git -C "$LIB/$r" -c user.name=akso-fix -c user.email=akso-fix@localhost commit -q -m "$r $BRANCH with Akso fixes (from Akso-Patcher-Reborn)"
  fi
}

install_libs() {
  for r in akso-factory akso-community; do
    ensure_repo "$r"
    local p="$HERE/libraries/$r.patch"
    if git -C "$LIB/$r" apply --check "$p" 2>/dev/null; then
      git -C "$LIB/$r" apply "$p"
      echo "  $r: fixes applied"
    elif git -C "$LIB/$r" apply -R --check "$p" 2>/dev/null; then
      echo "  $r: fixes already present"
    else
      die "$r: the patch does not apply (modified repository or other version). See README."
    fi
  done
  # Added Reborn objects: installed directly into akso-factory/objects/ (no REBORN folder on disk;
  # the virtual "Reborn" folder is provided inside the node selector UI).
  # Also remove legacy REBORN and aksofix folders if present.
  rm -rf "$LIB/akso-community/objects/aksofix" "$LIB/akso-factory/objects/REBORN"
  cp -R "$HERE/objects/factory/." "$LIB/akso-factory/objects/"
  echo "  Reborn objects installed in Factory ($LIB)"
  # Also mirror into ~/Music/Akso if the user configured Akso's library directory there.
  if [ "$LIB" != "$HOME/Music/Akso" ] && [ -d "$HOME/Music/Akso/akso-factory/objects" ]; then
    rm -rf "$HOME/Music/Akso/akso-factory/objects/REBORN"
    cp -R "$HERE/objects/factory/." "$HOME/Music/Akso/akso-factory/objects/"
    echo "  Reborn objects mirrored in $HOME/Music/Akso/akso-factory"
  fi
  # NAM models and IRs converted by tools/nam2akso.py live in $LIB/nam (kept on uninstall).
  mkdir -p "$LIB/nam"
  cp "$HERE/objects/nam/"*.h "$LIB/nam/"
  echo "  NAM example model installed in $LIB/nam"
}

install_jre() {
  [ -d "$RES/jre" ] || die "JRE not found: $RES/jre"
  if grep -q 'JAVA_VERSION="21' "$RES/jre/release" 2>/dev/null; then
    echo "  Temurin 21 already installed"; return
  fi
  say "Downloading Temurin 21 (x86_64, ~42 MB)"
  local tmp; tmp="$(mktemp -d)"
  curl -fsSL -o "$tmp/jre.tar.gz" "$JRE_URL"
  echo "$JRE_SHA256  $tmp/jre.tar.gz" | shasum -a 256 -c - >/dev/null || { rm -rf "$tmp"; die "wrong SHA-256 checksum"; }
  mkdir "$tmp/x" && tar -xzf "$tmp/jre.tar.gz" -C "$tmp/x"
  local home; home="$(echo "$tmp"/x/*/Contents/Home)"
  [ -x "$home/bin/java" ] || { rm -rf "$tmp"; die "unexpected archive"; }
  # x86_64 required: libusb4java only exists as x86_64 on macOS.
  file "$home/bin/java" | grep -q x86_64 || { rm -rf "$tmp"; die "the JRE is not x86_64"; }
  [ -d "$RES/jre-11-orig" ] || mv "$RES/jre" "$RES/jre-11-orig"
  rm -rf "$RES/jre"
  ditto "$home" "$RES/jre"
  rm -rf "$tmp"
  echo "  Java 21 installed (original Java 11 kept in jre-11-orig)"
}

restore_jre() {
  [ -d "$RES/jre-11-orig" ] || { echo "  nothing to restore"; return; }
  rm -rf "$RES/jre"
  mv "$RES/jre-11-orig" "$RES/jre"
  echo "  original Java 11 restored"
}

# Firmware with the SD card fixes (firmware-fix/, see README). The app's files
# that change are saved once in firmware/akso-fix-orig/.
FW_SRC="sdcard.c pconnection.c Makefile cfg/mcuconf.h"
FW_BUILD="axoloti.bin axoloti.elf axoloti.map"

install_firmware() {
  local fw="$RES/firmware" orig="$RES/firmware/akso-fix-orig"
  [ -f "$HERE/firmware-fix/build/axoloti.bin" ] || die "firmware-fix/build/axoloti.bin missing: run firmware-fix/build.sh"
  if [ ! -d "$orig" ]; then
    mkdir -p "$orig/cfg" "$orig/build"
    for f in $FW_SRC; do cp "$fw/$f" "$orig/$f"; done
    for f in $FW_BUILD; do cp "$fw/build/$f" "$orig/build/$f"; done
  fi
  for f in $FW_SRC fatfs_diskio_akso.c; do cp "$HERE/firmware-fix/src/$f" "$fw/$f"; done
  for f in $FW_BUILD; do cp "$HERE/firmware-fix/build/$f" "$fw/build/$f"; done
  echo "  firmware with SD fixes installed in the app (original kept in firmware/akso-fix-orig)"
  echo "  next: connect the board in Akso and accept the firmware update"
}

restore_firmware() {
  local fw="$RES/firmware" orig="$RES/firmware/akso-fix-orig"
  [ -d "$orig" ] || { echo "  original firmware already in place"; return; }
  for f in $FW_SRC; do cp "$orig/$f" "$fw/$f"; done
  for f in $FW_BUILD; do cp "$orig/build/$f" "$fw/build/$f"; done
  rm -f "$fw/fatfs_diskio_akso.c"
  rm -rf "$orig"
  echo "  original firmware restored in the app"
  echo "  next: connect the board in Akso and accept the firmware update to flash it back"
}

uninstall() {
  if [ -f "$RES/config.json.orig" ]; then
    mv "$RES/config.json.orig" "$RES/config.json"
  else
    sed -i '' '/"akso-fix.jar",/d' "$RES/config.json"
  fi
  rm -rf "$RES/akso-fix.jar" "$RES/akso-fix-src" "$RES/akso-fix-src.java"
  restore_firmware
  restore_jre
  echo "  application restored"
  for r in akso-factory akso-community; do
    local p="$HERE/libraries/$r.patch"
    if [ -d "$LIB/$r/.git" ] && git -C "$LIB/$r" apply -R --check "$p" 2>/dev/null; then
      git -C "$LIB/$r" apply -R "$p"; echo "  $r: fixes removed"
    fi
  done
  rm -rf "$LIB/akso-factory/objects/REBORN" "$LIB/akso-community/objects/aksofix"
  (cd "$HERE/objects/factory" && find . -type f ! -name '.DS_Store' -print0) | while IFS= read -r -d '' f; do
    rm -f "$LIB/akso-factory/objects/${f#./}"
  done
  rm -rf "$LIB/akso-factory/objects/nam"
  echo "  Reborn objects removed"
  for f in "$HERE/objects/nam/"*.h; do rm -f "$LIB/nam/$(basename "$f")"; done
  rmdir "$LIB/nam" 2>/dev/null || echo "  your converted NAM models are kept in $LIB/nam"
}

case "$MODE" in
  --all)       install_app; install_libs ;;
  --app)       install_app ;;
  --libs)      install_libs ;;
  --jre)         install_jre ;;
  --jre-restore) restore_jre ;;
  --firmware)  install_firmware ;;
  --firmware-restore) restore_firmware ;;
  --uninstall) uninstall ;;
  *)           sed -n '2,17p' "$0"; exit 1 ;;
esac
say "Done."
