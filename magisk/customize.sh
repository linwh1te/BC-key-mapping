# Sourced by the Magisk module installer, not run as a standalone script.
[ "$ARCH" = arm64 ] || abort "This module requires an ARM64 device."
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/bin/keymap" 0 0 0755
ui_print "Samsung Book Cover keymap: start automatically after boot."
ui_print "If another mapper is active, stop it before enabling this module."
