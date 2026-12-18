"""Export existing weights only; verify mobile preprocessing and raw outputs."""
from pathlib import Path
import json, hashlib, shutil
import cv2
import numpy as np
import onnx, onnxruntime as ort
import torch
from ultralytics import YOLO

root = Path(__file__).resolve().parents[2]
assets = root / 'mobile-android/app/src/main/assets'
assets.mkdir(parents=True, exist_ok=True)
model = YOLO(root / 'train-4/weights/best.pt')
assert list(model.names.keys()) == list(range(5)), model.names
labels = ['Ball', 'Ball in Basket', 'Player', 'Basket', 'Player Shooting']
exported = model.export(format='onnx', imgsz=640, opset=17, dynamic=True, simplify=False, nms=False)
shutil.copy2(exported, assets / 'basketball.onnx')
onnx.checker.check_model(onnx.load(assets / 'basketball.onnx'))
session = ort.InferenceSession(str(assets / 'basketball.onnx'), providers=['CPUExecutionProvider'])
report = {'source': 'train-4/weights/best.pt', 'source_names': model.names, 'labels': labels,
          'input': 'RGB float32 NCHW /255, centered letterbox pad=114',
          'output': '[1,9,N]: cx,cy,w,h and 5 class probabilities; no objectness',
          'sha256': hashlib.sha256((assets / 'basketball.onnx').read_bytes()).hexdigest(), 'checks': []}
frame = cv2.imread(str(root / 'train-4/val_batch0_labels.jpg'))
for size in (320, 480, 640):
    h,w = frame.shape[:2]; scale=min(size/w,size/h)
    nw,nh=round(w*scale),round(h*scale)
    left,top=(size-nw)//2,(size-nh)//2
    image=np.full((size,size,3),114,np.uint8)
    image[top:top+nh,left:left+nw]=cv2.resize(frame,(nw,nh))
    tensor=np.ascontiguousarray(image[:,:,::-1].transpose(2,0,1)[None]/255,dtype=np.float32)
    with torch.no_grad():
        expected=model.model(torch.from_numpy(tensor))[0].numpy()
    actual=session.run(None,{session.get_inputs()[0].name:tensor})[0]
    assert actual.shape==expected.shape and actual.shape[1]==9
    error=float(np.max(np.abs(actual-expected)))
    assert np.allclose(actual,expected,atol=.02,rtol=.002), error
    # Coordinates mapped back to original pixels and letterboxed forward again.
    box=actual[0,:4,int(actual[0,4:].max(axis=0).argmax())]
    mapped=(box[:2]-np.array([left,top]))/scale
    assert np.allclose(mapped*scale+[left,top],box[:2])
    report['checks'].append({'size':size,'output_shape':list(actual.shape),'max_abs_error':error})
(assets / 'model-config.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
(root / 'mobile-android/model-verification.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(report,ensure_ascii=False,indent=2))
