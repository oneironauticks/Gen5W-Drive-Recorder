#!/usr/bin/env python3
"""Build tool of Gen5W Drive Recorder. Works the same on macOS, Linux and Windows. Needs Python 3.8 or later and no other library.
  macOS, Linux: ./drive.py <command>      Windows: py drive.py <command>      First-time setup: wiki/Setting-up-your-computer.md
"""
import filecmp, glob, http.client, json, os, re, shutil, struct, subprocess, sys, tempfile, time, urllib.parse, urllib.request, zipfile
from pathlib import Path

HELP = """Gen5W Drive Recorder의 빌드 도구. 맥, 리눅스, 윈도우에서 같다. 파이썬 3.8 이상이면 되고 따로 깔 라이브러리는 없다.
  맥·리눅스: ./drive.py <command>      윈도우: py drive.py <command>      처음 준비하는 법: ../wiki/컴퓨터-준비하기.md

  build               USB에 넣을 파일을 dist/drive-recorder에 만든다. 지도를 담을지 묻고, 없는 지도는 나라나 주를 골라 받는다
    --no-map          묻지 않고 지도 미포함으로: NEMESIS.data와 zip 두 개
    --map <map>...    지도 포함으로. 없는 지도는 받는다: build --map california. europe이나 us를 적으면 그 안에서 여러 장을 고른다
    --offline         인터넷 없이(한 번은 인터넷으로 만들어 둔 뒤에)
  maps [region]       받을 수 있는 지도를 보인다: maps europe(나라), maps us(주), maps germany(주)
  get <map>...        지도만 ../map에 받는다. 이미 있으면 새 판이 나왔을 때만 다시 받는다: get switzerland new-york, get europe
                      대륙이나 큰 나라를 통째로 받는 길은 없다. 차에 안 들어간다
  check               이 컴퓨터에 필요한 것이 다 있는지 본다
  key                 이 컴퓨터의 서명 키를 만든다. 이미 있으면 그대로 둔다. build도 키가 없으면 스스로 만든다
"""

HERE = Path(__file__).resolve().parent; MAPS = HERE.parent / 'map'; ASSETS = HERE.parent / 'android/app/src/main/assets/map'
OUT = HERE / 'dist/drive-recorder'; APK = HERE / 'app/build/outputs/apk/debug/app-debug.apk'; PKG = HERE / 'nemesis/pkg'
PROJECT = HERE.parent.parent                                             # the folder that contains driver and system. Not there on a computer that has only the app
SERVER = 'https://download.mapsforge.org/maps/v5/'
NEMESIS = '1.18.0'                                                       # the version the package follows. What to do when moving to a newer one: wiki/Packaging-for-NEMESIS.md
TOOLS = '35.0.1'; PLATFORM = 'android-35'; WIN = os.name == 'nt'; EXE = '.exe' if WIN else ''

class Stop(Exception): pass

# ---- finding what is needed ----
def jdk():
    own = os.environ.get('JAVA_HOME')
    for p in ([own] if own else []) + sorted(sum((glob.glob(os.path.expandvars(os.path.expanduser(p))) for p in (
            '/Library/Java/JavaVirtualMachines/*17*/Contents/Home', '~/Library/Java/JavaVirtualMachines/*17*/Contents/Home', '/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home',
            '/usr/lib/jvm/*17*', '~/.sdkman/candidates/java/17*', r'%ProgramFiles%\*\jdk-17*', r'%LOCALAPPDATA%\Programs\*\jdk-17*')), []), reverse=True):
        java = Path(p, 'bin/java' + EXE)
        try:
            if java.exists() and Path(p, 'bin/javac' + EXE).exists() and b'version "17' in subprocess.run([str(java), '-version'], capture_output=True).stderr: return Path(p)      # without javac it is a JRE that can only run programs
        except OSError: pass                                             # made for another kind of computer, or not allowed to run: try the next one
    raise Stop('JDK 17이 없다. wiki/컴퓨터-준비하기.md를 본다. 다른 곳에 깔았으면 JAVA_HOME에 적는다')

