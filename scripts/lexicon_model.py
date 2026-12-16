"""Sense identity and usage ranking shared by the importer and regression checks."""
import collections,hashlib,json,pathlib
_reviews=json.loads((pathlib.Path(__file__).resolve().parents[1]/'docs/translation-reviews.json').read_text(encoding='utf-8'))
CONTEXT_REQUIRED={(item['source_language'],item['source_word'].casefold()) for item in _reviews.get('context_required',[])}
REJECTED={(item['source_language'],item['source_word'],item['sense'],item['target_language'],item['target_word']) for item in _reviews['rejections']}
LANGUAGES={'en':'English','es':'Spanish','de':'German','fr':'French','it':'Italian','hu':'Hungarian','pt':'Portuguese','tr':'Turkish'}
EXCLUDED={'obsolete','archaic','dated','rare','nonstandard','error-unrecognized-form'}
GRAMMATICAL={'masculine','feminine','neuter','common-gender','singular','plural','dual','invariable','m-f','mf','f','m','n'}
def valid_term(value):return isinstance(value,str) and 0<len(value)<=80 and any(c.isalpha() for c in value) and not any(c in value for c in '\n\t[]{}')
def translation_groups(entry,code,languages=LANGUAGES):
    head=entry.get('word','');pos=entry.get('pos','')
    if (code,head.casefold()) in CONTEXT_REQUIRED:return []
    if not valid_term(head):return []
    translations=[t for sense in entry.get('senses',[]) for t in sense.get('translations',[])]+entry.get('translations',[])
    buckets=collections.defaultdict(dict)
    for translation in translations:
        language=translation.get('lang_code',translation.get('code'));label=translation.get('sense','').strip();value=translation.get('word','').strip();tags=translation.get('tags',[])
        if (code,head,label,language,value) in REJECTED:continue
        if language not in languages or not label or not valid_term(value) or EXCLUDED.intersection(tags):continue
        register=[tag for tag in tags if tag not in GRAMMATICAL]
        dialect=translation.get('lang',languages[language])!=languages[language] or any('German' in tag or tag in {'dialectal','regional','Austrian','Swiss','Switzerland','Viennese'} for tag in register)
        rank=(20 if ' ' in value else 0)+(30 if any(tag in {'informal','slang','colloquial'} for tag in register) else 0)+(50 if dialect else 0)
        notes=register[:]
        if translation.get('lang',languages[language])!=languages[language]:notes.insert(0,translation['lang'])
        item=(language,value,rank,', '.join(dict.fromkeys(notes)))
        previous=buckets[label].get((language,value))
        if previous is None or rank<previous[2]:buckets[label][(language,value)]=item
    groups=[]
    for order,(label,values) in enumerate(buckets.items()):
        represented={code}|{item[0] for item in values.values()}
        if len(represented)<2:continue
        identity=json.dumps([code,head,pos,entry.get('etymology_number',0),label],ensure_ascii=False)
        sid=hashlib.sha256(identity.encode()).hexdigest()[:24]
        try:etymology=int(entry.get('etymology_number',0) or 0)
        except (TypeError,ValueError):etymology=0
        priority=(0 if pos=='noun' else 100 if pos=='verb' else 200)+(len(LANGUAGES)-len(represented))*10+min(etymology,9)*2+order
        groups.append((sid,label,pos,code,head,priority,list(values.values())))
    return groups
