"""Language journeys for the suggestion bar on the Pixel (docs/agent-workflow/feature-maps/suggestions.md). Synthetic words only.

  python -X utf8 scripts/amk_langtest.py latin | other | retest
"""
import json, os, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import amk_drive as d

NEXT = {'latin': 'Letras devanagari', 'devanagari': 'Letras cirílicas', 'cyrillic': 'Letras griegas', 'greek': 'Pinyin',
        'pinyin': 'Zhuyin', 'zhuyin': 'Kana japonés', 'kana': 'Japonés en rōmaji', 'romaji': 'Letras latinas'}
def switch_to(name):
    for _ in range(10):
        ks = d.keys(d.dump())
        sw = next(n for n in ks if n['y0'] > 1800 and 130 < n['x0'] < 160)
        if sw['desc'] == NEXT[name]: return True
        d.tap(sw['cx'], sw['cy']); time.sleep(0.9)
    return False

def run(cases, first):
    print('switch', first, switch_to(first), flush=True)
    for lang, typed, want in cases:
        d.clear(); time.sleep(0.6)
        r = d.type_text(typed)
        s = d.type_text('', space=True)
        print(json.dumps({'lang': lang, 'typed': typed, 'want': want, 'missing': r['missing'], 'bar': r['strip'][:6], 'after_space': s['strip'][:6], 'editor': s['editor']}, ensure_ascii=False), flush=True)

LATIN = [
 ('en','beautif','beautiful'), ('en','hous','house'),
 ('es','cancion','canción'), ('es','graci','gracias'),
 ('de','uber','über'), ('de','schon','schön'),
 ('fr','francais','français'), ('fr','tres','très'),
 ('it','perche','perché'), ('it','citta','città'),
 ('pt','nao','não'), ('pt','obrigad','obrigado'),
 ('hu','koszonom','köszönöm'), ('hu','jaro','járó'),
 ('tr','tesekkur','teşekkür'), ('tr','guzel','güzel'),
 ('pl','dziekuje','dziękuję'), ('pl','zolty','żółty'),
 ('cs','dekuji','děkuji'), ('cs','prilis','příliš'),
 ('nl','dankj','dankjewel'), ('nl','mooi','mooi'),
 ('la','puell','puella'), ('la','amicu','amicus'),
]
if __name__ == '__main__':
    which = sys.argv[1]
    if which == 'latin': run(LATIN, 'latin')

OTHER = [
 ('cyrillic', [('ru','приве','привет'), ('ru','спасиб','спасибо'), ('ru','хорош','хорошо')]),
 ('greek', [('el','καλημερα','καλημέρα'), ('el','ευχαριστω','ευχαριστώ'), ('el','σπιτ','σπίτι')]),
 ('devanagari', [('hi','नमस्','नमस्ते'), ('hi','किताब','किताब'), ('sa','देव','देव')]),
 ('romaji', [('ja','arigatou','ありがとう'), ('ja','nihon','日本')]),
 ('zhuyin', [('zh-Hant','ㄋㄧˇㄏㄠˇ','你好'), ('zh-Hant','ㄒㄧㄝˋㄒㄧㄝ˙','謝謝')]),
]
if __name__ == '__main__' and sys.argv[1] == 'other':
    for layout, cases in OTHER: run(cases, layout)

RETEST = [
 ('latin', [('it','perche','perché'), ('hu','koszonom','köszönöm'), ('cs','prilis','příliš'), ('en','hous','house'), ('pt','nao','não'),
            ('de','schon','schon'), ('es','que','que'), ('hu','jaro','járó'), ('tr','tesekkur','teşekkür'), ('pl','dziekuje','dziękuję')]),
 ('cyrillic', [('ru','спасиб','спасибо'), ('ru','хорош','хорош')]),
]
if __name__ == '__main__' and sys.argv[1] == 'retest':
    for layout, cases in RETEST: run(cases, layout)
