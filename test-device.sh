#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
test -f build/keymap && test -f build/capture_test || ./build.sh
adb get-state >/dev/null
adb push build/keymap /data/local/tmp/s8-keymap-test-bin >/dev/null
adb push build/capture_test /data/local/tmp/s8-capture-test >/dev/null
# The test expects the normal executable path. Do not overwrite a running daemon.
if adb shell 'pidof s8-keymap' >/dev/null 2>&1; then
  echo 'Stop the running remapper with ./stop.sh before the device test.' >&2
  exit 1
fi
adb shell 'mv /data/local/tmp/s8-keymap-test-bin /data/local/tmp/s8-keymap; chmod 700 /data/local/tmp/s8-keymap /data/local/tmp/s8-capture-test'
python3 test_device.py default
python3 test_device.py custom
python3 test_device.py passthrough
python3 test_parent_death.py
