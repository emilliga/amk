"""Handover entries: one small Markdown file per entry, so parallel branches never conflict.

Entries live in docs/handover/entries/ as YYYY-MM-DD-HHMM-<slug>.md. The file name sorts newest last; nothing else
indexes them, so two branches adding entries never touch the same file. docs/handover.md is the archive up to
2 December 2026.

    python -I scripts/handover.py new "Android rc46 built and delivered"   # creates the file from the template, prints its path
    python -I scripts/handover.py list [N]                                  # the newest N entries (default 15), newest first
    python -I scripts/handover.py check                                     # file names and titles are well formed (used by tests)
"""
import datetime, pathlib, re, sys, unicodedata

ROOT = pathlib.Path(__file__).resolve().parent.parent
ENTRIES = ROOT / 'docs' / 'handover' / 'entries'
NAME = re.compile(r'^\d{4}-\d{2}-\d{2}-\d{4}-[a-z0-9]+(?:-[a-z0-9]+)*\.md$')
TEMPLATE = """# {title} · {date}

- **Owner's words:** "<quote, or 'none: maintenance'>"
- **Branch / commits:** <branch, commits; merged or not>
- **Feature map:** <docs/agent-workflow/feature-maps/<file>.md read before the change, or none: <why>>
- **What changed:**
  - <item>
- **Checks:** <what ran, with results>
- **Pending:** <what is not done or not verified, and who or what it waits for>
"""


def shown(path):
    try:
        return path.relative_to(ROOT).as_posix()
    except ValueError:
        return path.as_posix()


def slug(title):
    text = unicodedata.normalize('NFKD', title).encode('ascii', 'ignore').decode().lower()
    return re.sub(r'[^a-z0-9]+', '-', text).strip('-')[:60].strip('-') or 'entry'


def entries():
    return sorted(p for p in ENTRIES.glob('*.md'))


def title_of(path):
    first = path.read_text(encoding='utf-8').splitlines()[:1]
    return first[0][2:].strip() if first and first[0].startswith('# ') else ''


def new(title):
    now = datetime.datetime.now()
    ENTRIES.mkdir(parents=True, exist_ok=True)
    path = ENTRIES / f"{now:%Y-%m-%d-%H%M}-{slug(title)}.md"
    if path.exists():
        sys.exit(f'{path} already exists')
    path.write_text(TEMPLATE.format(title=title, date=f'{now.day} {now:%B %Y}'), encoding='utf-8')
    print(shown(path))


def show(count):
    for path in reversed(entries()[-count:]):
        print(f'{path.name[:10]}  {title_of(path)}  ({shown(path)})')


# Agent eval, 12 Dec 2026 (docs/agent-workflow/evals/2026-12-12.md): the lowest criterion was R1 (inspect the code and
# the map): no task read a feature map. Entries from 13 Dec 2026 name the map they used, or say why there is none.
MAP_FROM = '2026-12-13'
MAP_LINE = re.compile(r'^- \*\*Feature map:\*\* (.+)$', re.M)
MAPS = ROOT / 'docs' / 'agent-workflow' / 'feature-maps'


def map_problem(path):
    if path.name[:10] < MAP_FROM:
        return None
    found = MAP_LINE.search(path.read_text(encoding='utf-8'))
    if not found:
        return f'{path.name}: needs a "- **Feature map:**" line (a map file, or "none: <why>")'
    value = found.group(1).strip()
    if value.lower().startswith('none:') and len(value) > 6:
        return None
    names = re.findall(r'([a-z0-9-]+\.md)', value)
    if names and all((MAPS / n).exists() for n in names):
        return None
    return f'{path.name}: feature map "{value}" is not a file in docs/agent-workflow/feature-maps/ or "none: <why>"'


def check():
    problems = [f'{p.name}: name must be YYYY-MM-DD-HHMM-slug.md' for p in entries() if not NAME.match(p.name)]
    problems += [f'{p.name}: first line must be "# <title>"' for p in entries() if not title_of(p)]
    problems += [m for m in (map_problem(p) for p in entries() if NAME.match(p.name)) if m]
    for problem in problems:
        print(problem)
    return not problems


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    args = sys.argv[1:]
    if args[:1] == ['new'] and len(args) == 2:
        new(args[1])
    elif args[:1] == ['list']:
        show(int(args[1]) if len(args) > 1 else 15)
    elif args[:1] == ['check']:
        sys.exit(0 if check() else 1)
    else:
        sys.exit(__doc__)
