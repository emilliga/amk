"""Export attested common-word definitions and verb forms from pinned snapshots.

Android supplement only; does not rewrite the published packs or iOS assets.
Usage: python scripts/build-android-word-notes.py <lexicon-sources-directory>
"""
import gzip, hashlib, json, pathlib, sys, unicodedata
ROOT = pathlib.Path(__file__).resolve().parents[1]
def fold(word):
    return ''.join(c for c in unicodedata.normalize('NFD', word.lower()) if not unicodedata.combining(c)).replace('ß','ss').replace('ı','i').replace('’',"'")
def build(cache):
    starters = json.loads((ROOT/'assets/starter-vocabulary.json').read_text(encoding='utf8'))['packs']
    result = {'schema':1, 'attribution':'Wiktionary contributors via Kaikki/Wiktextract, CC BY-SA 4.0; see docs/lexicon-sources.json and assets/licenses/.', 'sources':{}, 'words':{}}
    for source in json.loads((ROOT/'docs/lexicon-sources.json').read_text(encoding='utf8')):
        code=source['code']; wanted={fold(w) for w,_ in starters[code]['words']}
        wanted.update({'op','fuimos','estamos'})
        path=cache/source['file']
        with path.open('rb') as f:
            assert hashlib.file_digest(f,'sha256').hexdigest()==source['sha256'],code
        result['sources'][code]=source['sha256']; notes={}
        with gzip.open(path,'rt',encoding='utf8') as lines:
            for line in lines:
                entry=json.loads(line); word=entry.get('word',''); key=fold(word)
                if key not in wanted: continue
                for sense in entry.get('senses',[]):
                    if any(t in sense.get('tags',[]) for t in ('obsolete','archaic','nonstandard','misspelling')): continue
                    glosses=sense.get('glosses',[])
                    if not glosses: continue
                    gloss='; '.join(glosses)[:700]
                    record={'word':word,'definition':gloss,'pos':entry.get('pos','')}
                    lemmas=[x['word'] for x in sense.get('form_of',[]) if x.get('word')]
                    if lemmas: record['lemmas']=lemmas
                    tags=sense.get('tags',[])
                    if tags: record['tags']=tags
                    rows=notes.setdefault(key,[])
                    if not any(r['definition']==gloss and r['word']==word for r in rows) and len(rows)<8: rows.append(record)
        result['words'][code]=notes
        print(code,len(notes),flush=True)
    (ROOT/'assets/android-word-notes.json').write_text(json.dumps(result,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf8')
if __name__=='__main__': build(pathlib.Path(sys.argv[1]))
