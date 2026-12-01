# S8+ Book Cover keyboard remapping (BC-key-mapping)

Rootless, device-specific remapping for **Book Cover Keyboard Slim (EF-DT730)** on the Galaxy Tab S8+ (`SM-X806C`, Android 16, bootloader locked, no root). It is separate from the typ-s8 input method and does not require an accessibility service. The standalone [Shizuku client](android/README.md) starts the native mapper using an already-running Shizuku service and reconnects when that service returns. Rootless Shizuku itself still needs to be started again after reboot or an `adbd` restart; this client does not start or implement ADB.

| Key | Action |
| --- | --- |
| Caps Lock tap | Escape |
| Caps Lock hold / chord | Left Ctrl |
| Escape | Caps Lock |
| Tab tap | Tab |
| Tab hold / chord | Left Alt |

A second key immediately activates the held modifier, even within the 20 ms hold threshold. A key held alone for 300 ms or longer is not emitted as a tap. `Tab+H/J/K/L` is **not** changed into arrows: it is ordinary Alt+H/J/K/L.

The shell process exclusively grabs only the named keyboard's Linux input device and forwards keys to a new uinput keyboard. This puts Ctrl and Alt through the actual Android input pipeline, so their state applies to normal physical-keyboard shortcuts. It preserves the physical keyboard's Linux key codes and Samsung vendor/product identity. No typed characters are logged.

The mapping is data-driven: the app keeps one local JSON file (`files/keymap.json`), and the UI, JSON import/export, and the native engine all use the same rules. See [android/README.md](android/README.md) for the JSON format.

## Native build and isolated tests

For the Shizuku app, follow [android/README.md](android/README.md). The commands below are for native development and testing, not the app's runtime.

Requirements: macOS, adb, Python 3, plus Zig (or Nix to obtain Zig). Android must expose `/dev/input/event*` and `/dev/uinput` to the adb shell user; this was checked on the target tablet, but is not guaranteed on other devices.

```sh
cd BC-key-mapping
chmod +x build.sh test-device.sh start.sh stop.sh
./build.sh          # also runs the local dual-role state-machine tests
./test-device.sh    # synthetic keyboard, isolated output, and parent-death test
```

The test refuses to run while a remapper instance is active. Disable the Shizuku client first, or use `./stop.sh` if the mapper was launched by the legacy adb script. If both USB and Wi-Fi ADB are attached, select the target with `ANDROID_SERIAL`. **On the tested One UI 8 / Android 16 tablet, unplugging USB caused Android to restart `adbd` and kill the remapper**, even though the process was started with `nohup`. Restarting `adbd` also killed a test process launched with `setsid`: its process is still in the `adbd` service cgroup. An ADB connection going away is not necessarily enough by itself; the observed trigger was the actual `adbd` restart. Restart the mapper using `./start.sh` when this happens. Starting over wireless ADB or retaining ADB over TCP might avoid a USB-triggered restart, but has not been validated on this device.

The remapper also stops on a tablet reboot and must then be restarted. While the process is running, it waits for the keyboard if detached and reattaches when it is reconnected. This is not guaranteed to run on the lock screen or survive the system killing the process.

For legacy adb-launched sessions, start with `./start.sh` and stop with `./stop.sh`; the latter checks the recorded PID's command line before sending a signal. For the Shizuku client, use its **停用** button instead. If the native process exits or crashes, the kernel releases the exclusive grab and the keyboard returns to its original behavior. The legacy startup log is `/data/local/tmp/s8-keymap.log`; it contains no typed keys.

The remapper intentionally passes only `EV_KEY` events through; it is specific to the inspected Samsung keyboard, whose other input event is `MSC_SCAN`. Other keyboard models, keyboard LEDs, and special vendor behavior must be tested independently. The keyboard's `Fn` is not remapped.
