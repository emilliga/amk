"""Direct per-pair dictionary: extraction from real entries, harm suppression, ranking, lookup."""
import collections, json, pathlib, sqlite3, sys, unittest

root = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / 'scripts'))
import direct_edges as de
import lookup_model as lm

FIX = root / 'tests/fixtures/direct'


def entries(edition):
    return {(e['word'], e['pos']): e for e in json.loads((FIX / f'{edition}-native.json').read_text(encoding='utf-8'))}


def glosses():
    return json.loads((FIX / 'en-glosses.json').read_text(encoding='utf-8'))


def kept(edges):
    return [e for e in edges if not de.harmful(e[8], e[5])]


class Extraction(unittest.TestCase):
    def test_native_tables_give_direct_pairs_without_english(self):
        it = entries('it')[('scimmia', 'noun')]
        pairs = {(e[2], e[3]) for e in de.native_edges(it, 'it')}
        for pair in [('es', 'mono'), ('de', 'Affe'), ('fr', 'singe'), ('pt', 'macaco'), ('tr', 'maymun')]:
            self.assertIn(pair, pairs)
        self.assertTrue(all(e[0] == 'it' and e[7] == 'xwikt' for e in de.native_edges(it, 'it')))

    def test_every_edition_parses(self):
        for edition, word in [('es', 'casa'), ('de', 'Haus'), ('fr', 'maison'), ('it', 'casa'), ('pt', 'casa'), ('tr', 'ev')]:
            pairs = {(e[2], e[3]) for e in de.native_edges(entries(edition)[(word, 'noun')], edition)}
            self.assertTrue(pairs & {('en', 'house'), ('es', 'casa'), ('de', 'Haus')}, edition)

    def test_foreign_headword_glossed_in_edition_language(self):
        house = entries('es')[('house', 'noun')]
        edges = list(de.native_edges(house, 'es'))
        self.assertIn(('en', 'house', 'es', 'casa'), {e[:4] for e in edges})
        self.assertTrue(all(e[7] == 'xwikt-gloss' for e in edges))

    def test_english_glosses_are_direct_x_to_english(self):
        laufen = next(e for e in glosses() if e['word'] == 'laufen' and e['lang'] == 'de')
        values = [e[3] for e in de.english_gloss_edges(laufen, 'de')]
        self.assertEqual(values[:3], ['walk', 'jog', 'run'])

    def test_gloss_cleaning(self):
        self.assertEqual(de.gloss_terms('house, building', 'en'), ['house', 'building'])
        self.assertEqual(de.gloss_terms('to walk; to jog; to run (to move on foot)', 'en', 'verb'), ['walk', 'jog', 'run'])
        self.assertEqual(de.gloss_terms('Casa.', 'es'), ['casa'])
        self.assertEqual(de.gloss_terms('Haus', 'de'), ['Haus'])  # German nouns keep capitals
        long = 'a very long description, with many, commas, that is, really, a definition, not a list'
        self.assertEqual(de.gloss_terms(long, 'en'), [])

    def test_reverse(self):
        edge = ('it', 'scimmia', 'es', 'mono', 'noun', 'mammifero', 0, 'xwikt', [])
        self.assertEqual(de.reverse(edge)[:4], ('es', 'mono', 'it', 'scimmia'))
        self.assertEqual(de.reverse(edge)[7], 'xwikt-rev')


class HarmSuppression(unittest.TestCase):
    def test_derogatory_labels_in_every_edition_language(self):
        for label in ['derogatory: uncivilized person', 'abwertend: eitler Mensch', '(despectivo) persona',
                      'péjoratif', 'spregiativo', 'pejorativo', 'aşağılayıcı', 'sértő']:
            self.assertTrue(de.harmful([], label), label)
        for label in ['Zoologie: Säugetier', 'ethnic group', 'mammifero dei Primati', 'black']:
            self.assertFalse(de.harmful([], label), label)

    def test_german_affe_keeps_animal_and_drops_derogatory_sense(self):
        affe = entries('de')[('Affe', 'noun')]
        all_edges = list(de.native_edges(affe, 'de'))
        self.assertTrue(any(de.harmful(e[8], e[5]) for e in all_edges))
        labels = {e[5] for e in kept(all_edges)}
        self.assertTrue(all(not de.harmful([], label) for label in labels))
        self.assertIn(('es', 'mono'), {(e[2], e[3]) for e in kept(all_edges)})

    def test_portuguese_macaco_slur_senses_never_become_edges(self):
        macaco = [e for e in glosses() if e['word'] == 'macaco' and e['lang'] == 'pt']
        edges = [x for entry in macaco for x in de.english_gloss_edges(entry, 'pt')]
        safe = kept(edges)
        self.assertIn('monkey', [e[3] for e in safe])
        for value in ['savage', 'freak', 'monster']:
            self.assertNotIn(value, [e[3] for e in safe])
        # The reversed direction inherits the same tags, so EN->PT is suppressed too.
        self.assertTrue(all(de.harmful(de.reverse(e)[8], '') for e in edges if e not in safe and e[8]))


