#!/usr/bin/env python3
"""Prints a set's cards (every face: name, mana cost, type line, oracle text) from <plan>/cards.json, the set's extract of the
pinned AllPrintings. The extract is written on first use: loading AllPrintings takes about 4.6 GB outside the build's memory
cap, so it happens once per set and at most once at a time on this machine (lock ~/projects/atw-cache/locks/allprintings.lock).
A card list (<plan>/names.txt, one card name per line; README.md, "Card lists") gives the first playable paper printing of
each of its cards, as the Gradle tools do (CardList.kt); its extract is written again when names.txt changes.
Never load AllPrintings.json.gz yourself; use this.
Usage: set-cards.py <CODE> [card name ...]   (no names: every card of the set; --names: only the card names, one per line)"""
import fcntl, gzip, json, os, sys

if len(sys.argv) < 2: sys.exit(__doc__)
code = sys.argv[1].upper()
args = sys.argv[2:]
cache = os.path.expanduser('~/projects/atw-cache')
plan = os.path.join(cache, 'set-plans', code)
extract = os.path.join(plan, 'cards.json')
names_file = os.path.join(plan, 'names.txt')
FACE_KEYS = ('faceName', 'manaCost', 'type', 'text', 'power', 'toughness', 'loyalty', 'defense', 'side')
# layouts without a playable card of their own (EXCLUDED_LAYOUTS in ParserCorpus.kt)
EXCLUDED_LAYOUTS = {'token', 'double_faced_token', 'art_series', 'emblem', 'planar', 'scheme', 'vanguard', 'augment', 'host',
                    'reversible_card', 'sticker'}


def current():
    if not os.path.exists(extract): return False
    return not os.path.isfile(names_file) or os.path.getmtime(names_file) <= os.path.getmtime(extract)


def add_face(entry, c):
    face = {k: c.get(k) for k in FACE_KEYS if c.get(k) is not None}
    if face not in entry['faces']: entry['faces'].append(face)


def set_cards(records):
    cards = {}
    for c in records: add_face(cards.setdefault(c['name'], {'name': c['name'], 'layout': c.get('layout'), 'faces': []}), c)
    return list(cards.values())


def list_cards(data):
    with open(names_file, encoding='utf8') as f: lines = [l.strip() for l in f]
    names = list(dict.fromkeys(l for l in lines if l and not l.startswith(('#', '=='))))
    if not names: sys.exit(f'The card list {code} names no cards.')
    if code in data: sys.exit(f"{code} is both a set in the pinned MTGJSON file and a card list ({names_file}): rename the list's folder.")
    wanted, by_name, by_front = set(names), {}, {}
    for s in data.values():
        records = [c for c in s.get('cards', []) if not (c.get('isFunny') or c.get('isOnlineOnly') or c.get('isRebalanced'))]
        by_id = None
        for c in records:
            name = c['name']; front = name.split(' // ')[0]
            if c.get('side', 'a') != 'a' or c.get('layout') in EXCLUDED_LAYOUTS or name in by_name: continue
            if name not in wanted and front not in wanted: continue
            if by_id is None: by_id = {r['uuid']: r for r in records}
            faces = {r['uuid']: r for r in [by_id[i] for i in c.get('otherFaceIds', []) if i in by_id] + [c]}
            entry = {'name': name, 'layout': c.get('layout'), 'faces': []}
            for r in sorted(faces.values(), key=lambda r: (r.get('side', ''), r['uuid'])): add_face(entry, r)
            by_name[name] = entry; by_front.setdefault(front, entry)
    missing = [n for n in names if n not in by_name and n not in by_front]
    if missing: sys.exit(f'Names of the card list {code} without a playable paper card in the pinned MTGJSON file:\n' + '\n'.join('  ' + n for n in missing))
    return list({e['name']: e for e in (by_name.get(n) or by_front[n] for n in names)}.values())


def write_extract():
    os.makedirs(os.path.join(cache, 'locks'), exist_ok=True)
    with open(os.path.join(cache, 'locks', 'allprintings.lock'), 'w') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if current(): return  # another process wrote it while this one waited
        mtgjson = os.path.join(cache, 'AllPrintings.json.gz')
        if not os.path.isfile(mtgjson): sys.exit(f'No {mtgjson}: run arcanum-tools/set-work/bin/setup.sh first')
        with gzip.open(mtgjson, 'rt', encoding='utf8') as f: data = json.load(f)['data']
        if os.path.isfile(names_file): cards = list_cards(data)
        elif not data.get(code): sys.exit(f'No set {code} in {mtgjson}')
        else: cards = set_cards(data[code].get('cards', []))
        os.makedirs(plan, exist_ok=True)
        tmp = extract + '.tmp'
        with open(tmp, 'w', encoding='utf8') as f: json.dump(cards, f, ensure_ascii=False, indent=0)
        os.replace(tmp, extract)


if not current(): write_extract()
cards = json.load(open(extract, encoding='utf8'))
if args == ['--names']:
    for c in cards: print(c['name'])
    sys.exit()
wanted = {a.lower() for a in args}
shown = 0
for c in cards:
    if wanted and c['name'].lower() not in wanted and not any(f.get('faceName', '').lower() in wanted for f in c['faces']): continue
    shown += 1
    print(f"== {c['name']} ({c['layout']})")
    for f in c['faces']:
        stats = '/'.join(str(f[k]) for k in ('power', 'toughness') if k in f) or f.get('loyalty') or f.get('defense') or ''
        print(f"  {f.get('faceName', c['name'])} {f.get('manaCost', '')} | {f.get('type', '')} {stats}".rstrip())
        for line in (f.get('text') or '').splitlines(): print('    ' + line)
if wanted and shown < len(wanted): print(f'({len(wanted) - shown} of the names not found in {code})', file=sys.stderr)
