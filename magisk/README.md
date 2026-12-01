# Experimental Magisk module (not installed)

This module is an **untested-on-rooted-device** alternative to the adb-shell launcher. If Magisk is already installed, its late-start service runs the same `keymap` binary independently of `adbd`, restarts it if it exits, and starts it after each reboot. The binary itself waits for the named Samsung Book Cover keyboard to appear. Disable or remove the module in Magisk and reboot to restore the original keyboard.

Build the ZIP on the Mac:

```sh
cd BC-key-mapping
./build-magisk.sh
# build/s8-keymap-magisk.zip
```

Building does not root, install, or alter the tablet. The ZIP can be copied to the tablet and installed using the Magisk app **only after** root has been obtained and the user has explicitly accepted the risks. Stop any adb-launched mapper before installing to avoid competing for the keyboard.

**Root is not currently installed on the tested SM-X806C.** Unlocking a Samsung bootloader generally wipes user data, and booting modified firmware can irreversibly trip the Knox warranty bit, impacting Knox, Secure Folder and Samsung Pay. On One UI 8, availability of OEM unlocking varies; this device's ability to unlock has not been verified. Back up data and independently verify the exact model, firmware, bootloader state and official Magisk instructions before making any change.

Not yet verified: Magisk SELinux access to the input/uinput devices on this firmware; keyboard behavior after boot, detach/reconnect, adbd restart, and screen lock. Do not describe this module as working until those tests pass on the rooted tablet.
