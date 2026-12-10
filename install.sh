#!/bin/bash
# Installs (or removes) the Akso fixes.
#
# usage:
#   ./install.sh              installs everything (application + libraries)
#   ./install.sh --app        application only (akso-fix.jar, quarantine)
#   ./install.sh --libs       libraries only (fixes + aksofix objects)
#   ./install.sh --jre        replaces the bundled Java 11 with Temurin 21 (x86_64, Metal rendering)
#   ./install.sh --jre-restore puts the original Java 11 back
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
MODE="${1:---all}"

say() { printf '\033[1m%s\033[0m\n' "$*"; }
die() { printf 'Error: %s\n' "$*" >&2; exit 1; }

if pgrep -x Akso >/dev/null; then die "Akso is running: quit it first."; fi

install_app() {
  [ -d "$APP" ] || die "application not found: $APP"
  say "Application: $APP"
  # Akso is not signed: without this, macOS refuses to open it.
  xattr -dr com.apple.quarantine "$APP" 2>/dev/null || true
  cp "$HERE/app-fix/akso-fix.jar" "$RES/akso-fix.jar"
  rm -rf "$RES/akso-fix-src" "$RES/akso-fix-src.java"
  cp -R "$HERE/app-fix/src" "$RES/akso-fix-src"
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
}

ensure_repo() {
  local r="$1"
  if [ ! -d "$LIB/$r/.git" ]; then
    say "Cloning $r ($BRANCH)"
    mkdir -p "$LIB"
    # HTTP/1.1: cloning over HTTP/2 often fails on these large repositories.
    git -c http.version=HTTP/1.1 clone -b "$BRANCH" "https://github.com/zrna-research/$r.git" "$LIB/$r"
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
  # Added objects (patch/preset change by MIDI): aksofix folder of akso-community.
  rm -rf "$LIB/akso-community/objects/aksofix"
  cp -R "$HERE/objets/aksofix" "$LIB/akso-community/objects/aksofix"
  echo "  aksofix objects installed"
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

uninstall() {
  if [ -f "$RES/config.json.orig" ]; then
    mv "$RES/config.json.orig" "$RES/config.json"
  else
    sed -i '' '/"akso-fix.jar",/d' "$RES/config.json"
  fi
  rm -rf "$RES/akso-fix.jar" "$RES/akso-fix-src" "$RES/akso-fix-src.java"
  restore_jre
  echo "  application restored"
  for r in akso-factory akso-community; do
    local p="$HERE/libraries/$r.patch"
    if [ -d "$LIB/$r/.git" ] && git -C "$LIB/$r" apply -R --check "$p" 2>/dev/null; then
      git -C "$LIB/$r" apply -R "$p"; echo "  $r: fixes removed"
    fi
  done
  rm -rf "$LIB/akso-community/objects/aksofix"
  echo "  aksofix objects removed"
}

case "$MODE" in
  --all)       install_app; install_libs ;;
  --app)       install_app ;;
  --libs)      install_libs ;;
  --jre)         install_jre ;;
  --jre-restore) restore_jre ;;
  --uninstall) uninstall ;;
  *)           sed -n '2,14p' "$0"; exit 1 ;;
esac
say "Done."
