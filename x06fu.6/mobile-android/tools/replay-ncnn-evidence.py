"""Replay saved device detections (not model inference) to inspect scoring and tracking."""
import argparse, pathlib, subprocess, tempfile, json
parser=argparse.ArgumentParser()
parser.add_argument('logs',nargs='+')
parser.add_argument('--all-frames',action='store_true')
args=parser.parse_args()
root=pathlib.Path(__file__).resolve().parents[1]
runner='''import com.swishai.mobile.*;import java.nio.file.*;import java.util.*;
public class ReplayEvidence {public static void main(String[] args)throws Exception {
AnalysisEngine e=new AnalysisEngine();String prior="";
for(String line:Files.readAllLines(Path.of(args[0]))){String[] p=line.split("\\t",-1);
List<AnalysisEngine.Detection> ds=new ArrayList<>();if(!p[2].isEmpty())for(String box:p[2].split(";")){String[] b=box.split(",");ds.add(new AnalysisEngine.Detection(Integer.parseInt(b[0]),Float.parseFloat(b[1]),Float.parseFloat(b[2]),Float.parseFloat(b[3]),Float.parseFloat(b[4]),Float.parseFloat(b[5])));}
double t=Double.parseDouble(p[0]);e.update(ds,null,t,640,360,Boolean.parseBoolean(p[1])||e.recentHoop(t)==null);
String state=e.shots.size()+":"+e.made+":"+e.debug.state+":"+e.debug.reason+":"+e.arcReason;
if(!state.equals(prior)||args.length>1)System.out.println(t+" "+state+" tracked="+e.trackedBall+" ball="+e.debug.ball+" above="+e.debug.above);prior=state;}
for(AnalysisEngine.Shot s:e.shots)System.out.println("SHOT "+s.id+" at="+s.time+" source="+s.source+" outcome="+s.outcome);
System.out.println("TOTAL "+e.shots.size()+"/"+e.made);}}
'''
with tempfile.TemporaryDirectory(prefix='swish-ncnn-evidence-') as directory:
    folder=pathlib.Path(directory)
    (folder/'ReplayEvidence.java').write_text(runner,encoding='utf-8')
    sources=root/'app/src/main/java/com/swishai/mobile'
    subprocess.run([str(root/'.tools/jdk/bin/javac.exe'),'-encoding','UTF-8','-d',str(folder),str(folder/'ReplayEvidence.java'),
        *[str(sources/name) for name in ['AnalysisEngine.java','ShotDebug.java','BallArc.java','DescendingShot.java','YoloDecoder.java']]],check=True)
    for name in args.logs:
        rows=[json.loads(line) for line in pathlib.Path(name).read_text(encoding='utf-8-sig').splitlines()]
        (folder/'frames.tsv').write_text('\n'.join(f"{r['time']}\t{str(not r['focus']).lower()}\t"+';'.join(','.join(map(str,b)) for b in r['detections']) for r in rows),encoding='utf-8')
        result=subprocess.run([str(root/'.tools/jdk/bin/java.exe'),'-Dfile.encoding=UTF-8','-cp',str(folder),'ReplayEvidence',str(folder/'frames.tsv'),*(['all'] if args.all_frames else [])],check=True,capture_output=True,encoding='utf-8')
        print(name,flush=True);print(result.stdout,flush=True)
