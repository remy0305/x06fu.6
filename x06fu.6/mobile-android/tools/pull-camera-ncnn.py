import pathlib,subprocess
root=pathlib.Path(__file__).resolve().parents[1];folder=root/'verification-a54/camerax-ncnn'
adb=str(root/'.tools/sdk/platform-tools/adb.exe')
for file in ['camera-ncnn-results.jsonl','camera-ncnn-preview.jpg','camera-optical-preview.jpg','shot-trace.jsonl','shot-trace.previous.jsonl','camera-diagnostics.log','live-rate-samples.txt']:
    result=subprocess.run([adb,'-s','R5CX23H20SR','exec-out','run-as','com.swishai.mobile','cat','files/'+file],capture_output=True)
    payload=result.stdout
    valid=result.returncode==0 and payload and not payload.startswith(b'cat:')
    if file.endswith('.jpg'):valid=valid and payload.startswith(b'\xff\xd8')
    if valid:(folder/file).write_bytes(payload);print('Saved',file)
    else:
        old=folder/file
        if old.exists() and old.stat().st_size<256:old.replace(folder/(file+'.unavailable.txt'))
result=subprocess.run([adb,'-s','R5CX23H20SR','logcat','-d','-s','SwishAI','SwishAI-CameraTest','AndroidRuntime'],capture_output=True)
(folder/'device-logcat.txt').write_bytes(result.stdout)
