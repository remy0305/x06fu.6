import collections,json,pathlib,statistics,sys
folder=pathlib.Path(sys.argv[1]); rows=[]
for name in ('shot-trace.previous.jsonl','shot-trace.jsonl'):
    path=folder/name
    if not path.exists():continue
    for line in path.read_text(encoding='utf-8-sig').splitlines():
        try: rows.append(json.loads(line))
        except ValueError:pass
rows.sort(key=lambda r:r.get('wall_ms',r.get('wall_time_ms',0)))
groups=collections.defaultdict(list)
for row in rows:groups[(row['session'],row['analysis_token'],row['camera_binding'])].append(row)
summaries=[]
for key,part in groups.items():
    reasons=collections.Counter(r['arc_reason'] for r in part)
    states=[];previous=None
    for r in part:
        signature=(r['hoop_state'],r['hoop_result'],r['shots'],r['made'])
        if signature!=previous:
            states.append({k:r.get(k) for k in ('source_seconds','hoop_state','hoop_result','shots','made','hoop_reason')});previous=signature
    summary={'key':key,'frames':len(part),'duration':part[-1]['source_seconds']-part[0]['source_seconds'],
             'shots':part[-1]['shots'],'made':part[-1]['made'],'fps_median':statistics.median(r.get('fps',0) for r in part),
             'reasons':reasons,'transitions':states,'backend':part[-1].get('backend'),
             'first_keys':list(part[0])}
    summary['skeleton_frames']=sum(r.get('skeleton_enabled',False) for r in part)
    summary['angle_frames']=sum(r.get('angles_enabled',False) for r in part)
    summary['ball_candidate_frames']=sum(any(d[0]==0 and d[1]>=.15 for d in r['detections']) for r in part)
    summary['hoop_candidate_frames']=sum(any(d[0]==3 and d[1]>=.5 for d in r['detections']) for r in part)
    summaries.append(summary)
(folder/'round-summary.json').write_text(json.dumps(summaries,ensure_ascii=False,indent=2),encoding='utf-8')
for row in summaries:
    if row['key'][0]!='1791286778905' or row['key'][1]<46 or row['frames']<100:continue
    print(json.dumps({k:v for k,v in row.items() if k not in ('transitions','first_keys')},ensure_ascii=False))
