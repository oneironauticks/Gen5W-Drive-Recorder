#!/system/bin/sh
# After the APK is installed: copy the maps on the stick into the app.
# Any country: a file at the top of the stick named <id>.map, where <id> is on the app's own list (maps.txt, written by drive.py).
# Toolbox only: this unit has no head, sed or awk. Never fails the install: without a map the app still records,
# and its map screen can copy the same file later.
APP=@APP_ID@
LOG=/data/nemesis/logs/$APP; mkdir -p $LOG; exec >>$LOG/install.log 2>&1
echo "== install"
DIR=/data/data/$APP/files/maps
UID_=
while read p u rest; do [ "$p" = "$APP" ] && UID_=$u; done < /data/system/packages.list

free_mb() {
	set -- $(df /data)           # Filesystem Size Used Free Blksize /data <size> <used> <free> <block>
	n=${9%?}; d=${n#*.}; [ "$d" = "$n" ] && d=0; d=${d%${d#?}}
	case "$9" in
		*G) echo $(( ${n%%.*} * 1024 + d * 102 )) ;;
		*M) echo ${n%%.*} ;;
		*K) echo 0 ;;
		*) echo 999999 ;;        # not readable: let cp and the check below decide
	esac
}
place() {                        # place <file on the stick> <name>
	from=$1; to="${DIR:?}/${2:?}"; tmp="${DIR:?}/${2:?}.usb"
	# A map the car already has may be newer (downloaded over Wi-Fi): leave it alone.
	[ -s "$to" ] && { echo "$2: already in the car"; return; }
	grep -q "mapsforge binary OSM" "$from" || { echo "$2: not a map"; return; }
	set -- "$2" $(ls -l "$from")        # <name> <perm> <user> <group> <size> ...
	mb=${5%??????}                      # cut, not divided: a big map does not fit this shell's 32-bit numbers
	[ $(free_mb) -lt $(( ${mb:-0} + 100 )) ] && { echo "$1: not enough space"; return; }
	cp "$from" "$tmp"
	a=$(md5 "$from"); b=$(md5 "$tmp")
	if [ -n "$a" ] && [ "${a%% *}" = "${b%% *}" ]; then
		mv "$tmp" "$to"
		chown $UID_:$UID_ "$to"; chmod 0600 "$to"
		echo "$1: placed"
	else
		rm -f "${DIR:?}/${1:?}.usb"; echo "$1: copy failed"
	fi
}
if [ -n "$UID_" ]; then
	mkdir -p $DIR
	found=
	for f in /storage/usb*/*.map; do
		[ -s "$f" ] || continue
		n=${f##*/}
		grep -qxF -e "${n%.map}" ./maps.txt || { echo "$n: not on the list of maps"; continue; }
		found=1; place "$f" "$n"
	done
	[ -n "$found" ] || echo "no map: put <id>.map at the top of the stick, or get it in the app over Wi-Fi"
	chown $UID_:$UID_ /data/data/$APP/files $DIR
	chmod 0771 /data/data/$APP/files; chmod 0700 $DIR
else
	echo "app not installed"
fi
# A freshly installed app gets no boot broadcast until it ran once. This is the same start as at boot, screen stays as it is.
# Not "am broadcast": this unit answers it with a NullPointerException.
/system/bin/am startservice -n "$APP/com.oneironauticks.driverecorder.RecorderService"
exit 0
