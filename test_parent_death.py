#!/usr/bin/env python3
"""Test the mapper's Shizuku-parent death cleanup on an attached Android device.

Requires /data/local/tmp/s8-keymap to exist. Uses a nonexistent keyboard name,
so it does not grab or inject into a real keyboard. Honors ANDROID_SERIAL.
"""
import subprocess


def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, capture_output=True, text=True)

bad = adb("shell", "S8_KEYMAP_PARENT_PID=1 /data/local/tmp/s8-keymap --test-name s8-parent-test", check=False)
assert bad.returncode != 0 and "invalid S8_KEYMAP_PARENT_PID" in bad.stderr, (bad.returncode, bad.stderr)
wrong = adb("shell", "S8_KEYMAP_PARENT_PID=999999 /data/local/tmp/s8-keymap --test-name s8-parent-test", check=False)
assert wrong.returncode != 0 and "mapper parent is no longer alive" in wrong.stderr, (wrong.returncode, wrong.stderr)

script = """export S8_KEYMAP_PARENT_PID=$$
/data/local/tmp/s8-keymap --test-name s8-parent-test >/data/local/tmp/s8-parent-test.log 2>&1 </dev/null &
echo $!:$$
sleep 3
"""
parent = subprocess.Popen(["adb", "shell", script], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
try:
    pid_text, ppid_text = parent.stdout.readline().strip().split(":")
    pid, ppid = int(pid_text), int(ppid_text)
    stat = adb("shell", f"cat /proc/{pid}/stat").stdout
    actual_parent = int(stat.split()[3])
    assert actual_parent == ppid, f"unexpected child parent: {actual_parent} != {ppid}"
    assert parent.wait(timeout=10) == 0
    exists = adb("shell", f"test -d /proc/{pid}", check=False)
    assert exists.returncode != 0, f"mapper {pid} survived its UserService parent"
    log = adb("shell", "cat /data/local/tmp/s8-parent-test.log").stdout
    assert "waiting for keyboard: s8-parent-test" in log, log
    print("Parent-death test passed: mapper exited when its shell parent exited.")
finally:
    if parent.poll() is None:
        parent.terminate()
        parent.wait(timeout=5)
    adb("shell", "rm -f /data/local/tmp/s8-parent-test.log", check=False)
