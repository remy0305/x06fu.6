"""Coordinate the visible test fixture and Android instrumentation via files/ADB."""
import subprocess,pathlib,time,json,sys
root=pathlib.Path(__file__).resolve().parents[1];folder=root/'verification-a54/camerax-ncnn'
adb=str(root/'.tools/sdk/platform-tools/adb.exe');serial='R5CX23H20SR'
def run(*args,check=True):return subprocess.run([adb,'-s',serial,*args],capture_output=True,text=True,encoding='utf-8',errors='replace',check=check)
run('shell','run-as','com.swishai.mobile','rm','-f','files/camera-player-ready.json','files/camera-player-ack.json')
log=(folder/'optical-instrumentation.log').open('w',encoding='utf-8')
process=subprocess.Popen([adb,'-s',serial,'shell','am','instrument','-w','-e','class','com.swishai.mobile.LiveCameraNcnnTest#threePhysicalCameraTrialsOfFiveShotsTwoMade','-e','optical_trials','3','com.swishai.mobile.test/androidx.test.runner.AndroidJUnitRunner'],stdout=log,stderr=subprocess.STDOUT)
acknowledged=set();deadline=time.monotonic()+240
while process.poll() is None and time.monotonic()<deadline:
    result=run('shell','run-as','com.swishai.mobile','cat','files/camera-player-ready.json',check=False)
    try:data=json.loads(result.stdout)
    except ValueError:time.sleep(.2);continue
    trial=data.get('trial')
    if trial and trial not in acknowledged:
        # 500ms scheduled lead covers ADB ack; frames come solely through CameraX.
        start=time.time()+.5
        temporary=folder/'player-command.tmp';temporary.write_text(json.dumps({'trial':trial,'action':'play','start_at':start}),encoding='utf-8');temporary.replace(folder/'player-command.json')
        ack=folder/'player-ack.json';ack.write_text(json.dumps({'trial':trial,'start_wall':start}),encoding='utf-8')
        run('push',str(ack),'/data/local/tmp/camera-player-ack.json')
        run('shell','run-as','com.swishai.mobile','cp','/data/local/tmp/camera-player-ack.json','files/camera-player-ack.json')
        acknowledged.add(trial);print(f'CameraX optical trial {trial} playing at {start}',flush=True)
    time.sleep(.2)
if process.poll() is None:process.terminate();raise TimeoutError('Optical camera tests exceeded 240 seconds')
log.close();text=(folder/'optical-instrumentation.log').read_text(encoding='utf-8');print(text)
assert 'OK (1 test)' in text,text