class Ranking(unittest.TestCase):
    def test_confidence_combines_independent_sources(self):
        self.assertGreater(de.confidence(['xwikt', 'xwikt-rev']), de.confidence(['xwikt']))
        self.assertGreater(de.confidence(['xwikt']), de.confidence(['xwikt-rev']))
        self.assertLess(de.confidence(['freedict']), de.confidence(['enwikt']))

    def test_alignment_counts_outrank_rare_alternatives(self):
        common = de.score(de.confidence(['xwikt']), 30000, 120, 1, 0, 3)
        rare = de.score(de.confidence(['xwikt', 'freedict']), 0, 80000, 1, 0, 0)
        self.assertGreater(common, rare)

    def test_register_and_multiword_penalties(self):
        base = de.score(0.8, 100, 1000, 1, 0, 0)
        self.assertGreater(base, de.score(0.8, 100, 1000, 1, 1, 0))
        self.assertGreater(base, de.score(0.8, 100, 1000, 3, 0, 0))


    def test_agreeing_families_outrank_one_source_with_alignments(self):
        # pt altura: "time" (pt Wiktionary only, frequent, many alignments) vs "height"
        # (four families agree). Agreement must win; one family repeated is still one vote.
        one = de.score(de.confidence(['xwikt']), 4000, 60, 1, 0, 0, de.families(['xwikt']))
        many_sources = ['xwikt', 'enwikt-gloss', 'freedict', 'xwikt-gloss-rev']
        many = de.score(de.confidence(many_sources), 400, 3000, 1, 0, 0, de.families(many_sources))
        self.assertGreater(many, one)
        self.assertEqual(de.families(['enwikt', 'enwikt-gloss', 'enwikt-rev']), 1)
        self.assertEqual(de.families(many_sources), 4)


