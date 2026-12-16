import gzip,hashlib,json

def package(root,database,manifest):
    asset=root/'assets';compressed=database.parent/'dictionary.sqlite.gz'
    with database.open('rb') as f,compressed.open('wb') as out:
        with gzip.GzipFile(fileobj=out,mode='wb',mtime=0,compresslevel=6) as z:
            while chunk:=f.read(1024*1024):z.write(chunk)
    parts=[]
    with compressed.open('rb') as f:
        index=0
        while data:=f.read(32*1024*1024):
            index+=1;name=f'lexicon-{index:03d}.gzpart';(asset/name).write_bytes(data)
            parts.append({'file':name,'bytes':len(data),'sha256':hashlib.sha256(data).hexdigest()})
    for previous in asset.glob('lexicon-*.gzpart'):
        if previous.name not in {p['file'] for p in parts}:previous.unlink()
    with database.open('rb') as f:manifest['database_sha256']=hashlib.file_digest(f,'sha256').hexdigest()
    manifest['dataset_id']=manifest['database_sha256'][:16]
    manifest['database_bytes']=database.stat().st_size;manifest['compressed_bytes']=compressed.stat().st_size;manifest['parts']=parts
    (root/'docs/lexicon-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (asset/'lexicon-parts.json').write_text(json.dumps({'schema_version':manifest.get('schema_version',6),'dataset_id':manifest['dataset_id'],'database_sha256':manifest['database_sha256'],'database_bytes':manifest['database_bytes'],'parts':[p['file'] for p in parts]},indent=2)+'\n')
    print(json.dumps({'complete':True,'vocabulary':manifest['vocabulary_counts'],'terms':manifest['translation_terms'],'senses':manifest['sense_count'],'database_bytes':manifest['database_bytes'],'compressed_bytes':manifest['compressed_bytes'],'parts':len(parts)}),flush=True)
