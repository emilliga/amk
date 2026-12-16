"""Chinese packs rank readings by frequency: 你 for "ni", 的 for "de", 世界 for "shijie".

The unit tests use a small CEDICT-ordered fixture. The pack tests run on the built zh
packs (AMK_PACKS_DIR, default build/language-packs-v6) and skip when they are absent.
"""
import hashlib, json, os, pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import chinese_frequency as cf

PACKS = pathlib.Path(os.environ.get('AMK_PACKS_DIR', ROOT / 'build/language-packs-v6'))
PINLU = ['U+4F60\tkHanyuPinlu\tnǐ(10944)', 'U+5730\tkHanyuPinlu\tde(7394) dì(4976)',
         'U+7684\tkHanyuPinlu\tde(75596) dì(157) dí(84)', 'U+65F6\tkHanyuPinlu\tshí(9000)']
COUNTS = {'你': 234587, '伲': 60, '伱': 4, '的': 318825, '地': 79000, '世界': 34387, '事界': 3, '时': 80000}
# (simplified, traditional, reading) in CEDICT order: rare lines first, as in the real file.
LINES = [('伱', '伱', 'nǐ'), ('伲', '伲', 'nǐ'), ('你', '你', 'nǐ'), ('的', '的', 'dí'), ('的', '的', 'dì'),
         ('地', '地', 'de'), ('地', '地', 'dì'), ('的', '的', 'de'), ('事界', '事界', 'shì jiè'),
         ('世界', '世界', 'shì jiè'), ('时', '旹', 'shí'), ('时', '時', 'shí'), ('时间', '時間', 'shí jiān'), ('时候', '時候', 'shí hou')]


def pack(column):
    db = sqlite3.connect(':memory:')
    db.execute('CREATE TABLE vocabulary(language TEXT, word TEXT, folded TEXT, rank INTEGER, PRIMARY KEY(language, word))')
    db.execute('CREATE TABLE readings(language TEXT, word TEXT, reading TEXT, search TEXT, rank INTEGER, PRIMARY KEY(language, word, reading))')
    code = 'zh-Hans' if column == 0 else 'zh-Hant'
    for rank, line in enumerate(LINES, 20001):
        word = line[column]
        db.execute('INSERT OR IGNORE INTO vocabulary VALUES(?,?,?,?)', (code, word, word, rank))
        db.execute('INSERT OR IGNORE INTO readings VALUES(?,?,?,?,?)', (code, word, line[2], cf.norm(line[2]).translate(str.maketrans('ǐíìīéèēàáǎ', 'iiiieeeaaa')), rank))
    return code, db


def first(db, search):
    return db.execute('SELECT word FROM readings WHERE search=? ORDER BY rank LIMIT 1', (search,)).fetchone()[0]


class Ranking(unittest.TestCase):
    def test_pinlu_lines(self):
        shares = cf.parse_pinlu(PINLU)
        self.assertEqual(shares['的'], {'de': 75596, 'dì': 157, 'dí': 84})

    def test_simplified_pack_in_frequency_order(self):
        code, db = pack(0)
        cf.rerank(db, code, COUNTS, cf.parse_pinlu(PINLU))
        self.assertEqual(first(db, 'ni'), '你')
        self.assertEqual(first(db, 'de'), '的')
        self.assertEqual(first(db, 'di'), '地')  # 的 is common, but rarely read dì
        self.assertEqual(first(db, 'shijie'), '世界')
        ranks = [r for r, in db.execute('SELECT rank FROM readings ORDER BY rank')]
        self.assertEqual(ranks, list(range(1, len(ranks) + 1)))
        self.assertEqual(db.execute("SELECT rank FROM vocabulary WHERE word='的'").fetchone()[0],
                         db.execute("SELECT min(rank) FROM readings WHERE word='的'").fetchone()[0])

    def test_traditional_pack_counts_through_the_simplified_line(self):
        _, hans = pack(0)
        simplified_by_rank = {rank: word for word, rank in hans.execute('SELECT word, rank FROM readings')}
        code, db = pack(1)
        cf.rerank(db, code, COUNTS, cf.parse_pinlu(PINLU), simplified_by_rank)
        self.assertEqual(first(db, 'ni'), '你')
        self.assertEqual(first(db, 'shi'), '時')  # not the variant 旹, though both map to 时

    def test_unpinned_source_is_rejected(self):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / 'dict.txt'; path.write_text('你 1 r\n', encoding='utf-8')
            with self.assertRaises(SystemExit): cf.jieba_counts(path)


@unittest.skipUnless((PACKS / 'zh-Hans.sqlite').exists() and (PACKS / 'language-packs.json').exists(), 'zh packs not built')
class Packs(unittest.TestCase):
    def test_built_packs(self):
        catalog = json.loads((PACKS / 'language-packs.json').read_text(encoding='utf-8'))['packs']
        expected = {'zh-Hans': {'ni': '你', 'de': '的', 'di': '地', 'shijie': '世界', 'wo': '我', 'shi': '是', 'zhongguo': '中国'},
                    'zh-Hant': {'ni': '你', 'de': '的', 'di': '地', 'shijie': '世界', 'wo': '我', 'shi': '是', 'zhongguo': '中國', 'hou': '後'}}
        for code, tops in expected.items():
            info = catalog[code]
            self.assertEqual(info['reading_rank'], cf.RANK_FLAG)
            for suffix, field in (('.sqlite', 'database'), ('.sqlite.gz', 'compressed')):
                path = PACKS / (code + suffix)
                self.assertEqual((path.stat().st_size, hashlib.sha256(path.read_bytes()).hexdigest()),
                                 (info[field + '_bytes'], info[field + '_sha256']), path.name)
            self.assertEqual({s['sha256'] for s in info['sources']} >= {cf.JIEBA['sha256'], cf.UNIHAN['sha256']}, True)
            db = sqlite3.connect(f'file:{PACKS / (code + ".sqlite")}?mode=ro', uri=True)
            for search, word in tops.items():
                with self.subTest(code=code, search=search):
                    self.assertEqual(first(db, search), word)


if __name__ == '__main__':
    unittest.main()