def sdk():
    tried = [Path(os.path.expandvars(os.path.expanduser(p))) for p in filter(None, (os.environ.get('ANDROID_HOME'), '~/android-sdk', '~/Library/Android/sdk', '~/Android/Sdk', r'%LOCALAPPDATA%\Android\Sdk'))]
    for p in tried:
        if (p / 'platforms' / PLATFORM / 'android.jar').exists() and (p / 'build-tools' / TOOLS / ('aapt2' + EXE)).exists(): return p
    raise Stop(f'안드로이드 SDK에 platforms;{PLATFORM} 또는 build-tools;{TOOLS}이 없다. wiki/컴퓨터-준비하기.md를 본다. 다른 곳에 깔았으면 ANDROID_HOME에 적는다')

def keyfile(): return Path(os.environ.get('ANDROID_USER_HOME') or Path.home() / '.android') / 'debug.keystore'

def signer(java):
    """Fingerprint of the signing key of this computer."""
    f = keyfile(); out = subprocess.run([str(java / 'bin' / ('keytool' + EXE)), '-list', '-v', '-keystore', str(f), '-storepass', 'android', '-alias', 'androiddebugkey'], capture_output=True).stdout
    found = re.search(rb'(?:[0-9A-F]{2}:){31}[0-9A-F]{2}', out)
    if not found: raise Stop(f'{f}을 서명 키로 읽을 수 없다. 백업해 둔 파일로 되돌린다')
    return found.group().decode().replace(':', '').lower()

def key():
    """Makes the key of this computer. Never overwrites an existing file."""
    java = jdk(); f = keyfile()
    if f.exists(): print(f'이미 있다: {f} (지문 {signer(java)[:8]})'); return
    f.parent.mkdir(parents=True, exist_ok=True)
    made = subprocess.run([str(java / 'bin' / ('keytool' + EXE)), '-genkeypair', '-keystore', str(f), '-storepass', 'android', '-keypass', 'android', '-alias', 'androiddebugkey',
        '-keyalg', 'RSA', '-keysize', '2048', '-sigalg', 'SHA256withRSA', '-validity', '10950', '-dname', 'CN=Android Debug,O=Android,C=US'], capture_output=True)      # the name and the password are fixed values that Gradle looks for
    if made.returncode: raise Stop('키를 만들지 못했다: ' + (made.stdout + made.stderr).decode(errors='replace').strip())
    print(f'서명 키를 새로 만들었다: {f} (지문 {signer(java)[:8]})\n  따로 백업해 둔다. 잃어버리면 다시 만들 수 없고, 차의 앱을 지웠다 깔아야 해서 주행 기록이 사라진다\n  다른 컴퓨터로 앱을 이미 설치한 차에는 이 키로 만든 것이 설치되지 않는다. 그 컴퓨터의 같은 파일을 이 자리에 옮겨 온다')

def check():
    bad = 0
    def look(name, find, *a):
        nonlocal bad
        try: found = find(*a); print(f'있음  {name}: {found}'); return found
        except Stop as e: bad += 1; print(f'없음  {name}: {e}')
    java = look('JDK 17', jdk); look('안드로이드 SDK', sdk)
    if not keyfile().exists(): print(f'아직  서명 키: {keyfile()}이 없다. build가 만든다. 다른 컴퓨터로 이미 설치한 차라면 먼저 그 컴퓨터의 파일을 옮겨 온다')
    elif java: look('서명 키', lambda: f'{keyfile()} (지문 {signer(java)[:8]})')
    else: print('못 봄  서명 키: JDK 17이 있어야 볼 수 있다')
    print('지도  ' + (', '.join(f'{f.stem} ({made(f)})' for f in held()) or '없음. build에서 지도 포함을 고르면 받는다'))
    for name, there in (('차의 프레임워크와 대조', framework()), (f'NEMESIS {NEMESIS} 조립기', nemesis())): print(('있음  ' if there else '건너뜀 ') + name + ('' if there else ': 이 컴퓨터에는 없다. 그 검사만 빼고 묶는다'))
    if bad: raise Stop('위의 "없음"을 갖춘 뒤에 빌드한다')

# ---- maps ----
# Continents, and countries whose maps are split into states or regions. A country comes right after its continent. Same folders as on the server. The app shows them too (World.java)
NAMES = json.loads((ASSETS / 'areas.json').read_text(encoding='utf-8'))
AREAS = {a['path']: a['name'] for a in NAMES}
def area(r): return r['path'].rsplit('/', 1)[0]
def regions(): return json.loads((ASSETS / 'regions.json').read_text(encoding='utf-8'))
def head(f):
    with open(f, 'rb') as i: return i.read(60)
