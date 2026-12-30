#!/bin/bash
# Installs, updates and removes the package on a Mac with the real NEMESIS 1.18.0 installer source (only paths are changed to a temporary folder, and pm, am and so on are imitated). Run it after ../drive.py build. If the build included a map, it is tested with the real map too.
set -e
S="$(cd "$(dirname "$0")" && pwd)"; U="$S/../dist/drive-recorder"; ID=$(grep '^id=' "$S/pkg/NEMESIS.data" | cut -d= -f2)
N=${NEMESIS_SRC:?"set it to the NEMESIS Source/native folder of the 1.18.0 source"}; grep -q 'NEMESIS_VERSION "1\.\(1[89]\|[2-9][0-9]\)\.' "$N/nemesis.h" || { echo "NEMESIS 1.18.0 이상의 소스가 아니다: $N"; exit 1; }
R="$(mktemp -d)"; trap 'rm -rf "${R:?}"' EXIT; B=$R/system/bin
mkdir -p $R/src/sys $B $R/data/data $R/data/system $R/data/local/tmp $R/storage/usb0 $R/proc
# ---- installer: paths below $R ----
for f in pkg util ini meta zip svc db md5; do sed -e "s#\"/data#\"$R/data#g; s#/system/bin/#$B/#g; s#\"/proc#\"$R/proc#g; s#\"/storage#\"$R/storage#g; s#\"/system/onebin#\"$R/system/onebin#g" "$N/$f.c" > $R/src/$f.c; done
sed -e "s#\"/data#\"$R/data#g; s#^\#define NEMESIS_PATH .*#\#define NEMESIS_PATH \"$B\"#" "$N/nemesis.h" > $R/src/nemesis.h
cat > $R/src/sys/system_properties.h <<'C'
#include <stdlib.h>
#include <string.h>
#define PROP_VALUE_MAX 92
/* what the tested car answers. OS and CAR stand in for another one */
static int __system_property_get(const char *k, char *v) {
    const char *s = "1";
    if (!strcmp(k, "ro.build.product")) s = getenv("OS") ? getenv("OS") : "CVEV.KOR.0000.V040.001.261103";
    if (!strcmp(k, "ro.mobis.targetdir")) s = getenv("CAR") ? getenv("CAR") : "/system/onebin/cvev_kr";
    strcpy(v, s); return strlen(v);
}
static int __system_property_set(const char *k, const char *v) { return 0; }
C
# features our package does not use: LivePatch, settings. The queue calls the installer with the same command line, so it is called directly here
for f in host_state_{android_up,boot_apply,restore} job_guard lp_{aside_active,boot_ok,check,commit,discard,finish_remove,hook_watch,prepare,step_back,swap_flush,wrapper_first_start,wrapper_remove} cacerts_remove_owned fsync_path modem_tick reboot_req_clear storage_up su_{listen,poll} queue_{behind,give_back,running,scan_boot,take,taken_done,uninstalling} real_reboot settings_{any,begin,check,drop,sync} storage_wipe update_cut; do echo "int $f() { return 0; }"; done > $R/src/stub.c
# Linux-only features not called in the install test (mounting and so on) are empty shells
cat > $R/src/shim.h <<'C'
#include <sys/param.h>
#include <sys/mount.h>
#include <sys/xattr.h>
#include <sys/socket.h>
#define mount(...) (-1)
#define umount2(...) (-1)
#define MS_NOSUID 0
#define MS_NODEV 0
#define MS_REMOUNT 0
#define MS_RDONLY 0
#define MS_BIND 0
#define MNT_DETACH 0
#define MS_NOATIME 0
#define MS_NODIRATIME 0
#define lsetxattr(a, b, c, d, e) (-1)
#define SOCK_CLOEXEC 0
#define MS_NOEXEC 0
#define lgetxattr(a, b, c, d) (-1)
#define FS_IOC_GETFLAGS 0
#define FS_IOC_SETFLAGS 0
#define FS_IMMUTABLE_FL 0
C
cat > $R/src/host.c <<C
#include "nemesis.h"
int cmd_install(int, char **); int cmd_uninstall(int, char **); int cmd_pkg_launch(const char *);
int main(int c, char **v) {
    FILE *f = fopen("$R/proc/parent", "w"); int i; for (i = 0; i < c; i++) fwrite(v[i], 1, strlen(v[i]) + 1, f); fclose(f);
    if (!strcmp(v[1], "install")) return cmd_install(c - 2, v + 2);
    if (!strcmp(v[1], "uninstall")) return cmd_uninstall(c - 2, v + 2);
    if (!strcmp(v[1], "compat")) return cmd_compat(v[2]);
    return cmd_pkg_launch(v[2]);
}
C
cc -w -O1 -D_DARWIN_C_SOURCE -I$R/src -include $R/src/shim.h -o $R/nemesis $R/src/*.c -lz
# ---- only commands the car has. The output looks like toolbox ----
for c in cp mv rm mkdir cat chmod grep sleep; do ln -s $(PATH=/bin:/usr/bin which $c) $B/$c; done; ln -s /bin/bash $B/sh
printf '#!/bin/bash\n/sbin/md5 -q "$1" | while read s; do echo "$s  $1"; done\n' > $B/md5
printf '#!/bin/bash\nf='$R'/free; case $1 in */oem_data) f=$f-big; [ -f $f ] || { echo "$1: No such file or directory" >&2; exit 1; } ;; esac\necho "Filesystem               Size     Used     Free   Blksize"; echo "$1  5.0G  1.2G  $(/bin/cat $f)  4096"\n' > $B/df
printf '#!/bin/bash\necho "chown $*" >> '$R'/calls\n' > $B/chown
printf '#!/bin/bash\necho "am $*" >> '$R'/calls\n' > $B/am
printf '#!/bin/bash\necho "logcat $*" >> '$R'/calls\n' > $B/logcat
printf '#!/bin/bash\nset -- $(/bin/ls -l "$2"); echo "$1 $3 $4 $5 2026-01-01 01:00 x"\n' > $B/ls      # ls -l in the car shows no link count
cat > $B/pm <<P
#!/bin/bash
D=$R/data/data/$ID; echo "pm \$*" >> $R/calls
case \$1 in
	install) if [ -s $R/reject ]; then rm $R/reject; echo "Failure [INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES]"; exit 0; fi
		/bin/mkdir -p \$D/databases; [ -f \$D/databases/trips ] || echo new > \$D/databases/trips; echo "$ID 10057 1 \$D default 3003,1028" > $R/data/system/packages.list; echo Success ;;
	uninstall) if [ -s $R/stuck ]; then rm $R/stuck; echo "Failure"; exit 0; fi; /bin/rm -rf "\${D:?}"; : > $R/data/system/packages.list; echo Success ;;
	path) [ -d \$D ] && echo "package:/data/app/x.apk" ;;
