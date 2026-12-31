#!/system/bin/sh
# After the APK is installed: copy the maps on the stick into the app.
# Any country: a file at the top of the stick named <id>.map, where <id> is on the app's own list (maps.txt, written by drive.py).
# Toolbox only: this unit has no head, sed or awk. Never fails the install: without a map the app still records,
# and its map screen can copy the same file later.
APP=@APP_ID@
LOG=/data/nemesis/logs/$APP; mkdir -p $LOG; exec >>$LOG/install.log 2>&1
echo "== install"
# For the guidance on the map (ClusterLog.java). First of all, because an app that already runs gets nothing from it
/system/bin/pm grant "$APP" android.permission.READ_LOGS
# Two folders for maps, as in MapFiles.java: a map goes to the storage chosen in the app (WANT), or else to the one with more room left. Both partitions are 1 GiB, and other software uses them too.
HOME_=/data/data/$APP/files/maps; KEEP_HOME=100          # MB left free there
BIG=/oem_data/$APP; KEEP_BIG=200
SET=/data/data/$APP/shared_prefs/map.xml; WANT=
for w in home:/data big:/oem_data; do [ -f $SET ] && grep -q "name=\"into\">${w#*:}<" $SET && WANT=${w%%:*}; done
UID_=
while read p u rest; do [ "$p" = "$APP" ] && UID_=$u; done < /data/system/packages.list

free_mb() {                      # free_mb </data or /oem_data>
	set -- $(df $1)              # Filesystem Size Used Free Blksize /data <size> <used> <free> <block>
	n=${9%?}; d=${n#*.}; [ "$d" = "$n" ] && d=0; d=${d%${d#?}}
	case "$9" in
		*G) echo $(( ${n%%.*} * 1024 + d * 102 )) ;;
		*M) echo ${n%%.*} ;;
		*K) echo 0 ;;
		*) echo 999999 ;;        # not readable: let cp and the check below decide
	esac
}
place() {                        # place <file on the stick> <name>
	from=$1
	# A map the car already has may be newer (downloaded over Wi-Fi): leave it alone.
	[ -s "$HOME_/$2" -o -s "$BIG/$2" ] && { echo "$2: already in the car"; return; }
	grep -q "mapsforge binary OSM" "$from" || { echo "$2: not a map"; return; }
	set -- "$2" $(ls -l "$from")        # <name> <perm> <user> <group> <size> ...
	mb=${5%??????}                      # cut, not divided: a big map does not fit this shell's 32-bit numbers
	[ "$mb" = "$5" ] && mb=0
	mb=$(( (${mb:-0} + 1) * 21 / 22 + 1 ))          # from millions of bytes to the MB of df, rounded up
	rm -f "${HOME_:?}/${1:?}.usb" "${BIG:?}/${1:?}.usb"          # left behind by a copy that was cut off
	DIR=$HOME_; room=$(( $(free_mb /data) - KEEP_HOME ))
	if [ -n "$BIG_OK" ] && [ "$WANT" != home ]; then
		other=$(( $(free_mb /oem_data) - KEEP_BIG ))
		if [ "$WANT" = big ] || [ $other -gt $room ]; then DIR=$BIG; room=$other; fi
	fi
	[ $room -ge $mb ] || { echo "$1: not enough space"; return; }
	to="${DIR:?}/${1:?}"; tmp="$to.usb"
	cp "$from" "$tmp"
	a=$(md5 "$from"); b=$(md5 "$tmp")
	if [ -n "$a" ] && [ "${a%% *}" = "${b%% *}" ]; then
		chown $UID_:$UID_ "$tmp"; chmod 0600 "$tmp"
		sync                        # first the content, then the name: a power cut must not leave half a map that looks installed
		mv "$tmp" "$to"
		echo "$1: placed in $DIR"
	else
		rm -f "${tmp:?}"; echo "$1: copy failed"
	fi
}
if [ -n "$UID_" ]; then
	mkdir -p $HOME_
	# Any app may write to /oem_data, so a link with our name is not followed. Not mounted or no df line for it: only the app folder is used.
	BIG_OK=
	set -- $(df /oem_data 2>/dev/null)
	if [ "$6" = /oem_data ] && [ ! -L $BIG ] && { [ -d $BIG ] || mkdir $BIG; }; then
		BIG_OK=1; chown $UID_:$UID_ $BIG; chmod 0700 $BIG
		for f in $BIG/*.map $BIG/*.part; do [ -f "$f" ] && chown $UID_:$UID_ "$f"; done          # the app has a new user ID after it was removed in another way
	fi
	found=
	for f in /storage/usb*/*.map; do
		[ -s "$f" ] || continue
		n=${f##*/}
		grep -qxF -e "${n%.map}" ./maps.txt || { echo "$n: not on the list of maps"; continue; }
		found=1; place "$f" "$n"
	done
	[ -n "$found" ] || echo "no map: put <id>.map at the top of the stick, or get it in the app over Wi-Fi"
	chown $UID_:$UID_ /data/data/$APP/files $HOME_
	chmod 0771 /data/data/$APP/files; chmod 0700 $HOME_
else
	echo "app not installed"
fi
# A freshly installed app gets no boot broadcast until it ran once. This is the same start as at boot, screen stays as it is.
# Not "am broadcast": this unit answers it with a NullPointerException.
/system/bin/am startservice -n "$APP/com.oneironauticks.driverecorder.RecorderService"
exit 0
