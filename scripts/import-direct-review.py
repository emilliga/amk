"""Import native-speaker verdicts from export-direct-review.py workbooks into overrides.

Usage: python -I -X utf8 scripts/import-direct-review.py <reviewed.xlsx> [more.xlsx ...] [--dry-run]

'wrong' + correction   -> suppress the shown pair, prefer the correction at rank 0
'alternative' + word   -> prefer that word at rank 0
'ok'                   -> recorded as native_reviewed (prefer at rank 0), so later
                          source refreshes cannot silently demote it
Rows without a reviewer name are ignored. Existing records for the same pair are
replaced; everything else in docs/translation-overrides.json is kept.
"""
import datetime, json, pathlib, sys
from openpyxl import load_workbook

ROOT = pathlib.Path(__file__).resolve().parents[1]
CODES = {'English': 'en', 'Spanish': 'es', 'German': 'de', 'French': 'fr', 'Italian': 'it',
         'Hungarian': 'hu', 'Portuguese': 'pt', 'Turkish': 'tr'}


def main():
    files = [a for a in sys.argv[1:] if not a.startswith('--')]
    dry = '--dry-run' in sys.argv
    path = ROOT / 'docs/translation-overrides.json'
    data = json.loads(path.read_text(encoding='utf-8'))
    records = {(r['src_lang'], r['src_word'], r.get('tgt_lang'), r.get('tgt_word'), r['action']): r for r in data['overrides']}
    today = datetime.date.today().isoformat(); added = 0
    for file in files:
        sheet = load_workbook(file, read_only=True)['Review']
        rows = sheet.iter_rows(values_only=True)
        header = list(next(rows)); src = CODES[header[1]]
        reviewer_col = header.index('Reviewer')
        for row in rows:
            reviewer = row[reviewer_col]
            if not reviewer: continue
            word = str(row[1]).lstrip("'")
            for i, name in enumerate(header):
                if not (isinstance(name, str) and name.endswith(' verdict')): continue
                tgt = name.split()[0].lower(); verdict = (row[i] or '').strip().lower()
                shown = (row[i - 3] or '').lstrip("'"); correction = (row[i + 1] or '').strip()
                base = {'src_lang': src, 'src_word': word, 'tgt_lang': tgt, 'status': 'native_reviewed',
                        'checked_on': today, 'reviewer': str(reviewer), 'evidence': [pathlib.Path(file).name]}
                if verdict == 'ok' and shown:
                    records[(src, word, tgt, shown, 'prefer')] = {**base, 'tgt_word': shown, 'action': 'prefer', 'rank': 0}; added += 1
                elif verdict in ('wrong', 'alternative') and correction:
                    if verdict == 'wrong' and shown:
                        records[(src, word, tgt, shown, 'suppress')] = {**base, 'tgt_word': shown, 'action': 'suppress'}; added += 1
                    records[(src, word, tgt, correction, 'prefer')] = {**base, 'tgt_word': correction, 'action': 'prefer', 'rank': 0}; added += 1
    data['overrides'] = list(records.values())
    print(json.dumps({'imported_records': added, 'total': len(data['overrides']), 'dry_run': dry}))
    if not dry: path.write_text(json.dumps(data, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
