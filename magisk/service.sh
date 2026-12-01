#!/system/bin/sh
# Magisk late_start service. It does not run in adbd's process/cgroup.
MODDIR=${0%/*}
LOG="$MODDIR/keymap.log"

# Wait for the input stack to settle; never block the boot itself.
while [ "$(getprop sys.boot_completed)" != 1 ]; do
    [ -e "$MODDIR/disable" ] && exit 0
    [ -e "$MODDIR/remove" ] && exit 0
    sleep 2
done

# The mapper reattaches keyboards itself. Restart it if it unexpectedly exits.
while [ ! -e "$MODDIR/disable" ] && [ ! -e "$MODDIR/remove" ]; do
    if [ -f "$LOG" ] && [ "$(wc -c < "$LOG")" -gt 262144 ]; then mv -f "$LOG" "$LOG.old"; fi
    echo "$(date '+%Y-%m-%d %H:%M:%S') starting s8-keymap" >> "$LOG"
    "$MODDIR/bin/keymap" >> "$LOG" 2>&1
    status=$?
    echo "$(date '+%Y-%m-%d %H:%M:%S') s8-keymap exited ($status)" >> "$LOG"
    sleep 3
done
