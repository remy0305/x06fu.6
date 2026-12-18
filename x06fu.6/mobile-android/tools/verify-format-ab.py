"""Validate FP32 TFLite output layout/scale against unchanged production ONNX."""
import pathlib,json,cv2,numpy as np,onnxruntime as ort
from ai_edge_litert.interpreter import Interpreter
root=pathlib.Path(__file__).resolve().parents[1]
folder=root/'verification-a54/model-format-ab'
session=ort.InferenceSession(str(root/'app/src/main/assets/basketball.onnx'),providers=['CPUExecutionProvider'])
interpreter=Interpreter(model_path=str(folder/'models/basketball-fp32.tflite'),num_threads=4)
interpreter.allocate_tensors();inp=interpreter.get_input_details()[0];out=interpreter.get_output_details()[0]
rows=[]
for index in [0,40,80,120,160,200,240,280,320,360,400,440,480,502]:
    image=cv2.imread(str(root/f'app/src/androidTest/assets/format-ab/{index:05}.jpg'))
    h,w=image.shape[:2];s=min(416/w,416/h);nw,nh=round(w*s),round(h*s)
    padded=np.full((416,416,3),114,dtype=np.uint8);x,y=(416-nw)//2,(416-nh)//2
    padded[y:y+nh,x:x+nw]=cv2.resize(image,(nw,nh))
    rgb=padded[:,:,::-1].astype(np.float32)/255
    expected=session.run(None,{session.get_inputs()[0].name:rgb.transpose(2,0,1)[None].copy()})[0][0]
    interpreter.set_tensor(inp['index'],rgb[None].copy());interpreter.invoke();actual=interpreter.get_tensor(out['index'])[0]
    if actual.shape[0]!=9:actual=actual.T
    # Current saved_model export preserves pixel coordinates when nms=False.
    rows.append({'frame':index,'class_max_abs_error':float(np.max(np.abs(expected[4:]-actual[4:]))),'box_max_abs_error_pixels':float(np.max(np.abs(expected[:4]-actual[:4])))})
assert max(r['class_max_abs_error'] for r in rows)<.001,rows
assert max(r['box_max_abs_error_pixels'] for r in rows)<.1,rows
report={'input_shape':inp['shape'].tolist(),'output_shape':out['shape'].tolist(),'coordinate_scale':1,'frames':rows,'status':'passed'}
(folder/'desktop-tflite-parity.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps(report,indent=2))