class Spellings(unittest.TestCase):
    def test_shared_fold_ranks_together_and_weak_spellings_drop(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('bdt', root / 'scripts/build-direct-translations.py')
        bdt = importlib.util.module_from_spec(spec); spec.loader.exec_module(bdt)
        db = sqlite3.connect(':memory:'); db.executescript(bdt.SCHEMA + bdt.STAGE)
        rows = [('Soll', 'debit', 'noun', 0, 0.98, 6.0, 3), ('Söll', 'Austria', 'name', 0, 0.75, 3.0, 1),
                ('Zeit', 'time', 'noun', 0, 0.99, 9.0, 4), ('zeit', 'during', 'prep', 0, 0.75, 9.5, 1),
                ('si', 'if', 'conj', 0, 0.99, 8.0, 3), ('sí', 'yes', 'intj', 0, 0.99, 9.0, 3)]
        for word, value, pos, position, conf, score, agreeing in rows:
            lang = 'es' if word in ('si', 'sí') else 'de'
            db.execute('INSERT INTO stage VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)', (lang, de.fold(word), word, 'en', value, 'd0', '', pos, position, 'X', conf, score, agreeing))
        stats = collections.Counter(); bdt.resolve_spellings(db, stats)
        got = {(w, v): r for w, v, r in db.execute('SELECT src_word,tgt_word,rank FROM direct_translations')}
        self.assertNotIn(('Söll', 'Austria'), got); self.assertNotIn(('zeit', 'during'), got)
        self.assertEqual(got[('Soll', 'debit')], 0); self.assertEqual(got[('Zeit', 'time')], 0)
        # Two well-attested words that share a fold both stay, ranked across the fold.
        self.assertEqual((got[('sí', 'yes')], got[('si', 'if')]), (0, 1))
        self.assertEqual(stats['weak_spelling_rows'], 2)


SCHEMA = (root / 'scripts/build-direct-translations.py').read_text(encoding='utf-8').split("SCHEMA = '''")[1].split("'''")[0]


class Lookup(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.db.executescript((root / 'assets/pack-schema.sql').read_text(encoding='utf-8'))
        if 'direct_translations' not in self.db.execute("SELECT group_concat(name) FROM sqlite_master").fetchone()[0]:
            self.db.executescript(SCHEMA)
        self.db.executescript('''
            INSERT INTO senses VALUES('s1','monkey','noun','en','monkey',0),('s2','cute','adj','en','cute',200);
            INSERT INTO terms VALUES('s1','en','monkey','monkey',0,''),('s1','es','mono','mono',0,''),('s1','hu','majom','majom',0,''),
                                    ('s2','en','cute','cute',0,''),('s2','es','mono','mono',0,''),('s2','de','süß','suss',0,'');
            INSERT INTO direct_translations VALUES
              ('es','mono','mono','de','Affe','d1','primate','noun',0,'xwikt|xwikt-rev',0.96),
              ('es','mono','mono','de','süß','d2','bonito','adj',1,'xwikt',0.8),
              ('de','weg','weg','en','away','d3','fort','adv',0,'xwikt',0.8),
              ('de','weg','Weg','en','path','d4','Pfad','noun',0,'xwikt',0.8),
              ('de','weg','Weg','en','way','d4','Pfad','noun',1,'xwikt',0.8);''')

    def test_direct_pair_wins_over_english_pivot(self):
        self.assertEqual(lm.v2_targets(self.db, 'mono', 'es', 'de'), (['Affe', 'süß'], False))
        self.assertEqual(lm.v1_targets(self.db, 'mono', 'es', 'de'), ['süß'])

    def test_missing_pair_falls_back_via_english(self):
        self.assertEqual(lm.v2_targets(self.db, 'mono', 'es', 'hu'), (['majom'], True))

    def test_exact_spelling_first(self):
        self.assertEqual(lm.direct_targets(self.db, 'Weg', 'de', 'en')[0], 'path')
        self.assertEqual(lm.direct_targets(self.db, 'weg', 'de', 'en')[0], 'away')

    def test_v1_pack_without_table_behaves_as_before(self):
        db = sqlite3.connect(':memory:')
        db.executescript(SCHEMA.replace('direct_translations', 'unused_table'))
        db.executescript('''CREATE TABLE senses(id TEXT,label TEXT,pos TEXT,source_language TEXT,source_word TEXT,priority INTEGER);
            CREATE TABLE terms(sense_id TEXT,language TEXT,word TEXT,folded TEXT,priority INTEGER,notes TEXT);
            CREATE TABLE vocabulary(language TEXT,word TEXT,folded TEXT,rank INTEGER);
            CREATE TABLE inflections(language TEXT,folded TEXT,word TEXT,lemma TEXT,gender TEXT,number TEXT,pos TEXT);
            CREATE TABLE native_pos(language TEXT,folded TEXT,pos TEXT);
            CREATE TABLE sense_preferences(language TEXT,folded TEXT,sense_id TEXT);
            INSERT INTO senses VALUES('s1','monkey','noun','en','monkey',0);
            INSERT INTO terms VALUES('s1','es','mono','mono',0,''),('s1','de','Affe','affe',0,'');''')
        self.assertEqual(lm.v1_targets(db, 'mono', 'es', 'de'), ['Affe'])


class BuiltArtifacts(unittest.TestCase):
    def test_manifest_records_holdout_and_limits(self):
        path = root / 'docs/direct-manifest.json'
        if not path.exists(): self.skipTest('direct build not run')
        manifest = json.loads(path.read_text(encoding='utf-8'))
        self.assertEqual(manifest['schema'], 2)
        self.assertEqual(set(manifest['holdout_references']), {'deu-eng', 'hun-eng'})
        self.assertEqual(len(manifest['database_sha256']), 64)
        directions = manifest['edges_per_direction']
        self.assertEqual(len(directions), 56)

    def test_sources_are_pinned(self):
        sources = json.loads((root / 'docs/direct-sources.json').read_text(encoding='utf-8'))
        self.assertFalse(sources['unavailable'])
        self.assertTrue(all(len(x['sha256']) == 64 and x['url'].startswith('https://') for x in sources['sources']))
        self.assertTrue(all('ranking' in x['license'] for x in sources['sources'] if x['kind'] == 'opus-alignment'))


class NewLanguages(unittest.TestCase):
    """ru, pl, nl and cs as pack languages (P4 phase 2)."""
    PIES = {'word': 'pies', 'lang_code': 'pl', 'pos': 'noun', 'senses': [
        {'sense_index': '1.1', 'glosses': ['zwierzę domowe'], 'translations': [
            {'lang_code': 'es', 'word': 'perro', 'sense_index': '1.1'}, {'lang_code': 'ru', 'word': 'собака', 'sense_index': '1.1'}]},
        {'sense_index': '1.2', 'glosses': ['policjant'], 'tags': ['pejorative'], 'translations': [
            {'lang_code': 'es', 'word': 'madero', 'sense_index': '1.2'}]}]}

    def test_polish_sense_numbers_become_gloss_labels(self):
        edges = list(de.native_edges(self.PIES, 'pl'))
        self.assertIn(('pl', 'pies', 'es', 'perro', 'noun', 'zwierzę domowe'), {e[:6] for e in edges})
        self.assertIn(('pl', 'pies', 'ru', 'собака'), {e[:4] for e in edges})

    def test_translations_under_a_harmful_sense_are_dropped(self):
        edges = kept(de.native_edges(self.PIES, 'pl'))
        self.assertNotIn('madero', {e[3] for e in edges}); self.assertIn('perro', {e[3] for e in edges})

    def test_edition_language_harm_labels(self):
        for label in ['уничижительное', 'обычно пренебр.', 'бранное слово', 'obraźliwie', 'pogard.', 'scheldwoord', 'hanlivě', 'urážlivé']:
            self.assertTrue(de.harmful([], label), label)
        for label in ['собака', 'избранный', 'kleiner dan', 'pies domowy', 'hond']:
            self.assertFalse(de.harmful([], label), label)

    def test_cyrillic_fold_keeps_short_i_and_yo(self):
        self.assertNotEqual(de.fold('мой'), de.fold('мои')); self.assertNotEqual(de.fold('всё'), de.fold('все'))
        self.assertEqual(de.fold('Собака'), 'собака'); self.assertEqual(de.fold('Žába'), 'zaba')

    def test_dutch_articles_are_stripped_from_glosses(self):
        self.assertEqual(de.gloss_terms('de hond; een huisdier', 'nl', 'noun'), ['hond', 'huisdier'])



class FoldVectors(unittest.TestCase):
    """docs/fold-vectors.json is the fold contract shared with LanguageEngine.fold and AMKCore.fold."""
    def test_python_folds_match_the_vectors(self):
        import lookup_model, re
        vectors = json.loads((root / 'docs/fold-vectors.json').read_text(encoding='utf-8'))['vectors']
        pack_source = (root / 'scripts/build-language-packs.py').read_text(encoding='utf-8')
        pack_fold = {}; exec(re.search(r'(?ms)^def fold\(value\):.*?(?=^\S)', pack_source).group(0), {'unicodedata': __import__('unicodedata')}, pack_fold)
        for v in vectors:
            for fold in (de.fold, lookup_model.fold, pack_fold['fold']):
                self.assertEqual(fold(v['input']), v['folded'], (fold.__module__, v['input']))


class FormReadings(unittest.TestCase):
    """An inflected form gets its lemma's reading where the aligned corpus uses it more (es barata)."""
    def test_lemma_reading_goes_ahead_of_a_rarer_own_sense(self):
        counts = {'cheap': 900, 'inexpensive': 40, 'cockroach': 12}
        merged = de.merge_form_reading(['cockroach'], ['cheap', 'inexpensive', 'bogus'], lambda t: counts.get(t, 0))
        self.assertEqual(merged, [('cheap', True), ('inexpensive', True), ('cockroach', False)])

    def test_own_sense_the_corpus_prefers_stays_first(self):
        counts = {'tit': 300, 'ceiling': 0}  # es teta, wrongly linked to teto
        self.assertEqual(de.merge_form_reading(['tit', 'teat'], ['ceiling', 'roof'], lambda t: counts.get(t, 0)), [('tit', False), ('teat', False)])
        counts = {'know': 5000, 'right': 30}  # pt sei: 'know' (saber) ahead of its own 'right'
        self.assertEqual(de.merge_form_reading(['right', 'yeah'], ['know'], lambda t: counts.get(t, 0))[0], ('know', True))

    def test_harmless_lemma_reading_leads_an_offensive_form(self):
        counts = {'bitch': 4518, 'whore': 603}  # es zorra: subtitles never align it with 'fox'
        merged = de.merge_form_reading(['bitch', 'whore'], ['fox', 'skunk'], lambda t: counts.get(t, 0), frozenset({'fox', 'vixen', 'bitch'}))
        self.assertEqual(merged, [('fox', True), ('bitch', False), ('whore', False)])

    def test_unconfirmed_lemma_link_never_leads(self):
        counts = {'tit': 300}  # es teta: its own sources never give 'ceiling'
        self.assertEqual(de.merge_form_reading(['tit', 'teat'], ['ceiling'], lambda t: counts.get(t, 0), frozenset({'tit', 'teat', 'breast'})),
                         [('tit', False), ('teat', False)])

    def test_own_harmless_row_moves_up(self):
        merged = de.merge_form_reading(['bitch', 'dog', 'she-dog'], ['dog'], lambda t: 0, frozenset({'bitch', 'dog'}))
        self.assertEqual(merged, [('dog', False), ('bitch', False), ('she-dog', False)])  # cs fena (pes)

    def test_lead_needs_english_candidates(self):
        self.assertEqual(de.merge_form_reading(['negro', 'negra'], ['Apellido'], lambda t: 0), [('negro', False), ('negra', False)])

    def test_name_labels_are_not_translations_of_names(self):
        self.assertEqual(de.gloss_terms('Apellido.', 'es', 'name'), [])
        self.assertEqual(de.gloss_terms('apellido', 'es', 'noun'), ['apellido'])  # de Nachname

    def test_vulgar_lemma_or_minor_lemma_sense_never_leads(self):
        attested = frozenset({'fuck', 'screw', 'bang'})  # ru трахаться: its lemma is vulgar too
        self.assertEqual(de.merge_form_reading(['fuck'], ['fuck', 'screw'], lambda t: 0, attested), [('fuck', False)])
        attested = frozenset({'faggot', 'menstruation'})  # pl ciota: only ciotka's third sense
        self.assertEqual(de.merge_form_reading(['faggot'], ['aunt', 'auntie', 'menstruation'], lambda t: 0, attested), [('faggot', False)])

    def test_fallback_lemma_keeps_its_own_first_row(self):
        counts = {'power': 900, 'can': 40, 'may': 10}  # cs moci: also the genitive of moc
        self.assertEqual(de.merge_form_reading(['can', 'may'], ['power'], lambda t: counts.get(t, 0))[0], ('power', True))
        self.assertEqual(de.merge_form_reading(['can', 'may'], ['power'], lambda t: counts.get(t, 0), keep_first=True),
                         [('can', False), ('power', True), ('may', False)])

    def test_form_reading_pass_spelling_and_fallback(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('bdt', root / 'scripts/build-direct-translations.py')
        bdt = importlib.util.module_from_spec(spec); spec.loader.exec_module(bdt)
        lex, out = sqlite3.connect(':memory:'), sqlite3.connect(':memory:')
        lex.execute('CREATE TABLE vocabulary(language,word,folded,rank)'); lex.execute('CREATE TABLE inflections(language,folded,word,lemma)')
        lex.executemany('INSERT INTO vocabulary VALUES(?,?,?,?)', [('cs', 'moci', 'moci', 50), ('cs', 'mohl', 'mohl', 40),
                                                                   ('es', 'años', 'anos', 129), ('es', 'anos', 'anos', 10976),
                                                                   ('es', 'barata', 'barata', 900), ('es', 'baratas', 'baratas', 950),
                                                                   ('ru', 'дома', 'дома', 300)])
        lex.executemany('INSERT INTO inflections VALUES(?,?,?,?)', [('cs', 'moci', 'moci', 'moc'), ('cs', 'mohl', 'mohl', 'moci'),
                                                                    ('es', 'anos', 'anos', 'ano'), ('es', 'anos', 'años', 'año'),
                                                                    ('es', 'barata', 'barata', 'barato'), ('es', 'baratas', 'baratas', 'barata'),
                                                                    ('es', 'baratas', 'baratas', 'barato'), ('ru', 'дома', 'дома', 'дом')])
        out.execute('CREATE TABLE direct_translations(src_lang,src_folded,src_word,tgt_lang,tgt_word,sense_id,sense_label,pos,rank,source,confidence,'
                    'PRIMARY KEY(src_lang,src_folded,tgt_lang,rank,tgt_word))')
        out.executemany('INSERT INTO direct_translations VALUES(?,?,?,?,?,?,?,?,?,?,?)', [
            ('cs', 'moci', 'moci', 'en', 'can', 's1', '', 'verb', 0, 'G', .9), ('cs', 'moci', 'moci', 'en', 'may', 's1', '', 'verb', 1, 'G', .9),
            ('cs', 'moc', 'moc', 'en', 'power', 's2', '', 'noun', 0, 'G', .9), ('es', 'anos', 'años', 'en', 'age', 's3', '', 'noun', 0, 'e', .9),
            ('es', 'ano', 'año', 'en', 'year', 's4', '', 'noun', 0, 'G', .9), ('es', 'ano', 'ano', 'en', 'anus', 's5', '', 'noun', 1, 'G', .9),
            ('es', 'barata', 'barata', 'en', 'cockroach', 's6', '', 'noun', 0, 'G', .9), ('es', 'barato', 'barato', 'en', 'cheap', 's7', '', 'adj', 0, 'G', .9),
            ('ru', 'дома', 'дома', 'en', 'at home', 's8', '', 'adv', 0, 'G', .9), ('ru', 'дом', 'дом', 'en', 'house', 's9', '', 'noun', 0, 'G', .9)])
        opus = {('cs', 'moci', 'en', 'power'): 900, ('cs', 'moci', 'en', 'can'): 40, ('es', 'anos', 'en', 'anus'): 50, ('es', 'anos', 'en', 'year'): 60,
                ('es', 'barata', 'en', 'cheap'): 300, ('es', 'barata', 'en', 'cockroach'): 20,
                ('ru', 'дома', 'en', 'house'): 800, ('ru', 'дома', 'en', 'at home'): 100}
        bdt.log = lambda **_: None
        bdt.resolve_form_readings(out, lex, opus, {})
        answers = lambda k: [w for (w,) in out.execute('SELECT tgt_word FROM direct_translations WHERE src_folded=? ORDER BY rank', (k,))]
        self.assertEqual(answers('moci'), ['can', 'power', 'may'])  # mohl falls back to moci: 'can' stays first
        self.assertEqual(answers('anos'), ['year', 'age'])          # años, not the rare spelling anos (ano 'anus')
        self.assertEqual(answers('barata'), ['cheap', 'cockroach'])  # baratas falls back to barata but is a form of barato too
        self.assertEqual(answers('дома'), ['at home', 'house'])     # an adverb keeps its own reading first

    def test_own_reading_kept_for_object_pronouns_and_adverbial_phrases(self):
        self.assertTrue(de.keeps_own_reading('pron', 'me', 'i'))                # ru мне, not я 'I'
        self.assertTrue(de.keeps_own_reading('adv', 'in the morning', 'morning'))  # ru утром, not утро
        self.assertFalse(de.keeps_own_reading('pron', 'her', 'the'))           # el την stays 'the'
        self.assertFalse(de.keeps_own_reading('adv', 'beautifully', 'beautiful'))  # cs krásně shares krásné's fold
        self.assertFalse(de.keeps_own_reading('noun', 'cockroach', 'cheap'))    # es barata still answers 'cheap'

    def test_register_of_a_pair(self):
        self.assertEqual(de.register_of([('enwikt-gloss', 0), ('enwikt-gloss', 1), ('xwikt', 0)]), 0)  # es bueno 'good'
        self.assertEqual(de.register_of([('enwikt-gloss', 1), ('enwikt-rev', 0)]), 1)  # es zorra 'bitch'
        self.assertEqual(de.register_of([('enwikt-rev', 1), ('enwikt-rev', 0)]), 0)    # tr sizi 'you'
        import sqlite3
        db = sqlite3.connect(':memory:'); db.execute('CREATE TABLE cand(source TEXT, register INTEGER)')
        for rows in ([('enwikt-gloss', 1), ('enwikt-rev', 0)], [('enwikt-rev', 1), ('enwikt-rev', 0)]):
            db.execute('DELETE FROM cand'); db.executemany('INSERT INTO cand VALUES(?,?)', rows)
            self.assertEqual(db.execute(f'SELECT {de.REGISTER_SQL} FROM cand').fetchone()[0], de.register_of(rows))

    def test_regional_gloss_tags_count_as_a_penalty(self):
        entry = {'word': 'pilla', 'pos': 'noun', 'senses': [{'glosses': ['prostitute'], 'tags': ['Ecuador', 'feminine']}]}
        self.assertIn('Ecuador', next(de.english_gloss_edges(entry, 'es'))[8])


class NarrowFormSenses(unittest.TestCase):
    """A form of another word keeps no narrow (regional or slang) sense of its own: its lemma answers."""
    def test_regional_sense_of_a_feminine_form_is_flagged(self):
        entries = [{'word': 'pilla', 'pos': 'noun', 'senses': [{'glosses': ['female equivalent of pillo'], 'tags': ['feminine', 'form-of']}]},
                   {'word': 'pilla', 'pos': 'noun', 'senses': [{'glosses': ['prostitute'], 'tags': ['Ecuador', 'feminine'], 'raw_glosses': ['(Ecuador) prostitute']}]},
                   {'word': 'pilla', 'pos': 'verb', 'senses': [{'glosses': ['inflection of pillar:', 'third-person singular'], 'tags': ['form-of']}]}]
        entries[0]['senses'][0]['form_of'] = [{'word': 'pillo'}]; entries[2]['senses'][0]['form_of'] = [{'word': 'pillar'}]
        self.assertEqual(de.narrow_form_senses(entries), {'pilla': ({'prostitute'}, {'pillo', 'pillar'})})

    def test_only_offensive_english_only_senses_under_a_harmless_lemma_drop(self):
        rows = [('en', 'prostitute', 'G', 'prostitute'), ('de', 'Nutte', 'b', 'prostitute')]
        self.assertEqual(de.offensive_narrow_labels(rows, ['sneak', 'clever']), {'prostitute'})
        self.assertEqual(de.offensive_narrow_labels(rows, ['fuck', 'screw']), set())  # jodido under joder
        self.assertEqual(de.offensive_narrow_labels(rows, []), set())  # no lemma rows to fall back on
        self.assertEqual(de.offensive_narrow_labels([('en', 'prostitute', 'GX', 'prostitute')], ['sneak']), set())  # native edition agrees
        self.assertEqual(de.offensive_narrow_labels([('en', 'team', 'Ge', 'team')], ['equip']), set())  # pt equipa: not offensive
        self.assertEqual(de.offensive_narrow_labels([('en', 'cockroach', 'G', 'cockroach')], ['cheap']), set())

    def test_plain_sense_or_no_form_keeps_the_word(self):
        concha = [{'word': 'concha', 'senses': [{'glosses': ['shell']}, {'glosses': ['cunt'], 'tags': ['Argentina', 'vulgar']}]}]
        polla = [{'word': 'polla', 'senses': [{'glosses': ['dick'], 'tags': ['Spain', 'vulgar']}]}]
        perra = [{'word': 'perra', 'senses': [{'glosses': ['female dog'], 'tags': ['feminine']}, {'glosses': ['feminine of perro'], 'tags': ['form-of']}]}]
        for entries in (concha, polla, perra): self.assertEqual(de.narrow_form_senses(entries), {})


class SpellingVariants(unittest.TestCase):
    """Spellings that share a fold share the apps' lookup key; a rare one must not answer for a common one."""
    @staticmethod
    def ranks(table): return lambda low: table.get(low, 10**7)

    def test_unattested_letter_variant_is_dropped(self):
        spellings = {'adil': {'en': {'fair'}}, 'adıl': {'es': {'pronombre'}, 'en': {'pronoun'}}, 'Adil': {'cs': {'adil'}}}
        self.assertEqual(de.variant_drops('tr', spellings, self.ranks({'adil': 1562})), {'adıl'})

    def test_attested_variants_and_case_pairs_stay(self):
        both = {'año': {'en': {'year'}}, 'ano': {'en': {'anus'}}}
        self.assertEqual(de.variant_drops('es', both, self.ranks({'año': 331, 'ano': 11993})), set())
        nouns = {'Platz': {'en': {'square'}}, 'platz': {'en': {'bang'}}}  # frequency lists are lowercase
        self.assertEqual(de.variant_drops('de', nouns, self.ranks({'platz': 614})), set())

    def test_turkish_dotted_capital_counts_as_case(self):
        self.assertEqual(de.lower('İÇİ', 'tr'), 'içi'); self.assertEqual(de.lower('ABDI', 'tr'), 'abdı')

    def test_rare_acronym_beside_common_word_is_dropped(self):
        spellings = {'mi': {'en': {'what', 'we'}, 'de': {'was', 'wir'}}, 'MI': {'en': {'ai'}}}
        self.assertEqual(de.variant_drops('hu', spellings, self.ranks({'mi': 14})), {'MI'})

    def test_acronym_that_is_the_main_reading_stays(self):
        same = {'ok': {'en': {'okay'}}, 'OK': {'en': {'ok', 'okay'}, 'fr': {"d'accord"}}}
        self.assertEqual(de.variant_drops('de', same, self.ranks({'ok': 150})), set())
        wider = {'tv': {'en': {'advertisement'}}, 'TV': {'en': {'tv'}, 'de': {'fernseher'}, 'fr': {'tele'}}}
        self.assertEqual(de.variant_drops('pt', wider, self.ranks({'tv': 1657})), set())


class NeverTargets(unittest.TestCase):
    def test_rule_blocks_every_other_word_but_not_the_same_word_quoted(self):
        never = {'en': {'nigger'}}
        self.assertTrue(de.never_target_blocked('it', 'negra', 'en', 'nigger', never))
        self.assertTrue(de.never_target_blocked('ru', 'ниггер', 'en', 'nigger', never))  # a slur source is no exception
        self.assertFalse(de.never_target_blocked('de', 'nigger', 'en', 'nigger', never))  # de Nigger, the same word
        self.assertFalse(de.never_target_blocked('cs', 'negr', 'en', 'n-word', never))  # the euphemism stays
        self.assertFalse(de.never_target_blocked('en', 'nigger', 'it', 'negra', never))  # looking the slur up still works

    def test_policy_lists_the_english_slur(self):
        data = json.loads((root / 'docs/sensitive-terms.json').read_text(encoding='utf-8'))
        listed = {(x['language'], x['word']) for x in data['never_target']}
        self.assertTrue({('en', 'nigger'), ('en', 'nigga')} <= listed)
        self.assertTrue(all(x['evidence'] and x['checked_on'] for x in data['never_target']))

    def test_pass_deletes_rows_in_every_direction_and_renumbers(self):
        import importlib.util
        spec = importlib.util.spec_from_file_location('bdt', root / 'scripts/build-direct-translations.py')
        bdt = importlib.util.module_from_spec(spec); spec.loader.exec_module(bdt)
        out = sqlite3.connect(':memory:'); out.execute(bdt.SCHEMA)
        rows = [('it', 'negra', 'negra', 'en', 'nigger', 0), ('it', 'negra', 'negra', 'en', 'negress', 1),
                ('nl', 'nikker', 'nikker', 'en', 'nigger', 0), ('ru', 'ниггер', 'ниггер', 'en', 'nigga', 1),
                ('ru', 'ниггер', 'ниггер', 'en', 'nigger', 0), ('de', 'nigger', 'Nigger', 'en', 'nigger', 0),
                ('en', 'nigger', 'nigger', 'it', 'negra', 0), ('es', 'negra', 'negra', 'en', 'black', 0)]
        out.executemany('INSERT INTO direct_translations VALUES(?,?,?,?,?,"","","",?,"X",1)', [(*r[:5], r[5]) for r in rows])
        stats = collections.Counter(); bdt.resolve_never_targets(out, stats)
        left = set(out.execute('SELECT src_lang,src_word,tgt_word,rank FROM direct_translations'))
        self.assertEqual(stats['never_target_rows_dropped'], 4)
        self.assertEqual(left, {('it', 'negra', 'negress', 0), ('de', 'Nigger', 'nigger', 0),
                                ('en', 'nigger', 'negra', 0), ('es', 'negra', 'black', 0)})


class EvaluationCheckpoint(unittest.TestCase):
    def test_resume_keeps_finished_directions_and_drops_a_stale_or_cut_checkpoint(self):
        import importlib.util, tempfile
        spec = importlib.util.spec_from_file_location('evt', root / 'scripts/evaluate-translations.py')
        evt = importlib.util.module_from_spec(spec); spec.loader.exec_module(evt)
        identity = {'lexicon': 'a', 'direct': 'b', 'words': 10, 'only': None}
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / 'x.partial.jsonl'
            self.assertEqual(evt.load_checkpoint(path, identity), ({}, {}))
            checkpoint = evt.Checkpoint(path, identity, keep=False)
            checkpoint.add({'es>en': {'words': 10}})
            checkpoint.add({'round_trip': 'es', 'before': {'n': 1, 'rate': 1.0}})
            with open(path, 'a', encoding='utf-8') as handle: handle.write('{"de>en": {"wor')  # crash mid-line
            results, trips = evt.load_checkpoint(path, identity)
            self.assertEqual(results, {'es>en': {'words': 10}})
            self.assertEqual(trips, {'es': {'before': {'n': 1, 'rate': 1.0}}})
            self.assertEqual(evt.load_checkpoint(path, {**identity, 'direct': 'changed'}), ({}, {}))
            evt.Checkpoint(path, {**identity, 'direct': 'changed'}, keep=False)
            self.assertEqual(evt.load_checkpoint(path, identity), ({}, {}))


if __name__ == '__main__':
    unittest.main()
