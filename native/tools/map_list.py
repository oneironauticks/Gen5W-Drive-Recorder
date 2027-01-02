#!/usr/bin/env python3
"""Makes the lists of maps in the wiki (wiki/Map-list.md and its Korean version) from the list in the app (regions.json). Run it when that list changes: python3 tools/map_list.py"""
import re, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import drive

WIKI = Path(__file__).resolve().parents[2] / 'wiki'
SERVER = drive.SERVER                                                                   # read once: the tests point drive.py at a server of their own
TITLES = {a['path']: a['en'] for a in drive.NAMES}
nation = lambda a: '/' not in a and a != 'russia'                                       # does it contain countries (or else states or regions)
anchor = lambda t: re.sub(r'[^\w\- ]', '', t.lower()).replace(' ', '-')                 # the name GitHub gives to a heading
size = lambda mb: ('**{}**' if mb > drive.ONE else '{}').format(f'{mb / 1000:.1f} GB' if mb >= 1000 else f'{mb} MB')
link = lambda r, L: f"[{size(r['mb'])}]({SERVER}{r['path']})" + ('' if r['path'].endswith(f"/{r['id']}.map") else L['rename'].format(id=r['id']))   # the server's file has another name (Georgia, USA): say how to rename it

EN = dict(rename=', rename the file to `{id}.map`', title=lambda a: TITLES[a], name=lambda r, a: r['en'].rsplit(', ', 1)[0],
    count=lambda a, n: f"{n} {'countries and territories' if nation(a) else 'states or regions'}", file='Map-list.md',
    top='English | [한국어](지도-목록)\n\nThese are the {n} maps the app can use. Click the size of a map to download it from the map server. You always get the newest version. To download several maps at once, use [gen5w-maps](Maps#download-maps-with-gen5w-maps).\n\nUse the name in the second column in commands, for example `gen5w-maps get norway`. If you install a map along with the app, its file needs that name too, for example `norway.map`. The [Maps](Maps) page explains the other ways to get maps and how to install them.\n\nA size in **bold** is over 700 MB, so that map may not fit in the car. Sizes change a little with every update.',
    areas='Regions', head='| Region | Name to type | What is in it |', kids='| Map | Name to type | Download |', see='see [{t}](#{k})')
KO = dict(rename=', 파일 이름을 `{id}.map`으로 바꾸기', title=lambda a: drive.AREAS[a], name=lambda r, a: r['name'][len(drive.AREAS[a]) + 1:] if r['name'].startswith(drive.AREAS[a] + ' ') else r['name'],
    count=lambda a, n: f"{'나라와 지역' if nation(a) else '주·지방'} {n}곳", file='지도-목록.md',
    top='[English](Map-list) | 한국어\n\n앱에서 쓸 수 있는 지도 {n}장입니다. 크기를 누르면 지도 서버에서 그 지도를 받습니다. 받는 것은 늘 최신 지도입니다. 여러 장을 한 번에 받을 때는 [gen5w-maps](지도#gen5w-maps로-지도-받기)를 쓰세요.\n\n둘째 칸의 이름은 `gen5w-maps get norway`처럼 명령에 씁니다. 지도를 앱과 함께 설치할 때는 파일 이름도 `norway.map`처럼 이 이름이어야 합니다. 지도를 받는 다른 방법과 넣는 방법은 [지도](지도) 페이지에 있습니다.\n\n크기가 **굵은 글씨**인 지도는 700 MB가 넘어서 차에 안 들어갈 수 있습니다. 크기는 업데이트할 때마다 조금씩 달라집니다.',
    areas='지역', head='| 지역 | 명령에 적는 이름 | 들어 있는 것 |', kids='| 지도 | 명령에 적는 이름 | 받기 |', see='[{t}](#{k}) 항목에')

def page(L):
    kids = {a: drive.below(a) for a in drive.AREAS}; out = [L['top'].format(n=len(drive.regions())), '', f"## {L['areas']}", L['head'], '|---|---|---|']
    out += [f"| {'└ ' if '/' in a else ''}[{L['title'](a)}](#{anchor(L['title'](a))}) | `{drive.called(a)}` | {L['count'](a, len(k))} |" for a, k in kids.items()]
    for a, ks in kids.items():
        out += ['', f"## {L['title'](a)}", L['kids'], '|---|---|---:|']
        out += [f"| {L['title'](k)} | `{drive.called(k)}` | {L['see'].format(t=L['title'](k), k=anchor(L['title'](k)))} |" if isinstance(k, str) else f"| {L['name'](k, a)} | `{k['id']}` | {link(k, L)} |" for k in ks]
    return '\n'.join(out) + '\n'

if __name__ == '__main__':
    for L in (EN, KO): (WIKI / L['file']).write_bytes(page(L).encode('utf-8')); print('wiki/' + L['file'])