def is_map(b): return b[:20] == b'mapsforge binary OSM' and len(b) == 60
def says(b): return struct.unpack('>q', b[28:36])[0]                     # the size the map states for itself
def whole(f): return f.is_file() and is_map(head(f)) and says(head(f)) == f.stat().st_size
def held(): return [f for f in sorted(MAPS.glob('*.map')) if whole(f)]
def file(r): return MAPS / (r['id'] + '.map')
ROOM, ONE = 1000, 700                                                    # MB, estimates: all maps together, and a single one. Maps go to /data and /oem_data (1 GiB each, about 840 and 530 MB free). The app and the installer leave 100 and 200 MB of that free, and a map has to fit in one of them
def label(r): return f"{r['name']}({r['id']})"
def made(f): return time.strftime('%Y-%m-%d', time.gmtime(struct.unpack('>q', head(f)[36:44])[0] / 1000))

def find(word, all):
    return sorted((r for r in all if any(word.lower() in r[k].lower() for k in ('id', 'en', 'path'))), key=lambda r: r['path'])
def called(a): return a.rsplit('/', 1)[-1]                                # English name of an area: asia/japan → japan
def where(word): return next((a for a in AREAS if word.lower().replace(' ', '-') in (called(a), a)), None)
def below(a):
    """What is right below an area: maps (countries or states) and countries split into states (names in AREAS)."""
    return sorted([r for r in regions() if area(r) == a] + [b for b in AREAS if b.rpartition('/')[0] == a], key=lambda x: x if isinstance(x, str) else x['path'])
def short(r): return r['en'].rsplit(', ', 1)[0].lower()                   # The name without the country at the end: California, USA → california

def match(word):
    """Maps whose English name or id matches; for the name of an area, what is right below it; otherwise everything that contains the word. Both if a country and a state share a name, like georgia."""
    all = regions(); a = where(word); return [r for r in all if word.lower() in (r['id'], r['path'][:-4], r['en'].lower(), short(r))] or (below(a) if a else find(word, all) if len(word) > 1 else [])      # if single letters were searched too, a mistyped letter would select something

def about_area(a): kids = below(a); return f"{AREAS[a]}: {'나라' if '/' not in a and a != 'russia' else '주·지방'} {len(kids)}곳"
def show(xs, number=False):
    mine = {f.stem for f in held()}; gap = ' ' * (11 if any(isinstance(x, dict) for x in xs) else 0)
    for n, x in enumerate(xs, 1):
        at = f'{n:>4})' if number else ''
        if isinstance(x, str): print(f"{at}  {('  ' if x.rpartition('/')[0] in xs else '') + called(x):<26}{gap}{about_area(x)}")
        else: print(f"{at}{'*' if x['id'] in mine else ' '} {x['id']:<26}{x['mb']:>6} MB{'!' if x['mb'] > ONE else ' '} {x['name']} / {x['en']}")
def note(xs):
    if any(isinstance(x, dict) and x['mb'] > ONE for x in xs): print(f'! 는 한 장이 {ONE} MB를 넘어 차에 안 들어갈 수 있는 지도')

def usage():
    """--help: the commands and the list of areas."""
    print(HELP); print(f'지역. 그 안으로 들어가 나라나 주를 하나씩 고른다. 맨 앞의 영어 이름을 적는다: get europe, get us'); show(list(AREAS))
    print(f'모두 {len(regions())}장이고, 나라나 주의 이름을 바로 적어도 된다: get south-korea, get switzerland, get california\n차에 들어가는 지도는 합쳐 {ROOM} MB쯤, 한 장은 {ONE} MB쯤까지다. 달릴 곳의 지도만 고른다.')

def maps(*words):
    word = ' '.join(words); a = where(word); xs = below(a) if a else find(word, regions())
    if word: show(xs)
    else: [(print(f'\n[{AREAS[a]}] {called(a)}'), show([x for x in below(a) if not isinstance(x, str)])) for a in AREAS]
    note(xs); print(f'{len(xs)}곳. * 는 받아 둔 것. 맨 앞의 이름으로 받는다: drive.py get <map>' if xs else '그런 지도가 없다. 이름은 영어로 적는다. 지역 목록은 --help')

