#!/system/bin/sh
SKIPUNZIP=0

if [ "$ARCH" != "arm64" ]; then
  abort "! Only arm64 devices are supported."
fi

ui_print "- Installing HomeTint HyperOS Zygisk module ($ARCH)"
set_perm_recursive "$MODPATH" 0 0 0755 0644
