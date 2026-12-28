#!/system/bin/sh
# Gen5W Drive Recorder log: writes the app's lines of the system log to files while the unit runs, because the log ring
# only holds a minute or two. Toolbox-only sh.
# Lines: the app's own tags, Screen = errors of the page, AndroidRuntime = crashes (any app), DEBUG = native crashes.
# The app never logs a position. A new tag in the app must be added here.
export PATH=/sbin:/vendor/bin:/system/sbin:/system/bin:/system/xbin${DRIVE_TEST:+:$PATH}
DIR=${DRIVE_LOGDIR:-/data/nemesis/logs/@APP_ID@}
mkdir -p "$DIR" 2>/dev/null
# 1 MB a file, 4 old files kept. -r1024 in one word: this unit's logcat takes the number only when attached
exec logcat -v time -f "$DIR/drive-log.txt" -r1024 -n 4 -s Recorder:D Vehicle:D MapTiles:D MapUpdate:D CarBridge:D Privacy:D Engine:D StockNight:D Drive:D Map:D Screen:D AndroidRuntime:E DEBUG:I '*:S'