def choose(xs, got=None, top=True):
    """Go in and collect. Typing a map adds it, typing it again takes it out. An area opens. Enter goes back, and ends at the first list. There is no way to take a whole area on purpose: it does not fit in the car."""
    got = {} if got is None else got; fresh = True
    while True:
        if fresh: show(xs, True); note(xs)
        if got:
            mb = sum(r['mb'] for r in got.values()); print(f"고른 지도 {len(got)}장, {mb} MB: {', '.join(map(label, got.values()))}")
            if mb > ROOM or big(got.values()): print(f'  차에는 합쳐 {ROOM} MB쯤, 한 장은 {ONE} MB쯤까지 들어간다. 뺄 지도를 다시 적으면 빠진다')
        fresh = False; said = answer('번호나 영어 이름(여럿이면 1 3처럼). ' + ('뒤로는 Enter: ' if not top else '다 골랐으면 Enter: ' if got else '그만두기는 Ctrl+C: '))
        if not said and (got or not top): return list(got.values())
        if not said or re.fullmatch(r'[\d\s,]+', said): took = [xs[n - 1] for n in numbers(said, len(xs))]
        else:
            words = [w for n in said.split(',') for w in ([n.strip()] if match(n.strip()) else n.split())]; lost = [w for w in words if not match(w)]
            if lost: print(f'"{lost[0]}"에 맞는 지도가 없다. 이름은 영어로 적는다')
            took = [] if lost else [one(w) for w in words]
        for x in took:
            if isinstance(x, dict): got.pop(x['id']) if x['id'] in got else got.update({x['id']: x})
            else: fresh = True; enter(x, got, top=False)

def one(word): same = match(word); return same[0] if len(same) == 1 else where(word) or same      # one map, the name of an area, or a list if several matched
def enter(x, got, top=True):
    print(f'\n[{AREAS[x]}]' if isinstance(x, str) else '\n여럿이 맞는다'); choose(below(x) if isinstance(x, str) else x, got, top)

def pick(words):
    """The words typed as maps. If one is an area or matches several, let the user choose there. If any is missing, stop before asking."""
    lost = [w for w in words if not match(w)]; got = {}
    if lost: raise Stop(f'"{lost[0]}"에 맞는 지도가 없다. 이름은 영어로 적는다. 지역은 --help, 지도는 maps 명령으로 찾아본다')
    for x in map(one, words): got.update({x['id']: x}) if isinstance(x, dict) else enter(x, got)
    return list(got.values())

def big(rs): return [r for r in rs if r['mb'] > ONE]
def heavy(rs):
    mb = sum(r['mb'] for r in rs)
    if mb > ROOM or big(rs): print(f'고른 지도가 합쳐 {mb} MB다. 차에는 합쳐 {ROOM} MB쯤, 한 장은 {ONE} MB쯤까지 들어가고, 설치할 때 자리가 모자란 지도는 건너뛴다')

def room(rs, chosen=()):
    """Before downloading several, tell the total and check that it fits on this computer. chosen = the maps that are then copied to dist as well."""
    mb = sum(r['mb'] for r in rs)
    if len(rs) > 1: print(f'지도 {len(rs)}장, 합쳐 {mb} MB를 받는다. 그만두기: Ctrl+C')
    near = next(p for p in (MAPS, *MAPS.parents) if p.exists())
    mb += sum(r['mb'] for r in chosen if not (OUT / file(r).name).exists())
    if shutil.disk_usage(near).free < mb * 1e6 + 100e6: raise Stop(f'디스크에 {mb + 100} MB가 비어 있어야 한다')

def ask(r, **h): return urllib.request.urlopen(urllib.request.Request(SERVER + r['path'], headers={'User-Agent': 'map-list', **h}), timeout=60)

def progress(done, size, began, last):
    """Progress. On a terminal one line is rewritten; into a file it is one line every 10%. Returns what was just written."""
    now = time.monotonic(); live = sys.stdout.isatty(); part = min(done / size, 1); step = now if live else int(part * 10)
    if done < size and (now - last < 0.2 if live else step == last): return last
    speed = done / max(now - began, 0.001); left = int(max(size - done, 0) / speed) if done else 0
    print(('\r' if live else '') + f"  [{'#' * int(part * 30):-<30}] {int(part * 100):>3}%  {done / 1e6:.0f} / {size / 1e6:.0f} MB  {speed / 1e6:.1f} MB/s  남은 시간 {left // 60}:{left % 60:02}   ", end='' if live else '\n', flush=True)
    return step

