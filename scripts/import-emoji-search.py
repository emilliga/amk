"""Import Unicode CLDR 46 search annotations. License: assets/licenses/UNICODE-LICENSE.txt.
Run generate-emoji-catalog.py afterwards; source URLs and hashes are retained.
"""
from pathlib import Path
import hashlib,json,urllib.request,xml.etree.ElementTree as ET
r=Path(__file__).resolve().parents[1]
cache=r/'build/cldr';cache.mkdir(parents=True,exist_ok=True)
terms={};sources=[]
for code in ['en','es','de','fr','it','hu','pt','tr']:
 for folder in ['annotations','annotationsDerived']:
  url=f'https://raw.githubusercontent.com/unicode-org/cldr/release-46/common/{folder}/{code}.xml'
  p=cache/f'{folder}-{code}.xml'
  if not p.exists():p.write_bytes(urllib.request.urlopen(url,timeout=45).read())
  raw=p.read_bytes();sources.append({'url':url,'sha256':hashlib.sha256(raw).hexdigest()})
  for item in ET.fromstring(raw).iter('annotation'):
   if item.text and item.text not in ['↑↑↑','↑↑↑↑']:
    emoji=item.attrib['cp'].replace('\ufe0f','')
    terms.setdefault(emoji,{}).setdefault(code,[]).append(item.text)
out={'version':'CLDR 46','sources':sources,'terms':{emoji:{code:' | '.join(dict.fromkeys(values)) for code,values in langs.items()} for emoji,langs in terms.items()}}
(r/'data/emoji/cldr-search-46.json').write_text(json.dumps(out,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf8')
print('Prepared CLDR keywords for',len(terms),'emoji')
