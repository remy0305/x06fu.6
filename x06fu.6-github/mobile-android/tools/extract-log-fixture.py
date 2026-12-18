import json,pathlib,sys
rows=[json.loads(s) for s in open(sys.argv[1],encoding='utf-8-sig')]
rows=[r for r in rows if r['session']==sys.argv[2] and r['analysis_token']==int(sys.argv[3])]
start=rows[0]['source_seconds']
with pathlib.Path(sys.argv[4]).open('w',encoding='utf-8') as out:
    for r in rows:
        boxes=';'.join(','.join(map(str,d)) for d in r['detections'])
        out.write(f"{r['source_seconds']-start}\t{r['width']}\t{r['height']}\t{boxes}\n")
