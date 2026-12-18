"""Exercise real model, Pose, preview, switches, records and H.264 output through HTTP API."""
from pathlib import Path
import sys,json,time,cv2
from fastapi.testclient import TestClient
ROOT=Path(__file__).resolve().parent
sys.path.insert(0,str(ROOT/'BE'))
import app

source=ROOT/'diagnostics/f04481b3-1f7d-4f94-9a44-58ff27153af9/input.mp4'
folder=ROOT/'diagnostics/visual-verification';folder.mkdir(exist_ok=True)
reader=cv2.VideoCapture(str(source));fps=reader.get(cv2.CAP_PROP_FPS);w=int(reader.get(cv2.CAP_PROP_FRAME_WIDTH));h=int(reader.get(cv2.CAP_PROP_FRAME_HEIGHT))
prefix=folder/'first-eight-seconds.mp4';writer=cv2.VideoWriter(str(prefix),cv2.VideoWriter_fourcc(*'mp4v'),fps,(w,h))
frames=0
while frames<int(8*fps):
    ok,frame=reader.read()
    if not ok:break
    writer.write(frame);frames+=1
reader.release();writer.release()
report={'source':str(source),'prefix_frames':frames,'source_fps':fps,'checks':{}}
with TestClient(app.app) as client:
    report['health']=client.get('/health').json()
    with prefix.open('rb') as file:fid=client.post('/upload',files={'file':('prefix.mp4',file,'video/mp4')}).json()['file_id']
    invalid=client.post(f'/process/{fid}',params={'visualization':json.dumps({'hand':'invalid'})})
    assert invalid.status_code==400;report['checks']['invalid_options_rejected']=True
    options={'boxes':True,'trail':True,'hud':True,'pose':True,'angles':True,'hand':'right'}
    response=client.post(f'/process/{fid}',params={'visualization':json.dumps(options)})
    assert response.status_code==200,response.text
    duplicate=client.post(f'/process/{fid}');assert duplicate.status_code==409
    report['checks']['duplicate_analysis_rejected']=True
    preview_seen=False;deadline=time.monotonic()+600
    while time.monotonic()<deadline:
        status=client.get(f'/status/{fid}').json()
        response=client.get(f'/preview/{fid}')
        if response.status_code==200 and not preview_seen:
            image=cv2.imdecode(__import__('numpy').frombuffer(response.content,dtype='uint8'),cv2.IMREAD_COLOR)
            assert image is not None
            (folder/'live-preview.jpg').write_bytes(response.content);preview_seen=True
        if status['status'] in ('completed','error'):break
        time.sleep(.3)
    assert status['status']=='completed',status
    assert (status['stats']['shots'],status['stats']['baskets'])==(1,0),status
    assert preview_seen;report['checks']['live_preview_jpeg']=True
    records=client.get(f'/records/{fid}');assert records.status_code==200
    data=records.json();assert len(data['shots'])==status['stats']['shots']
    for row in data['shots']:
        for key in ('elbow_angle','forearm_elevation_2d','initial_ball_angle_2d'):assert key in row
        assert row['result']!='確認進球'
    report['checks']['first_miss_not_scored']=True;report['checks']['records_download']=True
    output=app.Config.PROCESSED_DIR/f'{fid}_processed.mp4'
    cap=cv2.VideoCapture(str(output));out_frames=int(cap.get(cv2.CAP_PROP_FRAME_COUNT));out_fps=cap.get(cv2.CAP_PROP_FPS);codec=int(cap.get(cv2.CAP_PROP_FOURCC));fourcc=''.join(chr((codec>>(8*i))&255) for i in range(4))
    assert abs(out_fps-fps)<.01 and out_frames==frames+round(fps*5),(out_fps,out_frames)
    assert fourcc in ('avc1','h264'),fourcc
    cap.release();report['checks']['h264_and_source_playback_speed']=True
    report.update(status=status,output=str(output),output_frames=out_frames,output_fps=out_fps,codec=fourcc)
    # Also exercise independent display switches without needing Pose.
    with prefix.open('rb') as file:fid2=client.post('/upload',files={'file':('switches.mp4',file,'video/mp4')}).json()['file_id']
    disabled={'debug':False,'boxes':False,'trail':False,'hud':False,'pose':False,'angles':False,'hand':'left'}
    assert client.post(f'/process/{fid2}',params={'visualization':json.dumps(disabled)}).status_code==200
    assert client.post(f'/stop/{fid2}').status_code==200
    deadline=time.monotonic()+120
    while time.monotonic()<deadline:
        stopped=client.get(f'/status/{fid2}').json()
        if stopped['status'] in ('stopped','error'):break
        time.sleep(.3)
    assert stopped['status']=='stopped',stopped
    assert client.get(f'/records/{fid2}').json()['visualization']==disabled
    report['checks']['switches_left_hand_and_stop']=True
(ROOT/'verification-visualization.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(report,ensure_ascii=False,indent=2))
