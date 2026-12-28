#!/usr/bin/env python3
"""Makes the lists of maps in the wiki (wiki/Map-list.md and its Korean version) from the list in the app (regions.json). Run it when that list changes: python3 tools/map_list.py"""
import re, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import drive

WIKI = Path(__file__).resolve().parents[2] / 'wiki'
TITLES = {'australia-oceania': 'Australia and Oceania', 'north-america/us': 'United States'}
nation = lambda a: '/' not in a and a != 'russia'                                       # does it contain countries (or else states or regions)
anchor = lambda t: re.sub(r'[^\w\- ]', '', t.lower()).replace(' ', '-')                 # the name GitHub gives to a heading
size = lambda mb: f'**{mb / 1000:.1f} GB**' if mb >= 1000 else f'**{mb} MB**' if mb > drive.ROOM else f'{mb} MB'

EN = dict(title=lambda a: TITLES.get(a) or drive.called(a).replace('-', ' ').title(), name=lambda r, a: r['en'].rsplit(', ', 1)[0],
    count=lambda a, n: f"{n} {'countries and territories' if nation(a) else 'states or regions'}", file='Map-list.md',
    top='English | [한국어](지도-목록)\n\nThese are the {n} maps you can download with the app or the build tool. Use the name in the second column in commands and as the file name on a USB drive, for example `./drive.py get norway` or `norway.map`. The [Maps](Maps) page explains how to get them.\n\nSizes in **bold** are over 500 MB, which is about all the room the car has for maps. Sizes change a little with every update.',
    areas='Regions', head='| Region | Name to type | What is in it |', kids='| Map | Name to type | Size |', see='see [{t}](#{k})')
KO = dict(title=lambda a: drive.AREAS[a], name=lambda r, a: r['name'][len(drive.AREAS[a]) + 1:] if r['name'].startswith(drive.AREAS[a] + ' ') else r['name'],
    count=lambda a, n: f"{'나라와 지역' if nation(a) else '주·지방'} {n}곳", file='지도-목록.md',
    top='[English](Map-list) | 한국어\n\n앱이나 빌드 도구로 받을 수 있는 지도 {n}장입니다. 둘째 칸의 이름은 `./drive.py get norway`처럼 명령에 쓰고, `norway.map`처럼 USB에 넣는 파일 이름으로도 씁니다. 받는 방법은 [지도](지도) 페이지에 있습니다.\n\n크기가 **굵은 글씨**인 지도는 500 MB가 넘습니다. 차에 넣을 수 있는 지도를 모두 합쳐도 그 정도입니다. 크기는 업데이트할 때마다 조금씩 달라집니다.',
    areas='지역', head='| 지역 | 명령에 적는 이름 | 들어 있는 것 |', kids='| 지도 | 명령에 적는 이름 | 크기 |', see='[{t}](#{k}) 항목에')

def page(L):
    kids = {a: drive.below(a) for a in drive.AREAS}; out = [L['top'].format(n=len(drive.regions())), '', f"## {L['areas']}", L['head'], '|---|---|---|']
    out += [f"| {'└ ' if '/' in a else ''}[{L['title'](a)}](#{anchor(L['title'](a))}) | `{drive.called(a)}` | {L['count'](a, len(k))} |" for a, k in kids.items()]
    for a, ks in kids.items():
        out += ['', f"## {L['title'](a)}", L['kids'], '|---|---|---:|']
        out += [f"| {L['title'](k)} | `{drive.called(k)}` | {L['see'].format(t=L['title'](k), k=anchor(L['title'](k)))} |" if isinstance(k, str) else f"| {L['name'](k, a)} | `{k['id']}` | {size(k['mb'])} |" for k in ks]
    return '\n'.join(out) + '\n'

if __name__ == '__main__':
    for L in (EN, KO): (WIKI / L['file']).write_text(page(L), encoding='utf-8', newline='\n'); print('wiki/' + L['file'])
