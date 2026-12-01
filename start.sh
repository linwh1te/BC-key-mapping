#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
test -f build/keymap || ./build.sh
adb get-state >/dev/null
if adb shell 'pidof s8-keymap' >/dev/null 2>&1; then
  echo 's8-keymap is already running. Stop it before updating.' >&2
  exit 1
fi
adb push build/keymap /data/local/tmp/s8-keymap.new >/dev/null
adb shell 'mv /data/local/tmp/s8-keymap.new /data/local/tmp/s8-keymap; chmod 700 /data/local/tmp/s8-keymap; nohup /data/local/tmp/s8-keymap >/data/local/tmp/s8-keymap.log 2>&1 </dev/null & echo $! >/data/local/tmp/s8-keymap.pid'
sleep 1
adb shell 'pid=$(cat /data/local/tmp/s8-keymap.pid); kill -0 "$pid" && echo "s8-keymap started (PID $pid)" && cat /data/local/tmp/s8-keymap.log'
echo 'Note: on this tablet unplugging USB can restart adbd and stop this remapper.'
