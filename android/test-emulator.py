#!/usr/bin/env python3
"""Exercise JSON -> Shizuku UserService -> native key events on an emulator only.

Prerequisites: debug APK installed; Shizuku started, authorized, and mapping
service enabled. Registers a fake Book Cover and uses isolated event capture.
Never accepts a real-device serial. Restores the emulator's JSON afterwards.
"""
import json
import re
import select
import subprocess
import sys
import time
from pathlib import Path

if len(sys.argv) not in (2,3) or not sys.argv[1].startswith("emulator-") or (len(sys.argv)==3 and sys.argv[2]!="--reconnect"):
    raise SystemExit("usage: test-emulator.py emulator-SERIAL [--reconnect] (real tablets are refused)")
serial=sys.argv[1]
reconnect=len(sys.argv)==3
def adb(*args, input=None, check=True):
    return subprocess.run(["adb","-s",serial,*args],input=input,text=True,capture_output=True,check=check,timeout=20)
if adb("shell","getprop ro.kernel.qemu").stdout.strip() != "1":
    raise SystemExit("Refusing non-emulator target")
if "Book Cover Keyboard Slim (EF-DT730)" in adb("shell","dumpsys input").stdout:
    raise SystemExit("Test keyboard already present; stop it first")
if not adb("shell","pidof shizuku_server",check=False).stdout.strip():
    raise SystemExit("Start and authorize Shizuku, then enable the mapper on the emulator first")
old=adb("shell","run-as com.tinycraft.s8keymap cat files/keymap.json").stdout
capture_binary=Path(__file__).resolve().parent.parent / "build/capture_test"
if not capture_binary.is_file(): raise SystemExit("Build build/capture_test first")
adb("push",str(capture_binary),"/data/local/tmp/s8-capture-test")
adb("shell","chmod 700 /data/local/tmp/s8-capture-test")

def config_for(target):
    return json.dumps({"version":1,"rules":[
        {"from":"KEY_ESC","type":"key","to":"KEY_CAPSLOCK"},
        {"from":"KEY_TAB","type":"tap_hold","tap":"KEY_TAB","hold":"KEY_LEFTALT"},
        {"from":"KEY_A","type":"key","to":target},
        {"from":"KEY_CAPSLOCK","type":"tap_hold","tap":"KEY_ESC","hold":"KEY_LEFTCTRL"},
    ]},indent=2)+"\n"

def write_config(text):
    # Rename a complete, validated file inside the emulator app's own sandbox.
    adb("shell","run-as com.tinycraft.s8keymap sh -c 'cat > files/keymap.json.test && mv files/keymap.json.test files/keymap.json'",input=text)

def mapper_pid(marker):
    for line in adb("shell","ps -A -o PID,CMDLINE").stdout.splitlines():
        if "/data/local/tmp/s8-keymap-shizuku/keymap-" in line and marker in line:
            return int(line.strip().split()[0])
    return None

def wait_for(predicate, description, timeout=30):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        value=predicate()
        if value: return value
        time.sleep(.3)
    raise RuntimeError("timed out waiting for "+description)

def virtual_present():
    return "s8-keymap output" in adb("shell","dumpsys input").stdout

desc=[0x05,0x01,0x09,0x06,0xA1,0x01,0x05,0x07,0x19,0xE0,0x29,0xE7,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x08,0x81,0x02,0x95,0x01,0x75,0x08,0x81,0x01,
      0x95,0x05,0x75,0x01,0x05,0x08,0x19,0x01,0x29,0x05,0x91,0x02,0x95,0x01,0x75,0x03,0x91,0x01,0x95,0x06,0x75,0x08,0x15,0x00,0x25,0x65,0x05,0x07,0x19,0x00,0x29,0x65,0x81,0x00,0xC0]
hid=None

def send(command):
    hid.stdin.write(json.dumps(command)+"\n"); hid.stdin.flush()

def capture_a(expected):
    cap=subprocess.Popen(["adb","-s",serial,"shell","timeout","3","/data/local/tmp/s8-capture-test"],stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,bufsize=1)
    try:
        readable,_,_=select.select([cap.stdout],[],[],8)
        line=cap.stdout.readline().strip() if readable else ""
        if line != "READY": raise RuntimeError("capture was not ready: "+repr(line))
        send({"id":1,"command":"report","report":[0,0,4,0,0,0,0,0]})
        time.sleep(.15)
        send({"id":1,"command":"report","report":[0,0,0,0,0,0,0,0]})
        rest,err=cap.communicate(timeout=8)
        events=[tuple(map(int,x.split(":"))) for x in rest.splitlines() if ":" in x]
        if events != [(expected,1),(expected,0)]:
            raise AssertionError(f"A expected {expected} down/up, observed {events}: {err}")
    finally:
        if cap.poll() is None: cap.terminate(); cap.wait(timeout=5)

try:
    write_config(config_for("KEY_B"))
    first=wait_for(lambda:mapper_pid("30,s,48"),"A→B native process")
    hid=subprocess.Popen(["adb","-s",serial,"shell","hid","-"],stdin=subprocess.PIPE,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,text=True,bufsize=1)
    send({"id":1,"command":"register","name":"Book Cover Keyboard Slim (EF-DT730)","vid":0x04e8,"pid":0xa035,"bus":"usb","descriptor":desc})
    wait_for(virtual_present,"virtual mapped keyboard")
    time.sleep(.5)
    capture_a(48)
    invalid='{"version":1,"rules":[{"from":"KEY_A","type":"key","to":"KEY_NOT_A_KEY"}]}\n'
    write_config(invalid)
    time.sleep(3)
    if mapper_pid("30,s,48") != first:
        raise AssertionError("invalid JSON replaced the last working mapper")
    if adb("shell","run-as com.tinycraft.s8keymap cat files/keymap.json").stdout != invalid:
        raise AssertionError("invalid local file was silently overwritten")
    capture_a(48)
    print("PASS: invalid JSON was preserved and did not replace the working mapper")
    write_config(config_for("KEY_C"))
    second=wait_for(lambda:mapper_pid("30,s,46"),"reloaded A→C native process")
    if second == first: raise AssertionError("native process was not reloaded")
    wait_for(virtual_present,"reconnected mapped keyboard")
    time.sleep(.5)
    capture_a(46)
    print("PASS: local JSON update restarted the Shizuku mapper and changed A→B to A→C")
    if reconnect:
        # This intentionally kills/restarts Shizuku on the disposable emulator only.
        shizuku_pid=int(adb("shell","pidof shizuku_server").stdout.strip())
        adb("shell",f"kill {shizuku_pid}")
        wait_for(lambda:not mapper_pid("30,s,46"),"mapper to exit with Shizuku")
        wait_for(lambda:not virtual_present(),"virtual keyboard to be released")
        apk=adb("shell","pm path moe.shizuku.privileged.api").stdout.strip().split(":",1)[1]
        starter=apk.rsplit("/",1)[0]+"/lib/arm64/libshizuku.so"
        adb("shell",starter)
        third=wait_for(lambda:mapper_pid("30,s,46"),"mapper auto-reconnect after Shizuku restart")
        if third == second: raise AssertionError("old native process unexpectedly survived")
        wait_for(virtual_present,"keyboard re-grab after Shizuku restart")
        time.sleep(.5)
        capture_a(46)
        print("PASS: Shizuku death released the keyboard and restart restored the mapping")
finally:
    if hid is not None:
        try: hid.stdin.close()
        except (BrokenPipeError,ValueError): pass
        try: hid.wait(timeout=8)
        except subprocess.TimeoutExpired: hid.terminate(); hid.wait(timeout=5)
    write_config(old)
