"""Aggregate measured device results; verify production files were untouched."""
import pathlib,json,hashlib,collections
root=pathlib.Path(__file__).resolve().parents[1];folder=root/'verification-a54/model-format-ab'
before=json.loads((folder/'production-before.json').read_text(encoding='utf-8'))
after={key:hashlib.sha256((root/pathlib.Path(key)).read_bytes()).hexdigest() for key in before}
changed=[key for key in before if before[key]!=after[key]]
(folder/'production-integrity.json').write_text(json.dumps({'unchanged':not changed,'changed':changed,'hashes':after},indent=2),encoding='utf-8')
assert not changed,changed
rows=[]
for experiment in ['fp32','fp16']:
    path=folder/f'{experiment}-results.jsonl'
    if not path.exists():continue
    for line in path.read_text(encoding='utf-8-sig').splitlines():
        if line.strip():row=json.loads(line);row['experiment']=experiment;rows.append(row)
(folder/'device-results.jsonl').write_text(''.join(json.dumps(row)+'\n' for row in rows),encoding='utf-8')
groups=collections.defaultdict(list);errors=[]
for row in rows:
    if row['status']=='ok':groups[(row['experiment'],row['backend'],row['mode'])].append(row)
    else:errors.append(row)
summaries=[]
for (experiment,backend,mode),items in sorted(groups.items()):
    eligible=sum(i['reference_ball_instances'] for i in items);missed=sum(i['missed_reference_balls'] for i in items)
    summary={'experiment':experiment,'backend':backend,'mode':mode,'runs':len(items),'average_analysis_fps':sum(i['frames'] for i in items)/sum(i['seconds'] for i in items),
             'run_fps':[round(i['analysis_fps'],3) for i in items],'shots':[i['shots'] for i in items],'made':[i['made'] for i in items],
             'processed_frames':[i['frames'] for i in items],'ball_frames':[i['ball_detected_frames'] for i in items],
             'reference_balls':eligible,'missed_reference_balls':missed,'extra_high_confidence_balls':sum(i['extra_high_confidence_balls'] for i in items),
             'missed_reference_percent':100*missed/eligible if eligible else None}
    summaries.append(summary)
report={'device':'Samsung Galaxy A54 SM-A5460','input':416,'pose':False,'angles':False,'production_unchanged':True,
        'note':'Replay benchmark on real phone, not live camera FPS. Reference agreement is not annotated recall.',
        'summaries':summaries,'errors':errors}
(folder/'summary.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps(report,indent=2))
