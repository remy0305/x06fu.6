"""Copy evidence from A54 without deleting app files or changing settings."""
import pathlib,subprocess,argparse
root=pathlib.Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser();parser.add_argument('--output',default='verification-a54/short-flight-fix-1.3.11');args=parser.parse_args()
folder=root/args.output;folder.mkdir(parents=True,exist_ok=True)
adb=str(root/'.tools/sdk/platform-tools/adb.exe')
files=['reference-ncnn-short-flight-replay.json','live-rate-ncnn-short-flight-replay.json',
       'camera-ncnn-results.jsonl','camera-ncnn-preview.jpg','camera-diagnostics.log',
       'shot-trace.jsonl','shot-trace.previous.jsonl','live-rate-samples.txt']
files += [f'{prefix}{number}-ncnn-replay.jsonl' for prefix in ['reference-','live-rate-'] for number in ['00','05','06']]
files += ['live-rate-9fps-ncnn-short-flight-replay.json']+[f'live-rate-{number}-9fps-ncnn-replay.jsonl' for number in ['00','05','06']]
for name in files:
    result=subprocess.run([adb,'-s','R5CX23H20SR','exec-out','run-as','com.swishai.mobile','cat','files/'+name],capture_output=True)
    if result.returncode==0 and result.stdout and not result.stdout.startswith(b'cat:'):
        if name.endswith('.jpg') and not result.stdout.startswith(b'\xff\xd8'):continue
        (folder/name).write_bytes(result.stdout);print('Saved',name,flush=True)
result=subprocess.run([adb,'-s','R5CX23H20SR','logcat','-d','-s','SwishAI','SwishAI-CameraTest','AndroidRuntime'],capture_output=True)
(folder/'device-logcat.txt').write_bytes(result.stdout)