def fetch(r):
    """Downloads if there is a newer one. If it breaks off or something else comes, the existing map stays as it is."""
    to = file(r); part = to.with_suffix('.map.part'); name = label(r)
    try:
        with ask(r, Range='bytes=0-59') as i: new = i.read(60)
        if not is_map(new): raise Stop(f'{name}: 서버가 지도가 아닌 것을 보냈다')
        if whole(to) and head(to) == new: print(f'{name}: 이미 최신이다({made(to)})'); return
        size = says(new); MAPS.mkdir(exist_ok=True)
        if shutil.disk_usage(MAPS).free < size + 100e6: raise Stop(f'{name}: 디스크에 {size / 1e6 + 100:.0f} MB가 비어 있어야 한다')
        print(f'{name} 지도를 받는다. {size / 1e6:.0f} MB, {urllib.parse.urlsplit(SERVER).hostname}')
        with ask(r) as i, open(part, 'wb') as o:
            done = 0; began = time.monotonic(); last = progress(0, size, began, -1)
            for b in iter(lambda: i.read(1 << 18), b''): o.write(b); done += len(b); last = progress(done, size, began, last)
        if sys.stdout.isatty(): print()
        if not whole(part): raise Stop(f'{name}: 받다가 끊겼다. 같은 명령을 다시 실행한다')
        os.replace(part, to); print(f'{name}: 받았다({made(to)}). {to}')
    except (OSError, http.client.HTTPException) as e: raise Stop(f'{name}: 받지 못했다. 인터넷 연결을 보고 같은 명령을 다시 실행한다({e})')
    finally: part.unlink() if part.exists() else None

def get(*words):
    if not words: raise Stop('받을 지도나 지역을 적는다. 예: get switzerland new-york, get europe. 지역 목록은 --help')
    rs = pick(words); heavy(rs); room([r for r in rs if not whole(file(r))]); [fetch(r) for r in rs]
    print('차에 넣기: 지도 파일을 USB 맨 위에 복사해 차에 꽂고, 앱의 "지도 관리"에서 "USB에서 가져오기"를 누른다')

# ---- asking ----
def answer(question):
    try: return input(question).strip()
    except EOFError: raise Stop('여기서는 물어볼 수 없다. 지도의 id를 바로 적는다(예: build --map kanto, get us-georgia, 나라 조지아는 get europe/georgia). 지도 없이 만들 때는 build --no-map')

def numbers(said, most):
    """'1 3' or '1,3'. An empty list if any of them is wrong."""
    ns = [int(n) if n.isdecimal() else 0 for n in said.replace(',', ' ').split()]
    if ns and all(1 <= n <= most for n in ns): return ns
    print(f'1부터 {most}까지의 번호를 적는다'); return []

def choose_kind():
    print('빌드 종류 (그만두기: Ctrl+C)\n   1) 지도 미포함  파일 두 개, 3 MB쯤. 지도는 차에서 와이파이로 받는다\n   2) 지도 포함    고른 지도를 함께 담는다. 차에 와이파이가 없어도 된다')
    while True:
        n = numbers(answer('번호: '), 2)
        if len(n) == 1: return n[0] == 2

def choose_regions(got=None): print(f'차에 들어가는 지도는 합쳐 {ROOM} MB쯤, 한 장은 {ONE} MB쯤까지다. 지역으로 들어가 달릴 곳의 지도만 담는다'); return choose(list(AREAS), got)

def choose_maps():
    mine = {f.stem: f for f in held()}; mine = [(r, mine[r['id']]) for r in find('', regions()) if r['id'] in mine]
    if not mine: print('받아 둔 지도가 없다. 고르면 받는다'); return choose_regions()
    print('담을 지도'); [print(f'{n:>4}) {label(r)}  {f.stat().st_size / 1e6:.0f} MB  {made(f)}') for n, (r, f) in enumerate(mine, 1)]; print(f'{len(mine) + 1:>4}) 다른 지역 받기')
    while True:
        ns = numbers(answer('번호(여럿이면 1 2처럼): '), len(mine) + 1)
        if ns: got = {mine[n - 1][0]['id']: mine[n - 1][0] for n in ns if n <= len(mine)}; return choose_regions(got) if len(mine) + 1 in ns else list(got.values())

