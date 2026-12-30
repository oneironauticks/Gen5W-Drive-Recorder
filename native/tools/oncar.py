#!/usr/bin/env python3
"""tools/oncar.py <apk> [framework folder of the car] : checks that the Android classes, methods and fields called by the app really exist in the framework of this car (4.4.2).
The app crashes when it reaches code that calls something the car does not have. Library code that checks the Android version before calling is listed in oncar-known.txt with the reason."""
import glob, os, re, struct, subprocess, sys, zipfile
HERE = os.path.dirname(os.path.abspath(__file__))
def u4(b, o): return struct.unpack_from('<I', b, o)[0]
class Dex:
    def __init__(s, b):
        if b[:4] == b'dey\n': b = b[u4(b, 8):]                      # odex: the dex follows after the first 40 bytes
        s.b = b; n = lambda o: (u4(b, o), u4(b, o + 4))
        c, o = n(0x38); s.str = [s.text(u4(b, o + 4 * i)) for i in range(c)]
        c, o = n(0x40); s.type = [s.str[u4(b, o + 4 * i)] for i in range(c)]
        c, o = n(0x48); s.proto = []
        for i in range(c):
            _, r, p = struct.unpack_from('<III', b, o + 12 * i)
            s.proto.append('(' + ''.join(s.type[struct.unpack_from('<H', b, p + 4 + 2 * k)[0]] for k in range(u4(b, p) if p else 0)) + ')' + s.type[r])
        c, o = n(0x50); s.field = [(s.type[a], s.str[m] + ':' + s.type[t]) for a, t, m in (struct.unpack_from('<HHI', b, o + 8 * i) for i in range(c))]
        c, o = n(0x58); s.method = [(s.type[a], s.str[m] + s.proto[p]) for a, p, m in (struct.unpack_from('<HHI', b, o + 8 * i) for i in range(c))]
        c, o = n(0x60); s.cls = {}
        for i in range(c):
            t, _, sup, itf, _, _, data, _ = struct.unpack_from('<8I', b, o + 32 * i)
            ups = ([s.type[sup]] if sup != 0xffffffff else []) + [s.type[struct.unpack_from('<H', b, itf + 4 + 2 * k)[0]] for k in range(u4(b, itf) if itf else 0)]
            own = set()
            if data:
                p = [data]; sizes = [s.leb(p) for _ in range(4)]
                for kind, cnt in enumerate(sizes):
                    at = 0
                    for _ in range(cnt):
                        at += s.leb(p); s.leb(p)
                        if kind > 1: s.leb(p)
                        own.add((s.field if kind < 2 else s.method)[at][1])
            s.cls[s.type[t]] = (own, ups)
    def leb(s, p):
        v = sh = 0
        while True:
            c = s.b[p[0]]; p[0] += 1; v |= (c & 127) << sh; sh += 7
            if c < 128: return v
    def text(s, o):
        p = [o]; s.leb(p); return s.b[p[0]:s.b.index(b'\0', p[0])].decode('utf-8', 'replace')
car = {}
for f in glob.glob((sys.argv[2] if len(sys.argv) > 2 else os.path.join(HERE, '../../../system/framework')) + '/*.odex'): car.update(Dex(open(f, 'rb').read()).cls)
def has(c, m):
    if c not in car: return False
    own, ups = car[c]; return m in own or any(has(u, m) for u in ups)
known = {}
for l in open(os.path.join(HERE, 'oncar-known.txt')):
    if l.strip() and l[0] != '#': k, why = l.strip().split('  ', 1); known[k] = why
z = zipfile.ZipFile(sys.argv[1]); apps = [Dex(z.read(n)) for n in z.namelist() if re.fullmatch(r'classes\d*\.dex', n)]
mine = {k: v for a in apps for k, v in a.cls.items()}
def outside(c):                                                      # when something inherited is called on a class of the app, look for the ancestor on the car's side
    while c in mine: c = mine[c][1][0] if mine[c][1] else 'Ljava/lang/Object;'
    return c
def ok(c, m):
    if c in mine: own, ups = mine[c]; return m in own or any(ok(u, m) for u in ups)
    return has(c, m)
missing = set(); looked = 0
for a in apps:
    for c in a.type:
        if c[0] == 'L' and c not in mine and c not in car: missing.add(c)
    for c, m in a.field + a.method:
        if c[0] != 'L': continue
        looked += 1
        if (c in mine or c in car) and not ok(c, m): missing.add(c + '->' + m)
where = {}
if missing:
    tools = glob.glob(os.path.expanduser(os.environ.get('ANDROID_HOME', '~/android-sdk')) + '/build-tools/*/dexdump*')
    if not tools: sys.exit('dexdump가 없다. 안드로이드 SDK의 build-tools에 들어 있다')
    newest = max(tools, key=lambda p: [int(n) for n in re.findall(r'\d+', os.path.basename(os.path.dirname(p)))])
    run = subprocess.run([newest, '-d', sys.argv[1]], capture_output=True, text=True, errors='replace'); dump = run.stdout
    if run.returncode or not dump: sys.exit('dexdump가 APK를 읽지 못해 대조하지 못했다: ' + run.stderr.strip()[-300:])      # without it, nothing would look missing
    here = ''
    for l in dump.splitlines():
        m = re.search(r"Class descriptor\s+: '(.*)'", l)
        if m: here = m.group(1); continue
        if '|' not in l: continue
        for x in re.findall(r'(L[\w/$]+;)(?:\.([\w<>$]+:\S+))?', l):
            for k in (x[0], x[0] + '->' + x[1].replace(':(', '(') if x[1] else None):
                if k in missing: where.setdefault(k, set()).add(here)
new = 0
for k in sorted(missing):
    for w in sorted(where.get(k, ['(코드에서 부르지 않음)'])):
        if w[0] == '(': continue
        if w + ' ' + k in known or w + ' *' in known: continue
        new += 1; print('차에 없음: %s %s' % (w, k))
print('차의 클래스 %d개와 앱이 부르는 것 %d개를 대조: 차에 없는 것 %d (확인해 둔 것 %d)' % (len(car), looked, new, len(known)))
sys.exit(1 if new else 0)
