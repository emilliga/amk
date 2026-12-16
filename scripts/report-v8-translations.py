"""Translation spot checks for the language-packs-v8 candidate: Hindi, Sanskrit and Japanese.

  python -X utf8 scripts/report-v8-translations.py [--packs build/language-packs-v8] [--out docs/language-packs-v8-spot-checks.json]

For each new language, 20 words drawn with a fixed seed from its 2,000 most frequent words that have a
direct row, with their first three answers into English and into one rotating pack language; and
20 frequent English words with their first answers into hi, sa and ja (from the en pack). Every
row names its evidence (direct_translations.source). The list is written for reading by a person;
the engineering verdict per row is recorded in the report.
"""
import argparse, json, pathlib, random, sqlite3

ROOT = pathlib.Path(__file__).resolve().parents[1]
ROTATE = ['es', 'de', 'fr', 'it', 'pt', 'ru', 'tr', 'pl', 'nl', 'hu', 'cs', 'el']


def answers(db, src, folded, tgt, limit=3):
    return [f'{w} [{s}]' for w, s in db.execute('SELECT tgt_word,source FROM direct_translations WHERE src_lang=? AND src_folded=? AND tgt_lang=? ORDER BY rank LIMIT ?',
                                                 (src, folded, tgt, limit))]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--packs', type=pathlib.Path, default=ROOT / 'build/language-packs-v8')
    parser.add_argument('--out', type=pathlib.Path, default=ROOT / 'docs/language-packs-v8-spot-checks.json')
    args = parser.parse_args()
    rng = random.Random(8); report = {}
    for code in ('hi', 'sa', 'ja'):
        db = sqlite3.connect(f'file:{args.packs / (code + ".sqlite")}?mode=ro', uri=True)
        top = [(w, f) for w, f in db.execute('''SELECT v.word,v.folded FROM vocabulary v WHERE EXISTS(SELECT 1 FROM direct_translations d
                   WHERE d.src_lang=v.language AND d.src_folded=v.folded) ORDER BY v.rank LIMIT 2000''')]
        rows = []
        for n, (word, folded) in enumerate(rng.sample(top, min(20, len(top)))):
            other = ROTATE[n % len(ROTATE)]
            readings = [r for (r,) in db.execute('SELECT reading FROM readings WHERE word=? ORDER BY rank LIMIT 2', (word,))]
            rows.append({'word': word, 'readings': readings, 'en': answers(db, code, folded, 'en'), other: answers(db, code, folded, other)})
        report[code] = rows
    en = sqlite3.connect(f'file:{args.packs / "en.sqlite"}?mode=ro', uri=True)
    common = [f for (f,) in en.execute("SELECT folded FROM vocabulary WHERE language='en' ORDER BY rank LIMIT 1500")]
    report['en'] = [{'word': f, **{t: answers(en, 'en', f, t) for t in ('hi', 'sa', 'ja')}} for f in rng.sample(common, 20)]
    args.out.write_text(json.dumps(report, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
    for code, rows in report.items():
        print('==', code)
        for row in rows: print(json.dumps(row, ensure_ascii=False))


if __name__ == '__main__':
    main()
