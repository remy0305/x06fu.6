"""Compare same-source-frame detections, separately from real-time dropped frames."""
import json,pathlib,collections,math
root=pathlib.Path(__file__).resolve().parents[1];folder=root/'verification-a54/model-format-ab'
groups=collections.defaultdict(dict)
for file in [folder/'fp32-frames.jsonl',folder/'fp16-frames.jsonl']:
    if not file.exists():continue
    for line in file.read_text(encoding='utf-8-sig').splitlines():
        row=json.loads(line)
        if row['mode']=='all_frames':groups[(file.stem,row['backend'],row['pass'])][row['frame']]=row
def iou(a,b):
    area=lambda d:max(0,d[4]-d[2])*max(0,d[5]-d[3])
    overlap=max(0,min(a[4],b[4])-max(a[2],b[2]))*max(0,min(a[5],b[5])-max(a[3],b[3]))
    return overlap/max(1,area(a)+area(b)-overlap)
reports=[]
for (file,backend,run),frames in groups.items():
    baseline=groups.get((file,'ONNX_CPU4',0),{})
    missing=[];scores=[];overlaps=[];strong_reference=0;strong_missing=[];largest=None
    for frame,row in frames.items():
        if frame not in baseline:continue
        for ball in baseline[frame]['boxes']:
            if ball[0]!=0 or ball[1]<.15:continue
            candidates=[d for d in row['boxes'] if d[0]==0 and d[1]>=.15]
            candidate=max(candidates,key=lambda d:iou(ball,d),default=None)
            if ball[1]>=.3:strong_reference+=1
            if candidate is None or iou(ball,candidate)<.5:
                missing.append(frame)
                if ball[1]>=.3:strong_missing.append(frame)
            else:
                error=abs(candidate[1]-ball[1]);scores.append(error);overlaps.append(iou(ball,candidate))
                if largest is None or error>largest['absolute_error']:
                    largest={'frame':frame,'absolute_error':error,'reference_box':ball,'candidate_box':candidate}
    reports.append({'backend':backend,'run':run,'dataset':file,'frames':len(frames),'high_conf_reference_instances':strong_reference,
                    'missing_ball_frames_at_conf_015':missing,'missing_ball_frames_at_conf_030':strong_missing,
                    'max_matched_ball_confidence_error':max(scores,default=None),'min_matched_ball_iou':min(overlaps,default=None),'largest_confidence_difference':largest})
(folder/'frame-agreement.json').write_text(json.dumps(reports,indent=2),encoding='utf-8')
print(json.dumps(reports,indent=2))
