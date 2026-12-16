"""Apply reviewed translation repairs to local pack artifacts before publication.

Published releases are immutable. If these files have already been distributed,
generate a new catalog/release version instead of replacing their release assets.
"""
import importlib.util,json,pathlib,sqlite3
from translation_quality import apply_reviews
ROOT=pathlib.Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('packs',ROOT/'scripts/build-language-packs.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
module.catalog=json.loads((ROOT/'assets/language-packs.json').read_text(encoding='utf-8'))['packs']
original=ROOT/'build/language-packs/original.sqlite'
if original.exists():
    with sqlite3.connect(original) as db:apply_reviews(db,ROOT)
for code in module.CODES:
    path=module.OUT/(code+'.sqlite');db=sqlite3.connect(path)
    apply_reviews(db,ROOT,strict_defaults=False)
    info=module.catalog[code];module.publish(code,db,path,info['license'],info['sources'])
(ROOT/'assets/language-packs.json').write_text(json.dumps(dict(schema=1,packs=module.catalog),ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
