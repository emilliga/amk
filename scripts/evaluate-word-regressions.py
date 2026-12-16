"""Per-word top-1 regressions between the v1 lookup and pack schema 2.

Usage: python -X utf8 scripts/evaluate-word-regressions.py <source-cache> <lexicon.sqlite> <direct.sqlite> <work.sqlite> <out.json> <words>

A word regresses in a direction when the v1 top-1 target is in the reference (union of
held-out FreeDict and multi-family consensus, see evaluate-translations.py) and the v2 top-1
is not. Reports counts of regressed and improved words and the ten most frequent regressions.
"""
import importlib.util,json,pathlib,sqlite3,sys
sys.path.insert(0,'scripts')
spec=importlib.util.spec_from_file_location('ev','scripts/evaluate-translations.py');ev=importlib.util.module_from_spec(spec);spec.loader.exec_module(ev)
lm=ev.lm;fold=lm.fold
cache,lex,direct,work,out=sys.argv[1:6];N=int(sys.argv[6])
db=sqlite3.connect(':memory:');db.execute('ATTACH DATABASE ? AS lex',(lex,));db.execute('ATTACH DATABASE ? AS d',(direct,))
for t in ('vocabulary','senses','terms','inflections','native_pos','sense_preferences'):db.execute(f'CREATE TEMP VIEW {t} AS SELECT * FROM lex.{t}')
db.execute('CREATE TEMP VIEW direct_translations AS SELECT * FROM d.direct_translations')
ex=frozenset(json.load(open('docs/shared-dictionary-repairs.json',encoding='utf-8'))['excludedSenses'])
c=pathlib.Path(cache);refs={'heldout':ev.heldout(c),'consensus':ev.consensus(sqlite3.connect(f'file:{work}?mode=ro',uri=True))}
print('refs loaded',flush=True)
words={x:ev.frequent_words(db,x,N) for x in ev.LANGS};senses={};res={}
for a in ev.LANGS:
  for b in ev.LANGS:
    if a==b:continue
    lost=[];won=0
    for w in words[a]:
      gold=set().union(*(r.get((a,b),{}).get(fold(w),set()) for r in refs.values()))
      if not gold:continue
      bf=lm.v1_targets(db,w,a,b,ex,cache=senses);af,via=lm.v2_targets(db,w,a,b,ex,cache=senses)
      bo=bool(bf) and fold(bf[0]) in gold;ao=bool(af) and fold(af[0]) in gold
      if bo and not ao:lost.append(dict(word=w,before=bf[0],after=af[0] if af else None,via_english=via))
      won+=ao and not bo
    res[f'{a}>{b}']=dict(regressed=len(lost),improved=won,worst=lost[:10])
    print(a,b,len(lost),won,flush=True)
json.dump(dict(words_per_language=N,reference='union of held-out and consensus',directions=res),open(out,'w',encoding='utf-8'),ensure_ascii=False,indent=1)
print('complete',flush=True)
