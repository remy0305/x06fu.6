import pathlib,subprocess,tempfile,json,cv2,onnxruntime as ort,importlib.util,argparse
parser=argparse.ArgumentParser();parser.add_argument('--phase',type=float,default=0);parser.add_argument('--clips',default='投籃4(3-8),投籃5(2-4),two_score_three_miss');args=parser.parse_args()
suffix='' if args.phase==0 else f'-phase{args.phase}'
root=pathlib.Path(__file__).resolve().parents[1];out=root/'verification-a54/short-flight-fix-1.3.11'
spec=importlib.util.spec_from_file_location('audit',root/'tools/audit-reference-videos.py');mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod)
java=root/'.tools/jdk/bin';src=root/'app/src/main/java/com/swishai/mobile'
runner='''import com.swishai.mobile.*;import java.util.*;import java.io.*;
public class FocusLoop{public static void main(String[] args)throws Exception{AnalysisEngine e=new AnalysisEngine();boolean fullView=true;Scanner s=new Scanner(System.in);while(s.hasNextLine()){String[] p=s.nextLine().split("\\t",-1);double t=Double.parseDouble(p[1]);int w=Integer.parseInt(p[2]),h=Integer.parseInt(p[3]);if(p[0].equals("R")){var r=HoopFocus.chooseLive(e.recentHoop(t),e.trail,t,w,h,Integer.parseInt(p[4]));fullView=r==null||e.recentHoop(t)==null;System.out.println(r==null?"FULL":r.left()+","+r.top()+","+r.right()+","+r.bottom());}else{List<AnalysisEngine.Detection> ds=new ArrayList<>();if(!p[4].isEmpty())for(String box:p[4].split(";")){String[] b=box.split(",");ds.add(new AnalysisEngine.Detection(Integer.parseInt(b[0]),Float.parseFloat(b[1]),Float.parseFloat(b[2]),Float.parseFloat(b[3]),Float.parseFloat(b[4]),Float.parseFloat(b[5])));}e.update(ds,null,t,w,h,fullView);System.out.println(e.shots.size()+"\\t"+e.made+"\\t"+e.arcReason+"\\t"+e.debug.reason);}System.out.flush();}}}'''
options=ort.SessionOptions();options.intra_op_num_threads=4;model=ort.InferenceSession(str(root/'app/src/main/assets/basketball.onnx'),options,providers=['CPUExecutionProvider'])
with tempfile.TemporaryDirectory() as temp:
    folder=pathlib.Path(temp);(folder/'FocusLoop.java').write_text(runner,encoding='utf-8')
    subprocess.run([str(java/'javac.exe'),'-encoding','UTF-8','-d',temp,str(folder/'FocusLoop.java')]+[str(src/(n+'.java')) for n in ['AnalysisEngine','ShotDebug','BallArc','DescendingShot','YoloDecoder','HoopFocus']],check=True)
    summary=[]
    for name in args.clips.split(','):
        process=subprocess.Popen([str(java/'java.exe'),'-Dfile.encoding=UTF-8','-cp',temp,'FocusLoop'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,encoding='utf-8')
        cap=cv2.VideoCapture(str(pathlib.Path(r'C:\Users\<user>\Desktop\textshot')/(name+'.mp4')));rate=cap.get(cv2.CAP_PROP_FPS);i=0;due=args.phase/7;processed=0;focus=0
        with (out/(name+'-focus7'+suffix+'.jsonl')).open('w',encoding='utf-8') as log:
            while True:
                ok,frame=cap.read()
                if not ok:break
                t=i/rate;i+=1
                if t+1e-6<due:continue
                due+=1/7;frame=cv2.resize(frame,(640,360))
                process.stdin.write(f'R\t{t}\t640\t360\t{processed}\n');process.stdin.flush();region=process.stdout.readline().strip()
                if region=='FULL':ds=mod.infer(model,frame,416)
                else:
                    x1,y1,x2,y2=map(int,region.split(','));ds=mod.infer(model,frame[y1:y2,x1:x2],416);focus+=1
                    ds=[[d[0],d[1],d[2]+x1,d[3]+y1,d[4]+x1,d[5]+y1] for d in ds]
                boxes=';'.join(','.join(map(str,d)) for d in ds)
                process.stdin.write(f'D\t{t}\t640\t360\t{boxes}\n');process.stdin.flush();result=process.stdout.readline().strip().split('\t');processed+=1
                log.write(json.dumps(dict(session=name,analysis_token=1,camera_binding=1,source_seconds=t,width=640,height=360,detections=ds,region=region,result=result),ensure_ascii=False)+'\n')
        cap.release();process.stdin.close();process.wait();summary.append(dict(name=name,shots=int(result[0]),made=int(result[1]),frames=processed,focus=focus));print(summary[-1],flush=True)
    (out/('focus-summary'+suffix+'.json')).write_text(json.dumps(summary,ensure_ascii=False,indent=2),encoding='utf-8')


