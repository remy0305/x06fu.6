import json,collections,statistics,sys
groups=collections.defaultdict(list)
for line in open(sys.argv[1],encoding='utf-8-sig'):
    r=json.loads(line)
    if r.get('app_version')=='1.3.7':groups[(r['session'],r['analysis_token'])].append(r)
for key,rs in groups.items():
    if len(rs)>=10:
        print(key,'frames',len(rs),'sizes',dict(collections.Counter(r['model_input_size'] for r in rs)),'fps median',round(statistics.median(r['fps'] for r in rs),2),'hoop frames',sum('tracked_hoop' in r for r in rs))