esac
P
printf '#!/bin/bash\necho sync >> '$R'/calls\n' > $B/sync
chmod +x $B/{ls,md5,df,chown,am,pm,logcat,sync}
# a zip with the paths in the package scripts changed too
mkdir $R/pkg; (cd $R/pkg; unzip -q "$U/$ID.zip"; for f in scripts/*.sh bin/*.sh svc/*.sh; do sed -i '' "s#:/system/bin:#:$B:#; s#/system/bin/am#$B/am#g; s#/system/bin/pm#$B/pm#g; s#/data/#$R/data/#g; s#/storage/#$R/storage/#g; s# /data)# $R/data)#; s#/oem_data#$R/oem_data#g; s#/proc/\$PPID/cmdline#$R/proc/parent#" $f; done; zip -q -0 -r -X -D $R/p.zip .)
fake() { { printf 'mapsforge binary OSM\0\0\1'; /usr/bin/head -c 3000000 /dev/urandom; } > "$1"; }
USB=$R/storage/usb0; D=$R/data/data/$ID; M=$D/files/maps; T=$D/databases/trips; L=$R/data/nemesis/logs/$ID/install.log
mkdir -p ${L%/*}; fake $USB/kanto.map; fake $USB/taiwan.map
bad=0; ok() { if eval "$2"; then echo "ok    $1"; else echo "FAIL  $1"; bad=1; fi; }
run() { mkdir -p ${L%/*}; : > $L; $R/nemesis "$@" > $R/out 2>&1; }; echo 379.4M > $R/free
run compat $R/p.zip; ok "호환 표시: 우리 차와 펌웨어는 맞음" 'grep -qx compat=full $R/out'
OS=CVEV.KOR.S5W_M.V040.001.261103 run compat $R/p.zip; ok "호환 표시: SW 정보에 보이는 이름으로도 맞음" 'grep -qx compat=full $R/out'
OS=CVEV.KOR.0000.V041.001.270401 run compat $R/p.zip; ok "호환 표시: 같은 차의 다른 펌웨어는 일부만 맞음" 'grep -qx compat=partial $R/out'
rc=0; OS=OTHER.EUR.0000.V040.001.261103 CAR=/system/onebin/other_eu run install $R/p.zip || rc=$?; ok "호환 표시: 다른 차에서는 묻기 전에 설치하지 않는다" '[ $rc = 20 ] && grep -q "not marked compatible" $R/out && [ ! -d $D ]'
rc=0; OS=OTHER.EUR.0000.V040.001.261103 CAR=/system/onebin/other_eu run install --accept-risk $R/p.zip || rc=$?; ok "호환 표시: 그래도 설치하겠다고 하면 다른 차에도 들어간다" '[ $rc = 0 ] && [ -d $D ]'; run uninstall $ID
: > $R/calls; run install $R/p.zip; rc=$?
ok "설치: 성공" '[ $rc = 0 ]'
# the app gets the permission before anything else is done for it, and it asks for it: Android gives only what an app asks for
ok "설치: 길안내를 읽을 권한을 지도보다 먼저 준다" 'n=$(grep -n "pm grant $ID android.permission.READ_LOGS" $R/calls | cut -d: -f1); [ -n "$n" ] && [ $n -gt $(grep -n "pm install" $R/calls | head -1 | cut -d: -f1) ] && [ $n -lt $(grep -n "chown" $R/calls | head -1 | cut -d: -f1) ] && [ $n -lt $(grep -n "am startservice" $R/calls | head -1 | cut -d: -f1) ] && grep -q "\"android.permission.READ_LOGS\"" $S/../app/src/main/AndroidManifest.xml'
ok "설치: USB의 지도를 넣고 주인은 앱" 'cmp -s $M/kanto.map $USB/kanto.map && cmp -s $M/taiwan.map $USB/taiwan.map && grep -q "chown 10057:10057 $M/taiwan.map" $R/calls && [ ! -e $M/taiwan.map.usb ]'
ok "설치: 로그 기록기가 등록되고 바로 돎" 'grep -q "$ID/log" $R/data/nemesis/services.db && { sleep 1; grep -q "logcat .*/logs/$ID/drive-log.txt -r1024 -n 4 -s Recorder:D" $R/calls; }'
ok "설치: Manager 목록에 우리 아이콘" 'i=$(sed -n "s/^favicon=//p" $R/data/nemesis/apps/$ID/NEMESIS.data); [ -n "$i" ] && cmp -s "$R/data/nemesis/apps/$ID/$i" "$S/../app/src/main/res/drawable-hdpi/icon.png"'
ok "설치: 기록 준비(클래스 이름을 다 적어서)" 'grep -q "am startservice -n $ID/com.oneironauticks.driverecorder.RecorderService" $R/calls'
ok "빠진 명령이나 문법 오류 없음" '! grep -qiE "not found|syntax|No such|expected" $L $R/out'
echo "주행 기록" > $T; fake $R/own.map; cp $R/own.map $M/kanto.map; : > $R/calls
run install --update $R/p.zip; rc=$?
ok "업데이트: 성공, 기록이 남음, pm uninstall을 부르지 않음" '[ $rc = 0 ] && grep -q "주행 기록" $T && ! grep -q "pm uninstall" $R/calls'
ok "업데이트: 권한을 다시 준다(1.0.5에서 올라온 차)" 'grep -q "pm grant $ID android.permission.READ_LOGS" $R/calls'
ok "업데이트: 차에 있는 지도는 USB의 것으로 바꾸지 않는다" 'cmp -s $M/kanto.map $R/own.map && grep -q "kanto.map: already in the car" $L'
echo x > $R/reject; : > $R/calls; rc=0; run install --update $R/p.zip || rc=$?
ok "다른 키로 만든 업데이트: 거절되고 옛 버전, 기록, NEMESIS 목록, 로그 기록기가 그대로" '[ $rc != 0 ] && [ ! -e $R/reject ] && grep -q INCONSISTENT $R/out && grep -q "주행 기록" $T && ! grep -q "pm uninstall" $R/calls && grep -q "^$ID|" $R/data/nemesis/packages.db && grep -q "$ID/log" $R/data/nemesis/services.db && [ -s $R/data/nemesis/apps/$ID/app/drive.apk ]'
rm $M/taiwan.map; echo 80M > $R/free; run install --update $R/p.zip; ok "공간이 모자라면 지도 없이 앱만" '[ ! -e $M/taiwan.map ] && [ ! -e $M/taiwan.map.usb ] && grep -q "taiwan.map: not enough space" $L && cmp -s $M/kanto.map $R/own.map'
run pkg-launch $ID; ok "Manager의 실행: 앱이 열림" 'grep -q "am start -n $ID/com.oneironauticks.driverecorder.MainActivity" $R/calls'
run uninstall $ID; rc=$?; ok "제거: 앱과 기록이 지워짐" '[ $rc = 0 ] && [ ! -d $D ]'
ok "제거: 로그 기록기와 로그도 빠짐(1.17.4부터)" '! grep -q "$ID/log" $R/data/nemesis/services.db && [ ! -e ${L%/*} ]'
mv $USB/*.map $R/; run install $R/p.zip; rc=$?; ok "USB에 지도가 없어도 설치" '[ $rc = 0 ] && grep -q "no map: put" $L'
mv $R/taiwan.map $USB/; echo 3G > $R/free; run install --update $R/p.zip; ok "나중에 지도만 USB에 담아 와도 넣는다" 'cmp -s $M/taiwan.map $USB/taiwan.map'
# ---- a car with /oem_data: a map goes where more room is left. Everything above ran without it, as in a car where it cannot be used ----
G=$R/oem_data/$ID; mkdir -p $R/oem_data; echo 530.0M > $R/free-big; echo 379.4M > $R/free; mv $R/kanto.map $USB/
run install --update $R/p.zip; ok "저장공간 두 곳: 새 지도는 /oem_data에 자리가 더 많으면 그리로, 앱 폴더에 있던 지도는 그대로" 'cmp -s $G/kanto.map $USB/kanto.map && [ ! -e $M/kanto.map ] && [ -s $M/taiwan.map ] && [ ! -e $G/taiwan.map ] && grep -q "taiwan.map: already in the car" $L && grep -q "chown 10057:10057 $G/kanto.map" $R/calls && grep -q "chown 10057:10057 $G\$" $R/calls'
run install --update $R/p.zip; ok "저장공간 두 곳: /oem_data에 있는 지도도 다시 넣지 않는다" 'grep -q "kanto.map: already in the car" $L && [ ! -e $M/kanto.map ]'
rm $M/taiwan.map; echo 470.9M > $R/free-big; run install --update $R/p.zip; ok "저장공간 두 곳: 남겨 둘 200 MB와 100 MB를 빼고 /data에 자리가 더 많으면 앱 폴더에" 'cmp -s $M/taiwan.map $USB/taiwan.map && [ ! -e $G/taiwan.map ]'
rm $M/taiwan.map; echo 80M > $R/free; echo 201.9M > $R/free-big; run install --update $R/p.zip; ok "둘 다 모자라면 건너뛴다" '[ ! -e $M/taiwan.map ] && [ ! -e $G/taiwan.map ] && [ ! -e $G/taiwan.map.usb ] && grep -q "taiwan.map: not enough space" $L'
# ---- the storage chosen in the app ----
want() { mkdir -p $D/shared_prefs; printf '<map>\n    <string name="region">kanto</string>\n    <string name="into">%s</string>\n</map>\n' "$1" > $D/shared_prefs/map.xml; }
echo 379.4M > $R/free; echo 900.0M > $R/free-big; rm $G/kanto.map; want /data; run install --update $R/p.zip; ok "앱에서 /data를 고르면 /oem_data에 자리가 더 많아도 앱 폴더에" 'cmp -s $M/kanto.map $USB/kanto.map && [ ! -e $G/kanto.map ]'
rm $M/kanto.map; want $R/oem_data; echo 900.0M > $R/free; run install --update $R/p.zip; ok "앱에서 /oem_data를 고르면 /data에 자리가 더 많아도 /oem_data에" 'cmp -s $G/kanto.map $USB/kanto.map && [ ! -e $M/kanto.map ]'
rm $G/kanto.map; echo 201.9M > $R/free-big; run install --update $R/p.zip; ok "고른 곳에 자리가 없으면 다른 쪽에 넣지 않고 건너뛴다" 'grep -q "kanto.map: not enough space" $L && [ ! -e $M/kanto.map ] && [ ! -e $G/kanto.map ]'
want ""; run install --update $R/p.zip; ok "자동으로 되돌리면 자리가 더 많은 쪽에" 'cmp -s $M/kanto.map $USB/kanto.map && [ ! -e $G/kanto.map ]'
mv $M/kanto.map $G/; echo 530.0M > $R/free-big; echo 379.4M > $R/free
: > $R/calls; run uninstall $ID; rc=$?; ok "제거: /oem_data의 지도도 지워지고 다른 것은 그대로" '[ $rc = 0 ] && [ ! -e $G ] && [ -d $R/oem_data ]'
# ---- a removal that does not go smoothly ----
echo 530.0M > $R/free-big; echo 379.4M > $R/free; run install $R/p.zip; mkdir -p $R/data/local/tmp/nemesis/stage/$ID; run uninstall $ID; rc=$?; ok "제거: 끊긴 업데이트의 폴더가 남아 있어도 앱까지 지운다" '[ $rc = 0 ] && [ ! -d $D ] && [ ! -e $G ]'; rm -rf "$R/data/local/tmp/nemesis/stage/${ID:?}"
run install $R/p.zip; echo x > $R/stuck; rc=0; run uninstall $ID || rc=$?; ok "제거: 앱을 지우지 못하면 실패로 알리고 목록, 앱, 지도가 남는다" '[ $rc != 0 ] && [ ! -e $R/stuck ] && [ -d $D ] && [ -s $G/kanto.map ] && [ -d $R/data/nemesis/apps/$ID ] && grep -q "the app could not be removed" $R/out'
run uninstall $ID; rc=$?; ok "제거: 다시 하면 지워진다" '[ $rc = 0 ] && [ ! -d $D ] && [ ! -e $G ]'
# ---- what an app that was removed in another way left in /oem_data ----
mkdir $G; echo x > $G/taiwan.part; : > $R/calls; run install $R/p.zip; ok "/oem_data에 남은 받다 만 지도도 새 앱의 것으로" 'grep -q "chown 10057:10057 $G/taiwan.part" $R/calls'; ok "지도의 내용을 저장장치에 다 쓴 뒤에 이름을 붙인다" 'grep -qx sync $R/calls && grep -q "chown 10057:10057 $G/kanto.map.usb" $R/calls'; run uninstall $ID
mkdir $R/other; echo keep > $R/other/x; ln -s $R/other $G; echo 530.0M > $R/free-big; echo 379.4M > $R/free; : > $R/calls; run install $R/p.zip; ok "같은 이름의 링크가 있으면 따라가지 않고 앱 폴더에" 'cmp -s $M/kanto.map $USB/kanto.map && [ "$(ls $R/other)" = x ] && ! grep -q oem_data $R/calls'
run uninstall $ID; ok "제거: 링크만 지우고 가리키던 곳은 그대로" '[ ! -L $G ] && [ -s $R/other/x ]'
rm $R/free-big
# ---- the release folder as it is: with the real map ----
ok "배포 폴더: 지도 말고는 NEMESIS.data와 그것이 가리키는 zip 두 개뿐" '[ "$(cd "$U" && find . -type f ! -name .DS_Store ! -name "*.map" | LC_ALL=C sort | tr "\n" " ")" = "./NEMESIS.data ./$ID.zip " ] && grep -qx "path=$ID.zip" "$U/NEMESIS.data"'
REAL=$(cd "$U" && echo *.map); if [ "$REAL" != "*.map" ]; then
	set -- $REAL; ONE=$1; rm -f $USB/*.map; for f in $REAL; do cp -c "$U/$f" $USB/; done; echo 379.4M > $R/free
	same() { for f in $REAL; do cmp -s $M/$f "$U/$f" || return 1; done; }
	[ ! -d $D ] || run uninstall $ID; run install $R/p.zip; rc=$?; ok "배포 폴더($REAL): 지도가 없는 차에 지도까지" '[ $rc = 0 ] && same && grep -q "$ONE: placed in $M" $L'
	run install --update $R/p.zip; ok "배포 폴더: 업데이트 때는 차의 지도를 그대로 둔다" 'grep -q "$ONE: already in the car" $L && cmp -s $M/$ONE "$U/$ONE"'
	run uninstall $ID; echo 900.0M > $R/free-big; run install $R/p.zip; ok "배포 폴더: /oem_data에 자리가 더 많으면 그리로" 'cmp -s $G/$ONE "$U/$ONE" && [ ! -e $M/$ONE ]'; rm $R/free-big
	run uninstall $ID; echo 90M > $R/free; run install $R/p.zip; rc=$?; ok "배포 폴더: 공간이 모자라면 앱만" '[ $rc = 0 ] && [ ! -e $M/$ONE ] && [ ! -e $M/$ONE.usb ] && grep -q "$ONE: not enough space" $L'
fi
# ---- logs: do the recorder and the log collector know the ones of this app too ----
C="$S/../../../driver/log/drive-recorder/collector-usb/NEMESIS.sh"
if [ -f "$C" ]; then
for t in $(grep -rhoE 'TAG = "[A-Za-z]+"|Log\.[a-z]\("[A-Za-z]+"' "$S/../app/src/main/java" "$S/../app/build/shared/java" | grep -oE '"[A-Za-z]+"' | tr -d '"' | sort -u); do ok "로그 이름 $t: 기록기와 수집 스틱이 모두 안다" 'grep -q " $t:D" "$S/pkg/svc/log.sh" && grep -qE "[(|]$t[|)]" "$C"'; done
G=$R/log; X=$G/media/0/Android/data/$ID/files; mkdir -p $G/nemesis/logs/$ID $X/signals $R/bin $R/stick; echo "map: 900 frames" > $G/nemesis/logs/$ID/drive-log.txt; echo "Location[gps 37.123456" >> $G/nemesis/logs/$ID/drive-log.txt; echo sig > $X/signals/signals.txt
for c in logcat dumpsys nemesis getprop; do printf '#!/bin/bash\necho "%s $*"\n' $c > $R/bin/$c; done; chmod +x $R/bin/*
(cd $R/stick && PATH="$R/bin:$PATH" DRIVE_TEST=1 DRIVE_DATA=$G sh "$C"); O=$(echo $R/stick/log/drive-recorder/captured/2*)
ok "수집 스틱: 네이티브의 로그는 native 폴더에, 위치는 빼고" 'grep -q "900 frames" $O/native/drive-log.txt && [ -s $O/native/signals.txt ] && ! grep -rq "37\.12" $O && grep -q "meminfo $ID" $O/snapshot.txt'
else echo "건너뜀: 로그 수집 스틱이 이 컴퓨터에 없다"; fi
[ $bad = 0 ] && echo "모두 통과" || { cat $R/out $L; exit 1; }
