"""Download a large official PyPI wheel in ranged chunks and verify its published SHA256."""
import concurrent.futures,hashlib,json,pathlib,requests,sys,time
package,version=sys.argv[1:3]
root=pathlib.Path(__file__).resolve().parents[1]/'.tools/ab-wheels';root.mkdir(parents=True,exist_ok=True)
meta=requests.get(f'https://pypi.org/pypi/{package}/{version}/json',timeout=30).json()
wheel=next(u for u in meta['urls'] if 'cp311' in u['filename'] and 'win_amd64' in u['filename'])
destination=root/wheel['filename'];size=wheel['size'];step=2*1024*1024
parts=root/(wheel['filename']+'.parts');parts.mkdir(exist_ok=True)
def fetch(index):
    start=index*step;end=min(size-1,start+step-1);path=parts/f'{index:05}.bin';needed=end-start+1
    if path.exists() and path.stat().st_size==needed:return index
    for retry in range(4):
        try:
            with requests.get(wheel['url'],headers={'Range':f'bytes={start}-{end}'},stream=True,timeout=(15,90)) as r:
                r.raise_for_status();assert r.status_code==206,r.status_code
                assert r.headers.get('Content-Range','').startswith(f'bytes {start}-{end}/')
                with path.open('wb') as out:
                    for data in r.iter_content(65536):out.write(data)
            assert path.stat().st_size==needed;return index
        except Exception:
            if retry==3:raise
            time.sleep(2)
count=(size+step-1)//step
with concurrent.futures.ThreadPoolExecutor(max_workers=24) as pool:
    for done,_ in enumerate(concurrent.futures.as_completed(pool.submit(fetch,i) for i in range(count)),1):
        if done%8==0 or done==count:print(f'{package}: {done}/{count} chunks',flush=True)
digest=hashlib.sha256()
with destination.open('wb') as out:
    for i in range(count):
        data=(parts/f'{i:05}.bin').read_bytes();out.write(data);digest.update(data)
assert digest.hexdigest()==wheel['digests']['sha256'],digest.hexdigest()
(root/(wheel['filename']+'.json')).write_text(json.dumps({'source':wheel['url'],'sha256':digest.hexdigest(),'bytes':size},indent=2),encoding='utf-8')
print(f'Verified {destination}',flush=True)
