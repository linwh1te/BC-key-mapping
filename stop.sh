#!/usr/bin/env bash
set -euo pipefail
adb shell <<'EOF'
pid=$(cat /data/local/tmp/s8-keymap.pid 2>/dev/null || true)
case "$pid" in ''|*[!0-9]*) echo 'No saved s8-keymap PID.'; exit 0;; esac
if [ ! -r "/proc/$pid/cmdline" ]; then
    rm -f /data/local/tmp/s8-keymap.pid
    echo 's8-keymap is not running.'
    exit 0
fi
cmd=$(tr '\000' ' ' < "/proc/$pid/cmdline")
case "$cmd" in
    '/data/local/tmp/s8-keymap'|'/data/local/tmp/s8-keymap ') ;;
    *) echo "PID $pid is not the production s8-keymap process; refusing to kill it." >&2; exit 1;;
esac
kill "$pid"
rm -f /data/local/tmp/s8-keymap.pid
echo "Stopped s8-keymap ($pid); the original keyboard resumes."
EOF
