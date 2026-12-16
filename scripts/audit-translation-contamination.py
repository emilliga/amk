"""Scan every installed-library translation edge for extraction contamination.

Reports are review candidates, not automatic linguistic verdicts. In particular,
shared names, borrowings and genuine phrases must not be deleted by a heuristic.
"""
import argparse,collections,csv,json,pathlib,re,sqlite3
ROOT=pathlib.Path(__file__).resolve().parents[1]

def scan(db):
    flags=[]
    for sid,word,codes in db.execute("""SELECT t.sense_id,t.word,group_concat(DISTINCT t.language)
        FROM terms t JOIN senses s ON s.id=t.sense_id
        WHERE t.language!=s.source_language AND instr(trim(t.word),' ')>0
        GROUP BY t.sense_id,t.word HAVING count(DISTINCT t.language)>=3"""):
        flags.append((sid,word,'copied_phrase_across_languages',codes))
    for sid,word,code in db.execute("""SELECT t.sense_id,t.word,t.language FROM terms t
        JOIN senses s ON s.id=t.sense_id WHERE t.language!=s.source_language"""):
        if word.rstrip().endswith(('.','!','?')):
            flags.append((sid,word,'sentence_punctuation',code))
        if len(word.split())>=6:
            flags.append((sid,word,'long_sentence_fragment',code))
        if re.search(r'\b(?:conditional|imperfect|preterite|past|present|future) tense\b|\b(?:use the|see usage|not translated)\b',word,re.I):
            flags.append((sid,word,'grammar_instruction_as_word',code))
    result=[]
    for sid,word,reason,codes in sorted(set(flags)):
        source=db.execute('SELECT source_language,source_word,label FROM senses WHERE id=?',(sid,)).fetchone()
        result.append(dict(sense_id=sid,source_language=source[0],source_word=source[1],sense=source[2],target_word=word,target_languages=codes,reason=reason,status='needs_source_review'))
    return result

GRAMMAR=re.compile(r'\b(?:conditional|imperfect|preterite|past|present|future) tense\b|\b(?:use the|see usage|not translated|see example)\b',re.I)

def scan_direct(db):
    """Same contamination signals over direct per-pair rows (pack schema 2). Never mutates."""
    if not db.execute("SELECT 1 FROM sqlite_master WHERE name='direct_translations'").fetchone():return []
    flags=[]
    for src,word,tgt,value,source in db.execute('SELECT src_lang,src_word,tgt_lang,tgt_word,source FROM direct_translations'):
        reasons=[]
        if value.rstrip().endswith(('.','!','?')):reasons.append('sentence_punctuation')
        if len(value.split())>=6:reasons.append('long_sentence_fragment')
        if GRAMMAR.search(value):reasons.append('grammar_instruction_as_word')
        for reason in reasons:flags.append(dict(source_language=src,source_word=word,target_language=tgt,target_word=value,evidence=source,reason=reason,status='needs_source_review'))
    return flags

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('database',type=pathlib.Path);parser.add_argument('--output',type=pathlib.Path,default=ROOT/'docs/translation-contamination')
    args=parser.parse_args()
    with sqlite3.connect(args.database) as db:
        flags=scan(db)
        summary=dict(term_links_scanned=db.execute('SELECT count(*) FROM terms').fetchone()[0],senses_scanned=db.execute('SELECT count(*) FROM senses').fetchone()[0],flagged_rows=len(flags),flagged_senses=len({f['sense_id'] for f in flags}),flags_by_reason=dict(collections.Counter(f['reason'] for f in flags)),policy='Flags require source review; no automatic deletion, native-speaker approval or semantic accuracy certification.',source_words=sorted({f['source_word'] for f in flags}))
    args.output.parent.mkdir(parents=True,exist_ok=True)
    args.output.with_suffix('.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    with args.output.with_suffix('.csv').open('w',encoding='utf-8',newline='') as stream:
        writer=csv.DictWriter(stream,fieldnames=['sense_id','source_language','source_word','sense','target_word','target_languages','reason','status']);writer.writeheader();writer.writerows(flags)
    print(json.dumps({k:v for k,v in summary.items() if k!='source_words'},ensure_ascii=False))
    print('Copied phrases:',json.dumps([f for f in flags if f['reason']=='copied_phrase_across_languages'],ensure_ascii=False)[:12000])
if __name__=='__main__':main()
