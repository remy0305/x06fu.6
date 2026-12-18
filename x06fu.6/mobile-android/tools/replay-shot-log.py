"""Replay numeric YOLO evidence through the current Java engine; no accuracy labels implied."""
import argparse
import json
import pathlib
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument("log")
parser.add_argument("--session")
parser.add_argument("--sample-fps",type=float)
parser.add_argument("--arc-details",action="store_true")
parser.add_argument("--source-dir")
parser.add_argument("--respect-focus",action="store_true")
args = parser.parse_args()
root = pathlib.Path(__file__).resolve().parent.parent
java = root / ".tools/jdk/bin"
rows = [json.loads(line) for line in pathlib.Path(args.log).open(encoding="utf-8-sig")]
if args.session:
    rows = [row for row in rows if row["session"] == args.session]
if args.sample_fps:
    if args.sample_fps <= 0:
        parser.error("sample FPS must be positive")
    selected, next_times = [], {}
    for row in rows:
        key = (row["session"],row["analysis_token"],row["camera_binding"])
        due = next_times.get(key,row["source_seconds"])
        if row["source_seconds"] + .0001 >= due:
            selected.append(row)
            next_times[key] = due + 1 / args.sample_fps
    rows = selected
runner = '''import com.swishai.mobile.*;import java.nio.file.*;import java.util.*;
public class Replay {public static void main(String[] args)throws Exception {
AnalysisEngine e=new AnalysisEngine();String group="",prev="";int totalShots=0,totalMade=0;
for(String line:Files.readAllLines(Path.of(args[0]))){String[] p=line.split("\\t",-1);
if(!group.equals(p[0])){if(!group.isEmpty()){System.out.println("GROUP "+group+" shots="+e.shots.size()+" made="+e.made);totalShots+=e.shots.size();totalMade+=e.made;}e.reset();group=p[0];prev="";}
List<AnalysisEngine.Detection> ds=new ArrayList<>();if(!p[4].isEmpty())for(String box:p[4].split(";")){String[] b=box.split(",");ds.add(new AnalysisEngine.Detection(Integer.parseInt(b[0]),Float.parseFloat(b[1]),Float.parseFloat(b[2]),Float.parseFloat(b[3]),Float.parseFloat(b[4]),Float.parseFloat(b[5])));}
e.update(ds,null,Double.parseDouble(p[1]),Integer.parseInt(p[2]),Integer.parseInt(p[3]));
String s=e.shots.size()+":"+e.made+":"+e.debug.state+":"+e.debug.reason;if(!s.equals(prev)){System.out.println(p[1]+" "+s);prev=s;}}
System.out.println("GROUP "+group+" shots="+e.shots.size()+" made="+e.made);System.out.println("TOTAL shots="+(totalShots+e.shots.size())+" made="+(totalMade+e.made));}}
'''
if args.arc_details:
    runner=runner.replace('e.debug.reason;if', 'e.debug.reason+":"+e.arcReason;if')
if args.respect_focus:
    runner=runner.replace('Integer.parseInt(p[3]));','Integer.parseInt(p[3]),Boolean.parseBoolean(p[5]));')
with tempfile.TemporaryDirectory(prefix="swish-replay-") as directory:
    folder = pathlib.Path(directory)
    (folder / "Replay.java").write_text(runner, encoding="utf-8")
    with (folder / "frames.tsv").open("w", encoding="utf-8") as target:
        for row in rows:
            group = f"{row['session']}/{row['analysis_token']}/{row['camera_binding']}"
            boxes = ";".join(",".join(map(str, box)) for box in row["detections"])
            full=row.get('inference_mode','FULL')=='FULL' and row.get('region','FULL')=='FULL'
            target.write(f"{group}\t{row['source_seconds']}\t{row['width']}\t{row['height']}\t{boxes}\t{str(full).lower()}\n")
    sources = root / "app/src/main/java/com/swishai/mobile"
    subprocess.run([str(java / "javac.exe"), "-encoding", "UTF-8", "-d", str(folder), str(folder / "Replay.java"),
                    *[str(pathlib.Path(args.source_dir)/name if args.source_dir and (pathlib.Path(args.source_dir)/name).exists() else sources/name) for name in ("AnalysisEngine.java", "ShotDebug.java", "BallArc.java", "DescendingShot.java", "YoloDecoder.java", "HandRelease.java")]], check=True)
    result = subprocess.run([str(java / "java.exe"), "-Dfile.encoding=UTF-8", "-cp", str(folder), "Replay", str(folder / "frames.tsv")],
                            check=True, capture_output=True, encoding="utf-8")
    print(result.stdout)
