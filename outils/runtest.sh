#!/bin/bash
# usage: runtest.sh outdir file...
out="$1"; shift
mkdir -p "$out"
for f in "$@"; do
  n=$(echo "$f" | sed "s#$HOME/Library/Akso/##; s#[/ ]#_#g")
  log="$out/$n.log"
  ( cd /Applications/Akso.app/Contents/MacOS && ./Akso -runTest "$f" > "$log" 2>&1 )
  if grep -q 'Done compiling patch' "$log"; then st=OK
  elif grep -q 'PATCH FAILED' "$log"; then st=FAIL
  else st=UNKNOWN; fi
  mem=$(grep -E '^INFOS: +(SRAM|SRAM3|CCMSRAM|SDRAM):' "$log" | awk '{printf "%s%s%s ", $2,$3,$4}')
  echo "$st	$n	$mem"
done
