#!/usr/bin/env bash
# Debug APK only. Uses a nonexistent keyboard name, never grabs the real keyboard.
set -euo pipefail
adb get-state >/dev/null
adb shell 'apk=$(pm path com.tinycraft.s8keymap | head -1 | cut -d: -f2); [ -n "$apk" ] || exit 1; CLASSPATH="$apk" app_process /system/bin com.tinycraft.s8keymap.NativeSmoke "$apk"'