# ---- build ----
def apk(offline):
    java = jdk(); home = sdk()
    if not keyfile().exists(): key()                                      # Gradle would make it without a word. The user must be told that the key is new
    mine = signer(java)
    env = {**os.environ, 'JAVA_HOME': str(java), 'ANDROID_HOME': str(home), 'ANDROID_USER_HOME': str(keyfile().parent)}      # sign with exactly the key seen above
    for old in ('ANDROID_SDK_ROOT', 'ANDROID_PREFS_ROOT', 'ANDROID_SDK_HOME'): env.pop(old, None)      # Gradle stops if the old name points somewhere else
    print('앱을 만드는 중')
    # the same as gradlew and gradlew.bat do. Gradle downloads itself if it is not there
    if subprocess.run([str(java / 'bin' / ('java' + EXE)), '-jar', str(HERE / 'gradle/wrapper/gradle-wrapper.jar'), '-q', '--console=plain', ':app:assembleDebug', *(['--offline'] if offline else [])], cwd=HERE, env=env).returncode: raise Stop('빌드 실패. 까닭은 위에 있다')
    print(f'APK {version()}  {APK.stat().st_size / 1e6:.1f} MB  서명 키 {mine[:8]}')

def about(name, form):
    found = re.search(rf'^{name}=({form})\s*$', (PKG / 'NEMESIS.data').read_text(encoding='utf-8'), re.M)
    if not found: raise Stop(f'{PKG / "NEMESIS.data"}의 {name}이 없거나 모양이 틀리다')
    return found.group(1)
def version(): return about('package-version', r'\d+\.\d+\.\d+(?:\.\d+)?')
def app_name(): return about('name', r'\S.*?')
def app_id(): return about('id', r'[a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+')      # Android and NEMESIS tell apps apart by this

# ---- packing ----
def framework(): return next(iter((PROJECT / 'system/framework').glob('*.odex')), None)
def nemesis():
    """The native folder of the NEMESIS source, from NEMESIS_SRC. None if that is not set: its packager is a program, so it is never searched for. Stops if it is older than the reference: passing the old rules proves nothing."""
    own = os.environ.get('NEMESIS_SRC')
    if not own: return None
    n = Path(own)
    if not (n / 'nemesis.h').is_file(): raise Stop(f'NEMESIS_SRC에 적은 {n}에 nemesis.h가 없다. NEMESIS {NEMESIS} 소스의 "NEMESIS Source/native" 폴더를 적는다')
    has = re.search(r'#define NEMESIS_VERSION "([\d.]+)"', (n / 'nemesis.h').read_text(encoding='utf-8')).group(1)
    if [int(x) for x in has.split('.')] < [int(x) for x in NEMESIS.split('.')]: raise Stop(f'{n}은 NEMESIS {has}이다. {NEMESIS} 이상의 소스가 있어야 한다')
    return n

