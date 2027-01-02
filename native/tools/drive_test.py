#!/usr/bin/env python3
"""Tests of drive.py: downloads against a fake map server on this computer, questions, packing and the signing key in temporary folders. Does not use the internet. On macOS, Linux and Windows: python3 tools/drive_test.py"""
import contextlib, http.server, io, os, re, struct, sys, tempfile, threading, unittest, unittest.mock, zipfile
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent)); sys.dont_write_bytecode = True
import drive, map_list

def a_map(day, size=3 << 20): return (b'mapsforge binary OSM' + struct.pack('>ii', 0, 5) + struct.pack('>qq', size, day * 86400000) + bytes(16)).ljust(size, b'x')

class Server(http.server.BaseHTTPRequestHandler):
    body = b''; cut = 0; whole = 0
    def do_GET(s):
        r = s.headers.get('Range'); Server.whole += not r
        s.send_response(206 if r else 200); b = s.body[:60] if r else s.body; s.send_header('Content-Length', str(len(b))); s.end_headers(); s.wfile.write(b[:len(b) - (0 if r else s.cut)])
    def log_message(s, *a): pass

class Test(unittest.TestCase):
    def setUp(s):
        t = tempfile.TemporaryDirectory(); s.addCleanup(t.cleanup); s.dir = Path(t.name); names = ('MAPS', 'SERVER', 'PKG', 'APK', 'OUT'); s.old = [getattr(drive, k) for k in names]; s.addCleanup(lambda: [setattr(drive, k, v) for k, v in zip(names, s.old)])
        h = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Server); threading.Thread(target=h.serve_forever, daemon=True).start(); s.addCleanup(h.server_close); s.addCleanup(h.shutdown)
        drive.MAPS = s.dir / 'map'; drive.OUT = s.dir / 'dist/drive-recorder'; drive.SERVER = f'http://127.0.0.1:{h.server_port}/'; Server.body = a_map(20000); Server.cut = Server.whole = 0
    def run_(s, *a):
        w, e = (io.TextIOWrapper(io.BytesIO(), encoding='utf-8') for _ in range(2))
        with contextlib.redirect_stdout(w), contextlib.redirect_stderr(e), unittest.mock.patch('sys.stdin', io.StringIO()): code = drive.main(list(a)); w.flush(); e.flush(); return code, (w.buffer.getvalue() + e.buffer.getvalue()).decode()

    def test_get(s):
        f = drive.MAPS / 'kanto.map'
        s.assertEqual(s.run_('get', 'Kanto, Japan')[0], 0); s.assertEqual(f.read_bytes(), Server.body)           # by English name
        code, said = s.run_('get', 'kanto'); s.assertEqual((code, Server.whole), (0, 1)); s.assertIn('이미 최신', said)
        Server.body = a_map(20100); s.assertEqual(s.run_('get', 'kanto')[0], 0); s.assertEqual(f.read_bytes(), Server.body)      # a new version
        s.assertIn('* kanto', s.run_('maps', 'japan')[1])
    def test_broken(s):
        s.run_('get', 'kanto'); f = drive.MAPS / 'kanto.map'; old = f.read_bytes(); Server.body = a_map(20200); Server.cut = 1 << 20
        s.assertEqual(s.run_('get', 'kanto')[0], 1); s.assertEqual(f.read_bytes(), old)                              # if it breaks off, the existing map stays
        Server.body = b'<html>busy</html>'; Server.cut = 0; s.assertEqual(s.run_('get', 'taiwan')[0], 1)
        s.assertEqual([p.name for p in drive.MAPS.iterdir()], ['kanto.map'])
    def test_names(s):
        code, said = s.run_('get', 'japan'); s.assertEqual((code, Server.whole), (1, 0)); s.assertIn('kyushu', said)       # if there are several it lets the user choose, and downloads nothing if it cannot ask
        s.assertEqual(s.run_('get', 'kanto', '없는나라')[0], 1); s.assertEqual(Server.whole, 0)
        for r in drive.regions():
            if r['id'] != 'georgia': s.assertEqual([x['path'] for x in drive.pick([r['id']])], [r['path']])
            s.assertEqual([x['path'] for x in drive.pick([r['path'][:-4]])], [r['path']])                                # any id gives that one map
    def test_region(s):
        all = drive.regions(); name = lambda xs: sorted(x if isinstance(x, str) else x['path'] for x in xs)
        for a, n in drive.AREAS.items():
            kids = sorted([r['path'] for r in all if drive.area(r) == a] + [b for b in drive.AREAS if b.rpartition('/')[0] == a])
            for w in (drive.called(a), drive.called(a).replace('-', ' ').title(), a): s.assertEqual(name(drive.match(w)), kids)      # the countries or states right below
        every = lambda xs: [r for x in xs for r in (every(drive.below(x)) if isinstance(x, str) else [x])]; s.assertEqual(sorted(r['id'] for r in every([a for a in drive.AREAS if '/' not in a])), sorted(r['id'] for r in all)); s.assertIn('europe/germany', name(drive.match('europe')))       # the continents together contain each one exactly once
        one = lambda w: [r['id'] for r in drive.match(w)]
        for w, id in (('South Korea', 'south-korea'), ('switzerland', 'switzerland'), ('Madrid', 'madrid'), ('barcelona', 'cataluna'), ('scotland', 'scotland'), ('new york', 'new-york'), ('Texas', 'texas'), ('virginia', 'virginia'), ('Bavaria', 'bayern'), ('quebec', 'quebec')): s.assertEqual(one(w), [id])
        s.assertEqual(one('Georgia'), ['georgia', 'us-georgia'])                                                       # a country and a state with the same name
        for w in [*drive.AREAS.values(), *(r['name'] for r in all)]: s.assertEqual(drive.match(w), [], w)              # names in commands are English only
        code, said = s.run_('get', '유럽'); s.assertEqual(code, 1); s.assertIn('영어로 적는다', said); s.assertIn('영어로 적는다', s.run_('maps', '유럽')[1])
        s.assertNotRegex(s.run_('--help')[1], r'(get|maps|--map|drive\.py) [<\[]?[가-힣]')
        for said in (s.run_('--help')[1], s.run_()[1]):
            for a, n in drive.AREAS.items(): s.assertRegex(said, rf'(?m)^ +{drive.called(a)} +{n}: .*{len(drive.below(a))}곳$')
        listed = s.run_('maps')[1]; [s.assertIn(f"\n  {r['id']} ", listed) for r in all]; s.assertRegex(s.run_('maps', 'europe')[1], r'(?s)germany .*독일: 주·지방 16곳.*norway'); s.assertIn('california', s.run_('maps', 'us')[1])
    def test_choose(s):
        n = lambda a, id: str([x if isinstance(x, str) else x['id'] for x in drive.below(a)].index(id) + 1)
        def go(xs, *typed, **k):
            with unittest.mock.patch.object(drive, 'answer', lambda q, t=iter(typed): next(t)), contextlib.redirect_stdout(io.StringIO()): return [r['id'] for r in drive.choose(xs, **k)]
        top = list(drive.AREAS); eu = drive.below('europe'); at = str(top.index('europe') + 1)
        s.assertEqual(go(top, at, n('europe', 'switzerland'), '', ''), ['switzerland'])                                # Europe → Switzerland → back → end
        s.assertEqual(go(eu, n('europe', 'norway') + ' ' + n('europe', 'europe/germany'), n('europe/germany', 'bayern') + ',' + n('europe/germany', 'berlin'), '', ''), ['norway', 'bayern', 'berlin'])      # one country, then into Germany for two states
        s.assertEqual(go(top, 'us', 'texas', 'new york, ohio', '', 'europe', 'austria switzerland', 'spain', 'madrid', '', '', 'south-korea', ''), ['texas', 'new-york', 'ohio', 'austria', 'switzerland', 'madrid', 'south-korea'])      # going around and picking in several places
        s.assertEqual(go(eu, '', '99', 'x', '캘리포니아', 'norway nowhere', 'norway', 'sweden', 'norway', ''), ['sweden'])      # does not end while nothing is chosen. A wrong word is asked again, and typing a map again takes it out
        s.assertEqual(go(top, 'georgia', '2', '', ''), ['us-georgia'])
        for a in top:                                                                                                  # there is no way to take a whole area
            with s.assertRaises(StopIteration): go(top, drive.called(a), '0', '', '0', a, '', '')
        with unittest.mock.patch.object(drive, 'answer', lambda q, t=iter(['nunavut', 'nunavut', 'nunavut', '']): next(t)), contextlib.redirect_stdout(io.StringIO()) as o: drive.choose(drive.below('north-america/canada'))
        s.assertEqual(o.getvalue().count('차에는 합쳐 1000 MB쯤, 한 장은 700 MB쯤까지 들어간다'), 2); s.assertRegex(o.getvalue(), r'nunavut +2146 MB! '); s.assertIn('! 는 한 장이', o.getvalue())      # says so while choosing if it is too large
    def get(s, *words, typed):
        with unittest.mock.patch.object(drive, 'answer', lambda q, t=iter(typed): next(t)): return s.run_('get', *words)
    def test_get_region(s):
        rows = drive.match('japan'); at = {r['id']: str(n) for n, r in enumerate(rows, 1)}
        code, said = s.get('japan', 'taiwan', typed=['nowhere', '99', f"{at['kanto']} {at['shikoku']}", '']); s.assertEqual(code, 0); s.assertEqual([f.stem for f in drive.held()], ['kanto', 'shikoku', 'taiwan']); s.assertIn('지도 3장', said)
        s.assertEqual(s.get('japan', typed=['1 2 3 4 5 6 7 8', ''])[0], 0); s.assertEqual(len(drive.held()), 9); s.assertEqual(Server.whole, 3 + 6)      # all eight. The two already here are not downloaded again
        with unittest.mock.patch.object(drive.shutil, 'disk_usage', lambda p: unittest.mock.Mock(free=2e9)): code, said = s.get('europe', typed=['norway poland', ''])
        s.assertEqual(code, 1); s.assertIn('비어 있어야', said); s.assertIn('건너뛴다', said); s.assertEqual(len(drive.held()), 9)                       # if they do not all fit, it stops before downloading any
    def build(s, *args, typed=()):
        """Runs build and answers the questions with typed, one after another. Gradle and the APK check are left out."""
        drive.APK = s.dir / 'a.apk'; drive.APK.write_bytes(b'PK' + bytes(200000)); typed = iter(typed); patch = unittest.mock.patch
        def reply(question):
            print(question)
            try: return next(typed)
            except StopIteration: raise EOFError
        with patch.object(drive, 'apk', lambda offline: None), patch.object(drive, 'inspect', lambda: None), patch.object(drive, 'jdk', lambda: None), patch.object(drive, 'sdk', lambda: None), patch('builtins.input', reply): return s.run_('build', *args)
    def made(s): return sorted(f.name for f in drive.OUT.iterdir())
    def test_build_two_files(s):
        two = ['NEMESIS.data', drive.app_id() + '.zip']; code, said = s.build(typed=['', '3', 'x', '1']); s.assertEqual((code, s.made()), (0, two)); s.assertIn('지도 미포함', said); s.assertIn(str(drive.OUT), said)      # a strange answer is asked again
        s.assertEqual((drive.OUT / 'NEMESIS.data').read_text(), f'[nemesis]\nversion=1.0\ntype=install\npath={two[1]}\n'); s.assertEqual(Server.whole, 0)
        s.assertEqual(s.build('--no-map', '--offline')[0], 0); s.assertEqual(s.made(), two)
    def test_build_picks_region(s):
        japan = str([a for a in drive.AREAS].index('asia/japan') + 1); rows = drive.find('asia/japan', drive.regions()); at = {r['id']: str(n) for n, r in enumerate(rows, 1)}
        code, said = s.build(typed=['2', japan, '99', f"{at['kanto']}, {at['kansai']}", '', '']); s.assertEqual(code, 0); s.assertIn('받아 둔 지도가 없다', said); s.assertIn('100%', said)      # two by number
        s.assertEqual([n for n in s.made() if n.endswith('.map')], ['kansai.map', 'kanto.map']); s.assertEqual((drive.OUT / 'kanto.map').read_bytes(), Server.body); s.assertEqual(Server.whole, 2)
        code, said = s.build(typed=['2', '1']); s.assertIn('다른 지역 받기', said); s.assertEqual([n for n in s.made() if n.endswith('.map')], ['kansai.map']); s.assertEqual(Server.whole, 2)      # from what was downloaded. The one from last time goes out, and nothing is downloaded again
        s.assertEqual(s.build(typed=['2', '1 3', 'nowhere', 'japan', '', 'south-korea', ''])[0], 0); s.assertEqual([n for n in s.made() if n.endswith('.map')], ['kansai.map', 'south-korea.map'])      # one more by name on top of what was downloaded
        s.assertEqual(s.build(typed=['1'])[0], 0); s.assertEqual(len(s.made()), 2); s.assertEqual(len(drive.held()), 3)                    # switching to no map leaves only the two files. The downloaded maps stay
    def test_build_region_name(s):
        rows = drive.match('japan'); at = {r['id']: str(n) for n, r in enumerate(rows, 1)}; maps = lambda: [n[:-4] for n in s.made() if n.endswith('.map')]
        code, said = s.build('--map', 'japan', typed=[at['shikoku'], '']); s.assertEqual((code, maps()), (0, ['shikoku'])); s.assertNotIn('건너뛴다', said)
        code, said = s.build(typed=['2', '2', 'europe', '', 'japan', '1 2 3 4 5 6 7 8', '', '']); s.assertEqual((code, len(maps())), (0, 8)); s.assertIn('노르웨이', said); s.assertIn('건너뛴다', said); s.assertEqual(s.build('--map', 'georgia')[0], 1)      # name of an area, back, eight maps. Says so if they do not fit in the car
    def test_build_words(s):
        s.assertEqual(s.build('--map', 'kanto', 'Kanto, Japan')[0], 0); s.assertEqual((Server.whole, len(s.made())), (1, 3))
        for wrong in (['--map'], ['kanto'], ['--no-map', 'kanto'], ['--no-map', '--map', 'kanto'], ['--maps'], ['--map', 'japan'], ['--map', 'taiwan', '--offline'], []): s.assertEqual(s.build(*wrong)[0], 1, wrong)
        s.assertEqual((Server.whole, len(s.made())), (1, 3)); (drive.MAPS / 'kanto.map').write_bytes(Server.body[:-1])
        s.assertEqual(s.build('--map', 'kanto')[0], 0); s.assertEqual(Server.whole, 2)                                 # a map that was cut off counts as missing and is downloaded again
        (drive.MAPS / 'kanto.map').unlink(); (drive.OUT / 'com.old.id.zip').write_bytes(b'x'); s.build('--no-map'); s.assertEqual(len(s.made()), 2); s.assertEqual(len(drive.held()), 1)      # the only copy of a map is moved, not deleted
    def test_areas(s): s.assertEqual({drive.area(r) for r in drive.regions()}, set(drive.AREAS))
    def test_bundle(s):
        drive.PKG = s.dir / 'pkg'; (drive.PKG / 'scripts').mkdir(parents=True); (drive.PKG / 'NEMESIS.data').write_bytes(b'[nemesis]\r\nid=com.other.car\r\npackage-version=1.2.3\r\n'); (drive.PKG / 'scripts/post.sh').write_bytes(b'#!/system/bin/sh\r\nAPP=@APP_ID@\r\n'); (drive.PKG / '.DS_Store').write_bytes(b'x')
        drive.APK = s.dir / 'a.apk'; drive.APK.write_bytes(b'PK\r\n\x00')
        for own in [True] + [False] * bool(drive.nemesis()):                                                         # our own packing and the NEMESIS assembler give the same result
          with (unittest.mock.patch.object(drive, 'nemesis', lambda: None) if own else contextlib.nullcontext()), contextlib.redirect_stdout(io.StringIO()): drive.bundle(s.dir / 'z.zip', ['a', 'b'])
          with zipfile.ZipFile(s.dir / 'z.zip') as z:
            s.assertEqual({i.filename: i.external_attr >> 16 for i in z.infolist()}, {'NEMESIS.data': 0o100644, 'scripts/post.sh': 0o100755, 'app/drive.apk': 0o100644, 'icon.png': 0o100644, 'maps.txt': 0o100644}); s.assertTrue(z.read('icon.png').startswith(b'\x89PNG\r\n'))      # line breaks are not touched in a picture
            s.assertEqual(z.read('scripts/post.sh'), b'#!/system/bin/sh\nAPP=com.other.car\n'); s.assertEqual(z.read('app/drive.apk'), b'PK\r\n\x00'); s.assertEqual(z.read('maps.txt'), b'a\nb\n')
        s.assertEqual((drive.app_id(), drive.version()), ('com.other.car', '1.2.3'))
        for v in ('1.2.3.1', '1.2', '1.2.3.1.1', '1.2.3-hotfix1', '1.2.3.'):                                         # a hotfix has a fourth number. NEMESIS takes only numbers and dots
            (drive.PKG / 'NEMESIS.data').write_text(f'id=com.other.car\npackage-version={v}\n'); s.assertEqual(drive.version(), v) if v == '1.2.3.1' else s.assertRaises(drive.Stop, drive.version)
        for wrong in ('id=nodot', 'id=com.1car', 'id=', 'name=x'):
            (drive.PKG / 'NEMESIS.data').write_text(wrong + '\npackage-version=1.0.0\n'); s.assertRaises(drive.Stop, drive.app_id)
    def test_nemesis(s):
        old = s.dir / 'old/native'; old.mkdir(parents=True)
        with unittest.mock.patch.dict(os.environ, NEMESIS_SRC=str(old)):
            s.assertRaisesRegex(drive.Stop, 'nemesis.h가 없다', drive.nemesis); (old / 'nemesis.h').write_text('#define NEMESIS_VERSION "1.16.7"\n'); s.assertRaisesRegex(drive.Stop, '1.16.7이다', drive.nemesis)
            (old / 'nemesis.h').write_text('#define NEMESIS_VERSION "1.20.0"\n'); s.assertEqual(drive.nemesis(), old)
        with unittest.mock.patch.dict(os.environ): os.environ.pop('NEMESIS_SRC', None); s.assertIsNone(drive.nemesis())      # its packager is a program: only a folder that was named is used
        if not drive.nemesis(): s.skipTest('NEMESIS 소스가 없다')
        drive.PKG = s.dir / 'pkg'; drive.PKG.mkdir(); drive.APK = s.dir / 'a.apk'; drive.APK.write_bytes(b'PK'); (drive.PKG / 'NEMESIS.data').write_text('[nemesis]\nversion=1.2\nid=com.other.car\npackage-version=1.0.0\ndetailed-desc=' + 'x' * 257 + '\n')
        s.assertRaisesRegex(drive.Stop, 'detailed-desc is 257', drive.bundle, s.dir / 'z.zip', [])                    # what the car would refuse stops here
    def test_half(s):                                                                                       # a copy that breaks off (full disk) leaves nothing that looks finished
        s.assertEqual(s.build('--map', 'kanto')[0], 0); s.assertIn('NEMESIS.data', s.made()); (drive.OUT / 'kanto.map').unlink(); real = drive.shutil.copyfile
        def full(f, to):
            if '.map' in Path(to).name: Path(to).write_bytes(b'half'); raise OSError(28, 'No space left on device')
            return real(f, to)
        with unittest.mock.patch.object(drive.shutil, 'copyfile', full): code, said = s.build('--map', 'kanto')
        s.assertEqual(code, 1); s.assertIn('No space left', said); s.assertEqual([n for n in s.made() if '.map' in n or n == 'NEMESIS.data'], []); s.assertEqual(s.build('--map', 'kanto')[0], 0); s.assertIn('kanto.map', s.made())
    def test_jdk(s):                                                                                        # one that cannot be run on this computer is passed over
        bad = s.dir / 'bad/bin'; bad.mkdir(parents=True); [((bad / n).write_bytes(b'no program'), (bad / n).chmod(0o644)) for n in ('java' + drive.EXE, 'javac' + drive.EXE)]
        with unittest.mock.patch.dict(os.environ, JAVA_HOME=str(bad.parent)): s.assertNotEqual(drive.jdk(), bad.parent)
    def test_id_in_one_place(s):
        root = Path(drive.__file__).parent; mine = drive.app_id(); files = [root / 'drive.py', root / 'app/build.gradle', *(root / 'nemesis').rglob('*.sh'), *(root / 'app/src/main').rglob('*.java'), root / 'app/src/main/AndroidManifest.xml']
        s.assertGreater(len(files), 20); s.assertEqual([f.name for f in files if re.search(rf'(?<!package )(?<!namespace .){re.escape(mine)}(?!\.[A-Z])', f.read_text(encoding='utf-8'))], [])
    def test_key(s):
        f = s.dir / 'home/debug.keystore'; java = drive.jdk()
        with unittest.mock.patch.dict(os.environ, ANDROID_USER_HOME=str(f.parent)):
            code, said = s.run_('key'); s.assertEqual(code, 0); mine = drive.signer(java); s.assertRegex(mine, '^[0-9a-f]{64}$'); s.assertIn(mine[:8], said)
            old = f.read_bytes(); s.assertIn('이미 있다', s.run_('key')[1]); s.assertEqual(f.read_bytes(), old)            # an existing key is never overwritten
            f.write_bytes(b'broken'); s.assertEqual(s.run_('key')[0], 1); s.assertEqual(f.read_bytes(), b'broken')
            f.unlink(); s.run_('key'); s.assertNotEqual(drive.signer(java), mine)                                          # a different key on every computer
    def test_build_makes_key(s):
        f = s.dir / 'home/debug.keystore'; patch = unittest.mock.patch
        with patch.dict(os.environ, ANDROID_USER_HOME=str(f.parent)), patch.object(drive, 'sdk', lambda: s.dir), patch.object(drive, 'HERE', s.dir):      # there is no Gradle in this folder, so the build fails. This checks what comes before
            s.assertIn('아직  서명 키', s.run_('check')[1]); s.assertFalse(f.exists())                                       # only looking does not make one
            code, said = s.run_('build', '--no-map'); s.assertEqual(code, 1); s.assertIn('새로 만들었다', said); old = f.read_bytes()
            s.assertNotIn('새로 만들었다', s.run_('build', '--no-map')[1]); s.assertEqual(f.read_bytes(), old)
            f.write_bytes(b'broken'); s.assertIn('읽을 수 없다', s.run_('build', '--no-map')[1]); s.assertEqual(f.read_bytes(), b'broken')
    def test_words(s):
        s.assertEqual(s.run_()[0], 0); s.assertEqual(s.run_('--help')[0], 0); s.assertEqual(s.run_('nope')[0], 2); s.assertEqual(s.run_('pack')[0], 2); s.assertEqual(s.run_('get')[0], 1)
    def test_wiki(s):                                                                                       # the list of maps in the wiki matches the list in the app
        for L in (map_list.EN, map_list.KO): s.assertEqual((map_list.WIKI / L['file']).read_text(encoding='utf-8'), map_list.page(L), 'python3 tools/map_list.py')

if __name__ == '__main__': unittest.main()
