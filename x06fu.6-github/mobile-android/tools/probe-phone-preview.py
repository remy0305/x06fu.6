import importlib.util
import pathlib
import sys
import cv2
import onnxruntime as ort

root = pathlib.Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('audit', root / 'tools/audit-reference-videos.py')
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)
session = ort.InferenceSession(str(root / 'app/src/main/assets/basketball.onnx'), providers=['CPUExecutionProvider'])
frame = cv2.imread(sys.argv[1])
if frame is None:
    raise ValueError('Cannot read phone preview')
if '--camera-size' in sys.argv:
    frame = cv2.resize(frame, (640, 480), interpolation=cv2.INTER_AREA)
h, w = frame.shape[:2]
for name, crop in [('full',frame),('current_left',frame[:,:int(w*.65)]),('current_right',frame[:,int(w*.35):]),('upper_left',frame[:int(h*.65),:int(w*.65)]),('upper_right',frame[:int(h*.65),int(w*.35):]),('left',frame[:h//2,:w//2]),('center',frame[:h//2,w//4:3*w//4]),('right',frame[:h//2,w//2:])]:
    boxes = audit.infer(session, crop, 416)
    print(name, [(int(b[0]), round(b[1], 3), *[round(x, 1) for x in b[2:]]) for b in boxes if b[0] == 3], flush=True)