def inspect():
    """Stops an APK here that must not be installed in the car."""
    java = jdk(); tools = sdk() / 'build-tools' / TOOLS; run = lambda *a: subprocess.run([str(x) for x in a], capture_output=True, encoding='utf-8', errors='replace')
    badge = run(tools / ('aapt2' + EXE), 'dump', 'badging', APK).stdout
    if not re.search(rf"^package: name='{re.escape(app_id())}' .*versionName='{re.escape(version())}'", badge, re.M): raise Stop(f'APK의 이름이나 버전이 NEMESIS.data({app_id()} {version()})와 다르다')
    if "\nnative-code: 'armeabi-v7a'\n" not in badge: raise Stop('차용(armeabi-v7a) APK가 아니다')
    known = (HERE / 'app/src/main/AndroidManifest.xml').read_text(encoding='utf-8')
    more = [p for p in re.findall(r"^uses-permission.*?name='([^']*)'", badge, re.M) if f'"{p}"' not in known]
    if more: raise Stop(f'모르는 권한이 들어갔다: {more}')                  # slipped in by a library
    if signer(java) not in run(java / 'bin' / ('java' + EXE), '-jar', tools / 'lib/apksigner.jar', 'verify', '--print-certs', APK).stdout.lower(): raise Stop('APK가 이 컴퓨터의 키로 서명되지 않았다')
    with zipfile.ZipFile(APK) as z:
        if any(b'FakeDrive' in z.read(n) for n in z.namelist() if re.fullmatch(r'classes\d*\.dex', n)): raise Stop('가짜 GPS가 든 APK다')
        lost = {'assets/shaders/line_aa_proj.glsl', 'assets/shaders/base_shader.glsl', 'assets/map/dark.xml', 'assets/map/light.xml', 'assets/map/regions.json', 'assets/map/areas.json', 'assets/map/borders.bin', 'assets/fonts/DriveSans-Regular.ttf', 'assets/fonts/OFL.txt', 'assets/legal/THIRD_PARTY_NOTICES.md', 'assets/legal/LICENSE', 'assets/legal/licenses/LGPL-3.0.txt', 'assets/legal/licenses/GPL-3.0.txt', 'assets/legal/licenses/Apache-2.0.txt', 'lib/armeabi-v7a/libvtm-jni.so'} - set(z.namelist())
        if lost: raise Stop(f'APK에 없다: {sorted(lost)}')
    if not framework(): print('건너뜀: 차의 프레임워크와 대조(system/framework가 이 컴퓨터에 없다)')
    elif subprocess.run([sys.executable, str(HERE / 'tools/oncar.py'), str(APK)], env={**os.environ, 'ANDROID_HOME': str(sdk()), 'PYTHONUTF8': '1'}).returncode: raise Stop('차에 없는 것을 부른다')

def stage(to, ids):
    """The folder to assemble. The app ID in the scripts, execute permission and line breaks are set here: git sometimes turns line ends into CRLF."""
    for f in sorted(PKG.rglob('*')):
        if f.is_file() and f.name[0] != '.' and f.name.lower() not in ('thumbs.db', 'desktop.ini'):
            o = to / f.relative_to(PKG); o.parent.mkdir(parents=True, exist_ok=True); o.write_bytes(f.read_bytes().replace(b'\r\n', b'\n').replace(b'@APP_ID@', app_id().encode()))
            if o.suffix == '.sh': o.chmod(0o755)
    (to / 'app').mkdir(exist_ok=True); shutil.copyfile(APK, to / 'app/drive.apk')
    shutil.copyfile(HERE / 'app/src/main/res/drawable-hdpi/icon.png', to / 'icon.png')             # favicon= in NEMESIS.data: the app's own icon (drawn from docs/pictures/icon.svg)
    (to / 'maps.txt').write_bytes(''.join(i + '\n' for i in ids).encode())       # the countries the app knows. post.sh looks for these names on the USB drive

def bundle(to, ids):
    """Packs it with the NEMESIS assembler (tools/make_nemesis_package.py). It stops there if the descriptor is wrong: in the car that would only show as "install failed"."""
    with tempfile.TemporaryDirectory() as work:
        src = Path(work, app_id()); src.mkdir(); stage(src, ids); n = nemesis()
        if n:
            made = subprocess.run([sys.executable, '-B', str(n.parent / 'tools/make_nemesis_package.py'), str(src), '-o', str(to)], capture_output=True, encoding='utf-8', errors='replace', env={**os.environ, 'PYTHONUTF8': '1'})
            if made.returncode: raise Stop('NEMESIS 조립기가 거절했다: ' + made.stderr.strip().split('\n')[-1].replace(str(src), 'nemesis/pkg'))
            print(f'NEMESIS {NEMESIS} 조립기로 묶었다'); [print('  ' + line.replace(str(src), 'nemesis/pkg')) for line in made.stdout.splitlines() if line.startswith('warning')]; return
        print(f'건너뜀: NEMESIS {NEMESIS} 조립기의 검사(NEMESIS_SRC에 소스 폴더를 적지 않았다). 같은 내용으로 직접 묶는다')
        with zipfile.ZipFile(to, 'w', zipfile.ZIP_DEFLATED) as z:
            for f in sorted(src.rglob('*')):
                if not f.is_file(): continue
                i = zipfile.ZipInfo(f.relative_to(src).as_posix(), time.localtime()[:6]); i.create_system = 3; i.compress_type = zipfile.ZIP_DEFLATED
                i.external_attr = (0o100755 if f.suffix == '.sh' else 0o100644) << 16; z.writestr(i, f.read_bytes())      # Windows has no execute permission

