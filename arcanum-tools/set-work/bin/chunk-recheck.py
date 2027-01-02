#!/usr/bin/env python3
"""Takes out of a chunk, as a worker starts on it, each card another plan did or is doing: set plans are made days apart, and
the planner (PlansInFlight.kt) only sees what was there then. sync-master.sh <CODE> <chunk> runs it, after bringing master in.
A card leaves when
- it's on supported-cards.txt now (unless its entry says the planner kept it: listed there, but not fully played);
- a plan that got its DONE file after this one was made has it in its plan.tsv;
- a plan that isn't done but has started (it has a base snapshot) has it in its chunks. Of two plans with one card the first to
  start keeps it: a plan not started yet loses the card in its own check.
It leaves every chunk file of this plan, so others don't take it for this plan's work, and plan.tsv says SUPPORTED or COMES.
The chunk file, the coordinator's log and the output say where it went. One check at a time on the machine.
Usage: chunk-recheck.py <CODE> <chunk, as 03 or 03a> [--plans <set-plans folder>] [--supported <supported-cards.txt>]"""
import argparse, datetime, fcntl, glob, os, re, sys

KEPT = 'on supported-cards.txt, but not fully played'  # SetPlan.kt, LISTED_BUT_NOT_PLAYED
CHUNK = re.compile(r'(\d+[a-z]?)\.md')  # PlansInFlight.kt: not the notes (03-prep.md)
here = os.path.dirname(os.path.abspath(__file__))
parser = argparse.ArgumentParser(usage=__doc__)
parser.add_argument('code'); parser.add_argument('chunk')
parser.add_argument('--plans', default=os.path.expanduser('~/projects/atw-cache/set-plans'))
parser.add_argument('--supported', default=os.path.join(here, '../../src/main/resources/arcanum/tools/supported-cards.txt'))
args = parser.parse_args()
code = args.code.upper(); own = os.path.join(args.plans, code)


def read(path):
    with open(path, encoding='utf8') as f: return f.read()


def write(path, text):
    with open(path + '.part', 'w', encoding='utf8') as f: f.write(text)
    os.replace(path + '.part', path)


def chunk_files(plan):
    for f in sorted(glob.glob(os.path.join(plan, 'chunks', '*.md'))):
        m = CHUNK.fullmatch(os.path.basename(f))
        if m: yield m.group(1), f


def parts(text):
    """A chunk file as what comes before its first card, and each card's (name, entry)."""
    split = re.split(r'^(?=## )', text, flags=re.M)
    return split[0], [(e.split('\n', 1)[0][3:].strip(), e) for e in split[1:]]


def supported_cards():
    names, comment, going = {}, [], False
    for l in map(str.strip, read(args.supported).splitlines()):
        if l.startswith('#'):
            if not going: comment = []
            comment.append(l[1:].strip())
        elif l: names.setdefault(l, ' '.join(comment))
        going = l.startswith('#')
    return names


def other_plans():
    for d in sorted(os.listdir(args.plans)):
        if re.fullmatch(r'[A-Z0-9]+', d) and d != code and os.path.isdir(os.path.join(args.plans, d)): yield d, os.path.join(args.plans, d)


def elsewhere():
    """card -> (verdict, where it went), from the plans beside this one."""
    found = {}
    made = os.path.getmtime(os.path.join(own, 'digest.md'))  # only the planner writes it
    for name, plan in other_plans():
        done = os.path.join(plan, 'DONE'); tsv = os.path.join(plan, 'plan.tsv')
        if os.path.exists(done):
            if os.path.getmtime(done) <= made or not os.path.isfile(tsv): continue
            for l in read(tsv).splitlines():
                if not l.startswith('#'): found[l.split('\t')[0]] = ('SUPPORTED', f'done with {name}')
        elif os.path.exists(os.path.join(plan, 'parser-base.snapshot')):
            for number, f in chunk_files(plan):
                for card, _ in parts(read(f))[1]: found.setdefault(card, ('COMES', f'comes with {name}, chunk {number}'))
    return found


def check():
    target = dict(chunk_files(own)).get(args.chunk)
    if not target: sys.exit(f'chunk-recheck.py: no chunk {args.chunk} in {own}/chunks')
    listed, others, left = supported_cards(), elsewhere(), {}
    cards = parts(read(target))[1]
    for card, entry in cards:
        front = card.split(' // ')[0]
        comment = listed.get(card, listed.get(front))
        if comment is not None and KEPT not in entry: left[card] = ('SUPPORTED', comment)
        elif card in others: left[card] = others[card]
    if not left:
        print(f'Chunk {args.chunk}: no card of it is done or under way elsewhere')
        return
    today = datetime.date.today().isoformat()
    lines = [f'{card}: {verdict}, {where}' for card, (verdict, where) in left.items()]
    for number, f in chunk_files(own):
        head, entries = parts(read(f))
        kept = [e for c, e in entries if c not in left]
        if f != target and len(kept) == len(entries): continue
        unread = sum('\nVerdict: UNREAD' in e for e in kept)
        head = re.sub(r'^\d+ cards, \d+ unread', f'{len(kept)} cards, {unread} unread', head, count=1, flags=re.M)
        gone = [l for c, l in zip(left, lines) if c in {c for c, _ in entries}]
        write(f, head.rstrip('\n') + '\n' + ''.join(f'Left out {today} (another plan\'s card, not yours): {l}\n' for l in gone) + '\n' + ''.join(kept))
    tsv = os.path.join(own, 'plan.tsv')
    rows = [l.split('\t') for l in read(tsv).splitlines()]
    for r in rows:
        if r[0] in left and len(r) > 2: r[1], r[2] = left[r[0]]
    write(tsv, '\n'.join('\t'.join(r) for r in rows) + '\n')
    with open(os.path.join(own, 'coordinator-log.md'), 'a', encoding='utf8') as f:
        f.write(f'- {today} chunk {args.chunk} start: left out, done or under way elsewhere: {"; ".join(lines)}\n')
    print(f'Chunk {args.chunk}: {len(left)} of {len(cards)} cards left out, {len(cards) - len(left)} to do')
    print('\n'.join('  ' + l for l in lines))


with open(os.path.join(args.plans, '.chunk-recheck.lock'), 'w') as lock:
    fcntl.flock(lock, fcntl.LOCK_EX)
    check()
