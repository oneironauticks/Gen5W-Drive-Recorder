#!/system/bin/sh
# NEMESIS runs this both before an update and before an uninstall. Removing the app deletes the trip records and the map,
# so do it only when this surely is an uninstall. When in doubt the app stays.
APP=@APP_ID@
[ -e /data/local/tmp/nemesis/stage/$APP ] && exit 0                              # the new version is unpacked there: an update
grep -q -e uninstall -e wipe /proc/$PPID/cmdline || exit 0
/system/bin/pm uninstall $APP
exit 0