def put(f, to):
    """Copies a file whole or not at all: half a map with the right name would go to the car."""
    part = to.with_name(to.name + '.part')
    try: shutil.copyfile(f, part); os.replace(part, to)
    finally: part.unlink(missing_ok=True)

def lay(ids, chosen):
    """Makes dist/drive-recorder exactly as chosen this time. Maps and zips from last time are cleared away. NEMESIS.data comes last: without it, NEMESIS does not install a folder that was left half made."""
    name = app_id() + '.zip'
    with tempfile.TemporaryDirectory() as work:
        inspect(); bundle(Path(work, name), ids); OUT.mkdir(parents=True, exist_ok=True); (OUT / 'NEMESIS.data').unlink(missing_ok=True); put(Path(work, name), OUT / name)
    clear(name, chosen)
    for f in chosen:
        if not (OUT / f.name).exists() or not filecmp.cmp(f, OUT / f.name, shallow=False): put(f, OUT / f.name)
    (OUT / 'NEMESIS.data').write_bytes(f'[nemesis]\nversion=1.0\ntype=install\npath={name}\n'.encode())

def clear(name, chosen):
    for f in OUT.glob('*.zip'):
        if f.name != name: f.unlink()                                    # from before the app ID was changed
    for f in OUT.glob('*.map'):
        if f.name in [c.name for c in chosen]: continue
        if (MAPS / f.name).exists(): f.unlink()
        else: MAPS.mkdir(exist_ok=True); shutil.move(str(f), str(MAPS / f.name))      # the only copy of a map is not deleted but moved to where downloads are kept

def build(*args):
    kind = [a for a in args if a in ('--no-map', '--map')]; words = [a for a in args if a not in ('--no-map', '--map', '--offline')]; offline = '--offline' in args
    if len(kind) > 1 or any(w.startswith('-') for w in words) or words and kind != ['--map']: raise Stop('build 뒤에는 --no-map 또는 --map <map>..., 그리고 --offline만 적는다')
    if kind == ['--map'] and not words: raise Stop('--map 뒤에 담을 지도나 지역을 적는다. 예: build --map south-korea, build --map europe. 지역 목록은 --help')
    app_name(); app_id(); version(); jdk(); sdk()                        # check first, so that it does not stop after the questions or after downloading a large map
    chosen = pick(words) if words else choose_maps() if not kind and choose_kind() else []
    lost = [r for r in chosen if not whole(file(r))]
    if offline and lost: raise Stop(f'{label(lost[0])} 지도가 없다. --offline을 빼거나 먼저 get {lost[0]["id"]}')
    heavy(chosen); room(lost, chosen); [fetch(r) for r in lost]
    apk(offline); lay([r['id'] for r in regions()], [file(r) for r in chosen])
    print(f"\n{app_name()} {version()}, 지도 {'포함' if chosen else '미포함'}\n  {OUT}")
    for f in sorted(OUT.iterdir()):
        if f.name[0] != '.': size = f.stat().st_size; print(f"    {f.name}  {f'{size / 1e6:.1f} MB' if size > 1e5 else f'{size} B'}")
    print('안의 파일을 모두 USB 맨 위에 복사하고 NEMESIS로 설치한다. zip은 풀지 않는다')

def main(args):
    for s in (sys.stdout, sys.stderr): s.reconfigure(errors='replace', line_buffering=True)    # Keeps the order with what Gradle prints when the output goes to a file, and does not stop on Windows if a character is missing there
    command = {'check': check, 'key': key, 'maps': maps, 'get': get, 'build': build}.get(args[0]) if args else None
    if not command or {'-h', '--help'} & set(args): usage(); return 0 if not args or {'-h', '--help', 'help'} & set(args) else 2
    if command in (check, key) and args[1:]: usage(); return 2
    try: command(*args[1:]); return 0
    except (Stop, OSError) as e: print(f'멈춤: {e}', file=sys.stderr); return 1       # OSError: a full disk, a file that is in use
    except KeyboardInterrupt: print('\n그만둠', file=sys.stderr); return 130

if __name__ == '__main__': sys.exit(main(sys.argv[1:]))
