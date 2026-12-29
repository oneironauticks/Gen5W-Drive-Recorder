#!/system/bin/sh
# NEMESIS runs this both before an update and before an uninstall. Removing the app deletes the trip records and the map,
# so do it only when this surely is an uninstall. When in doubt the app stays.
APP=@APP_ID@
# The command line of the installer tells which it is. Its folder for unpacking does not: it can be left over from an update that a power cut stopped.
BY=/proc/$PPID/cmdline
grep -q -e --update -e usb-install $BY && exit 0
grep -q -e uninstall -e wipe $BY || exit 0
/system/bin/pm uninstall $APP
# Not removed: say so, and the package stays on the list to try again. NEMESIS shows the last line. The maps stay too.
[ -d /data/data/$APP ] && { echo "the app could not be removed, try again"; exit 1; }
# The maps on the large partition: Android does not know about them.
rm -r "/oem_data/${APP:?}" 2>/dev/null
exit 0
