"""Shared-sense bridges (scripts/sense_bridges.py): grouping, agreement and gap filling."""
import pathlib, sqlite3, sys, unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import direct_edges as de
import sense_bridges as sb

EIGHT = ('en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr')  # pl is a third edition only relative to the eight
DE_HUND = [('de', 'Hund', 'es', 'perro', 'noun', 'Haustier'), ('de', 'Hund', 'hu', 'kutya', 'noun', 'Haustier'),
           ('de', 'Hund', 'it', 'cane', 'noun', 'Haustier'), ('de', 'Hund', 'en', 'corf', 'noun', 'Bergbau'),
           ('de', 'Hund', 'hu', 'csille', 'noun', 'Bergbau')]
FR_CHIEN = [('fr', 'chien', 'es', 'perro', 'noun', 'Animal'), ('fr', 'chien', 'hu', 'kutya', 'noun', 'Animal')]
ES_BANCO = [('es', 'banco', 'en', 'bank', 'noun', ''), ('es', 'banco', 'en', 'bench', 'noun', ''), ('es', 'banco', 'hu', 'pad', 'noun', '')]


def bridged(groups, gaps, opus=None, blocked=lambda *a: None, frequency=None):
    frequency = frequency or {('hu', 'kutya'): 900, ('es', 'perro'): 800, ('it', 'cane'): 700, ('hu', 'csille'): 90000, ('hu', 'pad'): 2000}
    rows, stats = sb.select(sb.fill(sqlite3.connect(':memory:'), groups, gaps, de.fold), opus or {}, frequency, de.fold, de.score, blocked)
    return [(r[0], r[2], r[3], r[4], r[8]) for r in rows], stats


class Grouping(unittest.TestCase):
    def test_groups_split_by_sense_label(self):
        groups = list(sb.groups_from_rows(DE_HUND))
        self.assertEqual(sorted(g[2] for g in groups), ['Bergbau', 'Haustier'])
        animal = next(g for g in groups if g[2] == 'Haustier')
        self.assertEqual(animal[3][0], ('de', 'Hund'))
        self.assertIn(('hu', 'kutya'), animal[3]); self.assertNotIn(('hu', 'csille'), animal[3])

    def test_unlabelled_tables_mix_senses_and_are_skipped(self):
        self.assertEqual(list(sb.groups_from_rows(ES_BANCO)), [])


class ThirdEditions(unittest.TestCase):
    PL = {'word': 'pies', 'lang_code': 'pl', 'pos': 'noun', 'senses': [{'translations': [
        {'lang_code': 'hu', 'word': 'kutya', 'sense_index': '1.1'}, {'lang_code': 'es', 'word': 'perro', 'sense_index': '1.1'},
        {'lang_code': 'es', 'word': 'policía', 'sense_index': '1.2', 'tags': ['slang']}, {'lang_code': 'hu', 'word': 'zsaru', 'sense_index': '1.2'},
        {'lang_code': 'it', 'word': 'cane'}, {'lang_code': 'ru', 'word': 'собака', 'sense_index': '1.1'},
        {'lang_code': 'tr', 'word': 'it', 'sense_index': '1.1', 'tags': ['derogatory']}]}]}

    def test_sense_index_groups_and_filters(self):
        groups = list(sb.edition_groups(self.PL, 'pl', EIGHT, de.valid_term))
        self.assertEqual([(g[2], g[3]) for g in groups],
                         [('#1.1', [('hu', 'kutya'), ('es', 'perro')]), ('#1.2', [('es', 'policía'), ('hu', 'zsaru')])])

    def test_other_language_entries_are_ignored(self):
        self.assertEqual(list(sb.edition_groups(dict(self.PL, lang_code='de'), 'pl', EIGHT, de.valid_term)), [])

    def test_third_edition_counts_as_its_own_family(self):
        groups = list(sb.groups_from_rows(DE_HUND)) + list(sb.edition_groups(self.PL, 'pl', EIGHT, de.valid_term))
        rows, _ = bridged(groups, [('es', 'perro', 'hu')])
        self.assertEqual(rows, [('es', 'perro', 'hu', 'kutya', 0)])


class Agreement(unittest.TestCase):
    def test_two_editions_agree(self):
        rows, _ = bridged(list(sb.groups_from_rows(DE_HUND + FR_CHIEN)), [('es', 'perro', 'hu')])
        self.assertEqual(rows, [('es', 'perro', 'hu', 'kutya', 0)])

    def test_one_edition_alone_is_not_enough(self):
        rows, stats = bridged(list(sb.groups_from_rows(DE_HUND)), [('es', 'perro', 'hu')])
        self.assertEqual(rows, []); self.assertGreater(stats['bridge_single_family'], 0)

    def test_one_edition_plus_alignments_is_enough(self):
        rows, _ = bridged(list(sb.groups_from_rows(DE_HUND)), [('es', 'perro', 'it')], opus={('es', 'perro', 'it', 'cane'): sb.OPUS_MIN})
        self.assertEqual(rows, [('es', 'perro', 'it', 'cane', 0)])

    def test_only_gaps_are_filled(self):
        rows, _ = bridged(list(sb.groups_from_rows(DE_HUND + FR_CHIEN)), [('hu', 'kutya', 'it')])
        self.assertEqual(rows, [])  # kutya>it has one family (de) and no alignments

    def test_blocked_pairs_are_dropped(self):
        rows, stats = bridged(list(sb.groups_from_rows(DE_HUND + FR_CHIEN)), [('es', 'perro', 'hu')],
                              blocked=lambda s, a, t, b: 'sensitive_blocked' if b == 'kutya' else None)
        self.assertEqual(rows, []); self.assertEqual(stats['sensitive_blocked'], 1)

    def test_keeps_at_most_two_ranked_targets(self):
        groups = [('de', 'noun', 'x', [('de', 'A'), ('es', 'perro'), ('hu', w)]) for w in ('kutya', 'eb', 'kutyus')]
        groups += [('fr', 'noun', 'y', [('fr', 'B'), ('es', 'perro'), ('hu', w)]) for w in ('kutya', 'eb', 'kutyus')]
        rows, _ = bridged(groups, [('es', 'perro', 'hu')], frequency={('hu', 'kutya'): 900, ('hu', 'eb'): 9000, ('hu', 'kutyus'): 90000})
        self.assertEqual([(r[3], r[4]) for r in rows], [('kutya', 0), ('eb', 1)])


if __name__ == '__main__':
    unittest.main()
