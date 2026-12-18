import json, collections, statistics, sys
rows = [json.loads(s) for s in open(sys.argv[1], encoding='utf-8-sig')]
session = sys.argv[2] if len(sys.argv)>2 else rows[-1]['session']
rows = [r for r in rows if r['session']==session]
if len(sys.argv)>3:
    rows=[r for r in rows if r['analysis_token']==int(sys.argv[3])]
print('session', session, 'groups', collections.Counter((r['analysis_token'],r['camera_binding']) for r in rows))
print('fps median',statistics.median(r['fps'] for r in rows),'latency median',statistics.median(r['latency_ms'] for r in rows))
start=rows[0]['source_seconds']
for i,r in enumerate(rows):
    key=lambda x:(x['shots'],x['made'],x['hoop_state'])
    if i==0 or key(r)!=key(rows[i-1]):
        print(round(r['source_seconds']-start,3),key(r),r['hoop_reason'],'ball',r.get('hoop_ball'),'hoop',r.get('tracked_hoop'))
print('keys',list(rows[-1]))
if len(sys.argv)>4:
    a,b=map(float,sys.argv[4:6])
    for r in rows:
        if a<=r['source_seconds']<=b:
            print('FRAME',r['source_seconds'],r['arc_reason'],r.get('hoop_ball'),r.get('previous_hoop_ball'),r.get('tracked_hoop'),[d for d in r['detections'] if d[0] in (0,3)])
