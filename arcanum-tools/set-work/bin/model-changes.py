"""The cards a set's work changed outside it: supported and cube cards whose model changed, and cards no longer read. They
don't hold a chunk's merge, but each stays listed until it has a reason, and the set can't close before (owner, 2027-01-02).
  model-changes.py list <CODE> <diff folder> <commit>      set-tests.sh --diff: adds what its comparison found
  model-changes.py explain <CODE> <reason> <card> [...]    a reason for what is listed of those cards now
  model-changes.py open <CODE>                             prints the cards without a reason; exit 1 if there are any
A reason goes for the card's model as listed: when the model changes again, the card is listed again.
In <plan>: model-changes.tsv (card, model's hash, what changed, commit) and model-changes-explained.tsv (card, hash, reason)."""
import fcntl, hashlib, json, os, re, sys

if len(sys.argv) < 3: sys.exit(__doc__)
command, code, args = sys.argv[1], sys.argv[2].upper(), sys.argv[3:]
plan = os.path.expanduser(f'~/projects/atw-cache/set-plans/{code}')
LISTED, EXPLAINED = f'{plan}/model-changes.tsv', f'{plan}/model-changes-explained.tsv'
GROUPS = {'Supported sets': 'supported', 'Cube': 'cube', 'Any card, stopped': 'no longer read'}


def rows(path):
    if not os.path.exists(path): return []
    with open(path, encoding='utf8') as f: return [l.rstrip('\n').split('\t') for l in f if l.strip()]


def add(path, new):
    with open(path, 'a', encoding='utf8') as f: f.writelines('\t'.join(r) + '\n' for r in new)


def unexplained():
    done = {(r[0], r[1]) for r in rows(EXPLAINED)}
    return [r for r in rows(LISTED) if (r[0], r[1]) not in done]


def found(folder):
    """card -> what changed, from the comparison's report; the set's own cards only when they're no longer read."""
    with open(f'{plan}/cards.json', encoding='utf8') as f: mine = {c['name'] for c in json.load(f)}
    cards, kind = {}, None
    with open(f'{folder}/parser-diff.txt', encoding='utf8') as f:
        for l in f:
            if l.strip() and not l.startswith(' '): kind = next((k for g, k in GROUPS.items() if l.startswith(g)), None)
            elif kind and re.match(r'  \S', l):
                card = re.sub(r' (at \d+|\[[a-z-]+\])$', '', l.strip())
                if kind != 'supported' or card not in mine: cards.setdefault(card, []).append(kind)
    return cards


with open(f'{plan}/.model-changes.lock', 'w') as lock:
    fcntl.flock(lock, fcntl.LOCK_EX)
    if command == 'list' and len(args) == 2:
        cards, models = found(args[0]), {}
        with open(f'{args[0]}/base.current.snapshot', encoding='utf8') as f:
            next(f)
            for l in f:
                p = l.split('\t', 4)
                if p[1] in cards: models.setdefault(p[1], hashlib.sha1()).update(p[4].encode())
        known = {(r[0], r[1]) for r in rows(LISTED)}
        new = [(c, models[c].hexdigest()[:12] if c in models else 'gone', ', '.join(k), args[1][:9]) for c, k in cards.items()]
        add(LISTED, [r for r in new if (r[0], r[1]) not in known])
    elif command == 'explain' and len(args) >= 2:
        reason = ' '.join(args[0].split())
        if not reason: sys.exit('model-changes.py: the reason is empty')
        listed = unexplained()
        missing = [c for c in args[1:] if c not in {r[0] for r in listed}]
        if missing: sys.exit(f'model-changes.py: not listed without a reason (nothing written): {"; ".join(missing)}')
        add(EXPLAINED, [(r[0], r[1], reason) for r in listed if r[0] in args[1:]])
    elif command == 'open' and not args:
        listed = unexplained()
        if listed:
            print(f'{len(listed)} changed cards without a reason (check each against its text, then check-and-merge.sh --explain {code.lower()} "<reason>" "<card>" ...):')
            for card, _, kind, commit in listed: print(f'  {card} ({kind}, {commit})')
            sys.exit(1)
    else: sys.exit(__doc__)
