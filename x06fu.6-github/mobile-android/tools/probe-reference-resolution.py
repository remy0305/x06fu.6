import argparse
import importlib.util
import pathlib
import cv2
import onnxruntime as ort

parser = argparse.ArgumentParser()
parser.add_argument('video')
args = parser.parse_args()
root = pathlib.Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('audit', root / 'tools/audit-reference-videos.py')
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)
options = ort.SessionOptions()
options.intra_op_num_threads = 4
session = ort.InferenceSession(str(root / 'app/src/main/assets/basketball.onnx'), options, providers=['CPUExecutionProvider'])
cap = cv2.VideoCapture(args.video)
for seconds in (0, 5, 10, 20, 30):
    cap.set(cv2.CAP_PROP_POS_MSEC, seconds * 1000)
    ok, frame = cap.read()
    if not ok:
        continue
    for size in (416, 640, 960):
        boxes = audit.infer(session, frame, size)
        hoops = [round(b[1], 3) for b in boxes if b[0] == 3]
        print(f't={seconds} size={size} hoop={hoops}', flush=True)
    height, width = frame.shape[:2]
    for x in (0, width // 4, width // 2):
        crop = frame[:height // 2, x:x + width // 2]
        hoops = [round(b[1], 3) for b in audit.infer(session, crop, 416) if b[0] == 3]
        print(f't={seconds} crop_x={x} hoop={hoops}', flush=True)
cap.release()
