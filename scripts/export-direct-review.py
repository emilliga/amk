"""Per-language gold-set workbooks for native-speaker review of the direct dictionary.

Usage: python -I -X utf8 scripts/export-direct-review.py <lexicon.sqlite> <direct-translations.sqlite> <out-dir> [--top 5000]

One workbook per source language: its --top most frequent words (frequency-list
order), each with the translation AMK now shows first in every other language, two
alternatives, the evidence behind it, and whether it comes from a direct pair or the
English-sense fallback. Reviewers fill one verdict per target language:
  ok           the first translation is right for the everyday meaning
  wrong        it is wrong; give the correct word in the correction column
  alternative  one of the alternatives should be first; give it in the correction column
scripts/import-direct-review.py turns verdicts into docs/translation-overrides.json records.
"""
import argparse, json, pathlib, sqlite3, sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import lookup_model as lm
from direct_edges import LANGS, source_names, valid_term
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.worksheet.datavalidation import DataValidation

ROOT = pathlib.Path(__file__).resolve().parents[1]
NAMES = {'en': 'English', 'es': 'Spanish', 'de': 'German', 'fr': 'French', 'it': 'Italian', 'hu': 'Hungarian', 'pt': 'Portuguese', 'tr': 'Turkish'}
HEAD = PatternFill('solid', fgColor='123E49')


def safe(value):
    return "'" + value if isinstance(value, str) and value[:1] in '=+-@' else value


def evidence(db, word, src, tgt, value):
    row = db.execute('SELECT source,confidence FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? AND tgt_word=? ORDER BY (src_word=?) DESC LIMIT 1',
                     (src, lm.fold(word), tgt, value, word)).fetchone()
    return (', '.join(source_names(row[0])), row[1]) if row else ('English sense', None)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('lexicon'); parser.add_argument('direct'); parser.add_argument('out')
    parser.add_argument('--top', type=int, default=5000)
    options = parser.parse_args()
    out = pathlib.Path(options.out); out.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(':memory:')
    db.execute('ATTACH DATABASE ? AS lex', (options.lexicon,)); db.execute('ATTACH DATABASE ? AS d', (options.direct,))
    for table in ('vocabulary', 'senses', 'terms', 'inflections', 'native_pos', 'sense_preferences'):
        db.execute(f'CREATE TEMP VIEW {table} AS SELECT * FROM lex.{table}')
    db.execute('CREATE TEMP VIEW direct_translations AS SELECT * FROM d.direct_translations')
    excluded = frozenset(json.loads((ROOT / 'docs/shared-dictionary-repairs.json').read_text(encoding='utf-8'))['excludedSenses'])
    summary = {}
    for src in LANGS:
        targets = [t for t in LANGS if t != src]
        wb = Workbook(); info = wb.active; info.title = 'Read me'
        info['A1'] = f'AMK • {NAMES[src]} everyday translations — native-speaker review'
        info['A1'].font = Font(size=16, bold=True, color='123E49')
        lines = [
            f'{options.top} most frequent {NAMES[src]} words, in frequency order. Each row shows what AMK shows first in every other language.',
            'For each target language choose a verdict: ok, wrong or alternative. For wrong/alternative, write the correct word in the correction column.',
            '"Evidence" lists where the pair comes from: xwikt = the source word\'s own Wiktionary; -rev = the target language\'s Wiktionary read backwards;',
            'enwikt / enwikt-gloss = English Wiktionary; freedict = FreeDict. "English sense" means no direct pair exists and AMK falls back through English.',
            'Judge the everyday, most common meaning. Leave a cell empty if you are not sure. Your name goes in the Reviewer column.',
            'No row is pre-approved: every verdict here is a new native-speaker judgement.']
        for i, line in enumerate(lines, 3): info[f'A{i}'] = line
        info.column_dimensions['A'].width = 140
        sheet = wb.create_sheet('Review')
        header = ['Rank', NAMES[src]]
        for t in targets:
            header += [f'{t.upper()} first', f'{t.upper()} alternatives', f'{t.upper()} evidence', f'{t.upper()} verdict', f'{t.upper()} correction']
        header += ['Reviewer', 'Notes']
        sheet.append(header)
        for cell in sheet[1]:
            cell.fill = HEAD; cell.font = Font(bold=True, color='FFFFFF'); cell.alignment = Alignment(wrap_text=True, vertical='top')
        verdict = DataValidation(type='list', formula1='"ok,wrong,alternative"', allow_blank=True)
        sheet.add_data_validation(verdict)
        rows = db.execute('SELECT word,rank FROM vocabulary WHERE language=? AND rank<=100000 ORDER BY rank', (src,))
        n = 0; direct_first = 0; judged_cells = 0
        for word, rank in rows:
            if not valid_term(word, 1) or len(word) < 2: continue
            line = [rank, safe(word)]
            for t in targets:
                values, via = lm.v2_targets(db, word, src, t, excluded, 3)
                source, conf = evidence(db, word, src, t, values[0]) if values else ('', None)
                line += [safe(values[0]) if values else '', safe(' | '.join(values[1:3])), source, '', '']
                direct_first += bool(values) and not via; judged_cells += 1
            sheet.append(line + ['', ''])
            n += 1
            if n == options.top: break
        for column in range(len(targets)):
            letter = sheet.cell(row=1, column=6 + column * 5).column_letter
            verdict.add(f'{letter}2:{letter}{n + 1}')
        sheet.freeze_panes = 'C2'
        sheet.auto_filter.ref = sheet.dimensions
        path = out / f'AMK-review-{src}-top{options.top}.xlsx'
        wb.save(path)
        summary[src] = {'file': path.name, 'words': n, 'direct_share': round(direct_first / max(1, judged_cells), 4)}
        print(json.dumps({src: summary[src]}), flush=True)
    (out / 'review-summary.json').write_text(json.dumps(summary, indent=2) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
