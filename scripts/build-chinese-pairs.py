"""Build assets/chinese-pairs.tsv: how often one Chinese character follows another, for ranking pinyin candidates.

  python -I -X utf8 scripts/build-chinese-pairs.py <cmn_sentences.tsv.bz2> <Unihan.zip>

Owner, 11 Dec 2026: "xiang" typed after 我 offered 向 before 想. The zh packs rank characters by overall frequency only
(向 74, 想 88), so the keyboard needs to know what usually follows the previous character: in Tatoeba's Mandarin sentences
我想 occurs in 1,099 sentences and 我向 in 45. ChineseInput divides a candidate's pack rank by 1 + the count of
(previous character, its first character).

Source: Tatoeba's Mandarin export (cmn_sentences.tsv.bz2, CC BY 2.0 FR, pinned below). Each sentence is counted in both
simplified and traditional characters (Unihan kSimplifiedVariant / kTraditionalVariant), so the table serves zh-Hans and
zh-Hant; a pair counts once per sentence. Pairs seen in fewer than MIN_SENTENCES sentences are left out.
Output: one "<char><char>\t<sentences>" line per pair, sorted by the two code points (the apps binary-search it).
"""
import bz2, collections, hashlib, pathlib, re, sys, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT = ROOT / 'assets/chinese-pairs.tsv'
SOURCE = {'url': 'https://downloads.tatoeba.org/exports/per_language/cmn/cmn_sentences.tsv.bz2',
          'sha256': '688ad4e0a171731b99737b488757173a41bef495561b3db906c114aba673ccfc', 'downloaded': '2026-12-11'}
MIN_SENTENCES = 3
HAN = re.compile(r'[\u3400-\u4dbf\u4e00-\u9fff]+')


def sha(path):
    with open(path, 'rb') as handle: return hashlib.file_digest(handle, 'sha256').hexdigest()


def variants(unihan):
    simplified, traditional = {}, {}
    with zipfile.ZipFile(unihan) as archive:
        for line in archive.read('Unihan_Variants.txt').decode('utf-8').splitlines():
            if not line or line.startswith('#'): continue
            point, field, value = line.split('\t')
            char, first = chr(int(point[2:], 16)), chr(int(value.split()[0][2:].split('<')[0], 16))
            if first == char: continue
            if field == 'kSimplifiedVariant': simplified[char] = first
            elif field == 'kTraditionalVariant': traditional.setdefault(char, first)
    return simplified, traditional


def pair_counts(lines, simplified, traditional):
    counts = collections.Counter()
    for line in lines:
        parts = line.rstrip('\n').split('\t')
        if len(parts) < 3: continue
        text = parts[2]; seen = set()
        for form in (''.join(simplified.get(c, c) for c in text), ''.join(traditional.get(c, c) for c in text)):
            for run in HAN.findall(form): seen.update(a + b for a, b in zip(run, run[1:]))
        counts.update(seen)
    return counts


def main():
    sentences, unihan = sys.argv[1], sys.argv[2]
    if sha(sentences) != SOURCE['sha256']: raise SystemExit(f'{sentences} is not the pinned Tatoeba export')
    simplified, traditional = variants(unihan)
    with bz2.open(sentences, 'rt', encoding='utf-8') as stream: counts = pair_counts(stream, simplified, traditional)
    kept = sorted(((p, n) for p, n in counts.items() if n >= MIN_SENTENCES), key=lambda item: (ord(item[0][0]), ord(item[0][1])))
    OUT.write_text(''.join(f'{p}\t{n}\n' for p, n in kept), encoding='utf-8', newline='\n')
    print({'pairs': len(kept), 'bytes': OUT.stat().st_size, 'source': SOURCE})


if __name__ == '__main__':
    main()
