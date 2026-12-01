#!/usr/bin/env python3
"""Exercise the real evdev/uinput path without sending test keys to Android apps.

Requires the s8-keymap and s8-capture-test binaries in /data/local/tmp.
Do not run alongside the production remapper: the test capture grabs its output.
"""
import json
import select
import subprocess
import sys
import time


def adb(*args):
    return subprocess.run(["adb", *args], text=True, check=True, capture_output=True).stdout


desc = [0x05,0x01,0x09,0x06,0xA1,0x01,0x05,0x07,0x19,0xE0,0x29,0xE7,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x08,0x81,0x02,0x95,0x01,0x75,0x08,0x81,0x01,
        0x95,0x05,0x75,0x01,0x05,0x08,0x19,0x01,0x29,0x05,0x91,0x02,0x95,0x01,0x75,0x03,0x91,0x01,0x95,0x06,0x75,0x08,0x15,0x00,0x25,0x65,0x05,0x07,0x19,0x00,0x29,0x65,0x81,0x00,0xC0]
cmd = [dict(id=1, command="register", name="s8-keymap test input", vid=0x1209, pid=0x7302, bus="usb", descriptor=desc)]

def report(keys=(), mod=0, delay=10):
    cmd.append(dict(id=1, command="report", report=[mod, 0, *keys, *([0]*(6-len(keys)))]))
    cmd.append(dict(id=1, command="delay", duration=delay))

mode = sys.argv[1] if len(sys.argv) > 1 else "default"
if mode == "default":
    config_arg = ""
    # Caps tap; fast Caps+C; fast Tab+H; Esc; overlapping physical Ctrl and Caps;
    # Caps held alone below the tap cutoff; Caps held alone beyond the cutoff.
    report([57]); report(delay=60)
    report([57], delay=5); report([57,6]); report([57]); report(delay=60)
    report([43], delay=5); report([43,11]); report([43]); report(delay=60)
    report([41]); report(delay=60)
    report(mod=1); report([57], mod=1, delay=30); report([57]); report([57,6]); report([57]); report(delay=60)
    report([57], delay=50); report(delay=60)
    # Android's `hid` schedules against a shared timeline and may catch up after
    # a delayed handler. Use a generous margin over the 300ms tap cutoff.
    report([57], delay=1000); report(delay=300)
    expected = [
        (1,1),(1,0), (29,1),(46,1),(46,0),(29,0),
        (56,1),(35,1),(35,0),(56,0), (58,1),(58,0),
        (29,1),(46,1),(46,0),(29,0), (29,1),(29,0),(1,1),(1,0), (29,1),(29,0),
    ]
elif mode == "custom":
    # A→B, D→Hangeul, Caps tap→Esc / hold→right Ctrl. The overlapping
    # physical B and mapped A must not release B until both are released.
    config_arg = " --map-config 'v1;30,s,48;32,s,122;58,d,1,97'"
    report([4]); report(delay=70)
    report([5]); report([5,4]); report([4]); report(delay=70)
    report([7]); report(delay=70)
    report([57]); report(delay=70)
    report([57],delay=5); report([57,6]); report([57]); report(delay=300)
    expected = [(48,1),(48,0), (48,1),(48,0), (122,1),(122,0),
                (1,1),(1,0), (97,1),(46,1),(46,0),(97,0)]
elif mode == "passthrough":
    config_arg = " --map-config 'v1'"
    report([57]); report(delay=70); report([41]); report(delay=70); report([43]); report(delay=300)
    expected = [(58,1),(58,0),(1,1),(1,0),(15,1),(15,0)]
else:
    raise SystemExit("usage: test_device.py [default|custom|passthrough]")

# Keep the production mapper's advisory lock for the entire test. Unlike
# pidof, this also detects renamed Shizuku-launched executables, and prevents a
# production mapper from starting while the capture owns the test output.
# Android's mksh closes descriptors above 2 on exec; use stderr for the lock.
lock_cmd = "umask 077; exec 2<>/data/local/tmp/s8-keymap.lock; flock -n 2 || exit 1; echo LOCKED; IFS= read -r x || :"
lock = subprocess.Popen(["adb", "shell", lock_cmd], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, bufsize=1)
source = capture = None
try:
    ready, _, _ = select.select([lock.stdout], [], [], 10)
    line = lock.stdout.readline().strip() if ready else ""
    if line != "LOCKED":
        raise RuntimeError("Stop the production s8-keymap before the isolated device test.")
    adb("shell", "rm -f /data/local/tmp/s8-keymap-test.log; nohup /data/local/tmp/s8-keymap --test-name 's8-keymap test input'" + config_arg + " >/data/local/tmp/s8-keymap-test.log 2>&1 </dev/null &")
    source = subprocess.Popen(["adb", "shell", "hid", "-"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    # Register only; do not submit any keystrokes until both grabs are confirmed.
    source.stdin.write((json.dumps(cmd[0]) + "\n").encode())
    source.stdin.flush()
    capture = subprocess.Popen(["adb", "shell", "/data/local/tmp/s8-capture-test"], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, bufsize=1)
    ready, _, _ = select.select([capture.stdout], [], [], 10)
    line = capture.stdout.readline().strip() if ready else ""
    if line != "READY":
        raise RuntimeError(f"could not safely capture test keyboard: {line!r}")
    # If the daemon fails to grab the input, do not let the test emit any keys.
    deadline = time.monotonic() + 3
    while time.monotonic() < deadline:
        log = adb("shell", "cat /data/local/tmp/s8-keymap-test.log")
        if "keyboard grabbed; mapping active" in log:
            break
        time.sleep(0.1)
    else:
        raise RuntimeError(f"test keyboard not grabbed: {log}")
    source.stdin.write(("\n".join(json.dumps(c) for c in cmd[1:]) + "\n").encode())
    source.stdin.close()
    source.wait(timeout=15)
    if source.returncode:
        raise RuntimeError(f"hid failed: {source.stderr.read()!r}")
    rest, err = capture.communicate(timeout=12)
    if capture.returncode:
        raise RuntimeError(f"capture failed: {err}")
    observed = [tuple(map(int, line.split(":"))) for line in rest.splitlines() if ":" in line]
    if observed != expected:
        raise AssertionError(f"expected {expected}\nobserved {observed}")
    print("Android evdev/uinput integration test passed:", mode, len(observed), "key events")
finally:
    if source and source.poll() is None:
        source.terminate(); source.wait(timeout=5)
    if capture and capture.poll() is None:
        capture.terminate(); capture.wait(timeout=5)
    # The test lock is held only by the test daemon; do not stop production.
    subprocess.run(["adb", "shell", "pkill -f '^/data/local/tmp/s8-keymap --test-name s8-keymap test input' || true"], capture_output=True)
    if lock.stdin:
        lock.stdin.close()
    try:
        lock.wait(timeout=5)
    except subprocess.TimeoutExpired:
        lock.terminate(); lock.wait(timeout=5)
