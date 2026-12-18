import json,statistics,pathlib
for i in (0,1,6):
    path=pathlib.Path('verification-a54/reference-videos')/f'video-{i:02}-size512-fps12.jsonl'
    rows=[json.loads(s) for s in path.open()]
    boxes=[d for r in rows for d in r['detections'] if d[0]==3 and d[1]>=.5]
    print(i,'hoop median',statistics.median(d[4]-d[2] for d in boxes),statistics.median(d[5]-d[3] for d in boxes))
