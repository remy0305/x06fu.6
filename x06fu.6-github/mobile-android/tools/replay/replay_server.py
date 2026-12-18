"""Frame/detection server for ReplayStrict.java (1.9 two-stage replay).

Usage: replay_server.py <video> <trackingLongSide> <cameraLongSide> <model.onnx>

Mirrors the phone: each video frame is resized to the camera analysis size (cameraLongSide,
e.g. 1280 = high-res original) and to the tracking size (trackingLongSide, 640).
Request lines on stdin:  "<t> <src> <left> <top> <right> <bottom>"
  src 0 = crop of the tracking frame, src 1 = crop of the high-res frame.
Several requests may share the same t (same video frame). Reply per request: int ok, then the
raw YOLO output (9 x N float32 little endian) for the crop letterboxed to 416 x 416, gray 114.
"""
import sys, struct
import cv2
import numpy as np
import onnxruntime as ort

video, track_long, cam_long, model = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
opts = ort.SessionOptions(); opts.intra_op_num_threads = 2
sess = ort.InferenceSession(model, opts, providers=['CPUExecutionProvider'])
name = sess.get_inputs()[0].name
SIZE = 416

cap = cv2.VideoCapture(video)
vfps = cap.get(cv2.CAP_PROP_FPS) or 30.0
count = cap.get(cv2.CAP_PROP_FRAME_COUNT)
ok, frame = cap.read()
if not ok:
    sys.exit('cannot read ' + video)
h0, w0 = frame.shape[:2]
def size(long_side):
    s = long_side / max(w0, h0)
    return max(1, round(w0 * s)), max(1, round(h0 * s))
TW, TH = size(track_long)
HW, HH = size(cam_long) if cam_long > track_long else (TW, TH)
duration = count / vfps if count > 0 else 0
out = sys.stdout.buffer
out.write(struct.pack('>iiiid', TW, TH, HW, HH, duration)); out.flush()

def prepare(f):
    hi = cv2.resize(f, (HW, HH), interpolation=cv2.INTER_AREA)
    tr = cv2.resize(hi, (TW, TH), interpolation=cv2.INTER_AREA) if (HW, HH) != (TW, TH) else hi
    return tr, hi

index = 0
tracking, hires = prepare(frame)

def detect(img):
    h, w = img.shape[:2]
    scale = min(SIZE / w, SIZE / h)
    nw, nh = round(w * scale), round(h * scale)
    left, top = (SIZE - nw) // 2, (SIZE - nh) // 2
    canvas = np.full((SIZE, SIZE, 3), 114, np.uint8)
    canvas[top:top + nh, left:left + nw] = cv2.resize(img, (nw, nh), interpolation=cv2.INTER_LINEAR)
    x = cv2.cvtColor(canvas, cv2.COLOR_BGR2RGB).astype(np.float32).transpose(2, 0, 1)[None] / 255.0
    y = sess.run(None, {name: x})[0][0]
    return np.ascontiguousarray(y, dtype='<f4').tobytes(), y.shape[1]

for line in sys.stdin:
    line = line.strip()
    if line == 'END':
        break
    t, src, l, tp, r, b = line.split()
    t = float(t); src = int(src); l, tp, r, b = int(l), int(tp), int(r), int(b)
    want = int(t * vfps + 1e-6)
    eof = False
    while index < want:
        if index + 1 < want:
            if not cap.grab():
                eof = True; break
        else:
            ok, frame = cap.read()
            if not ok:
                eof = True; break
            tracking, hires = prepare(frame)
        index += 1
    if eof:
        out.write(struct.pack('>i', 0)); out.flush(); break
    img = hires if src == 1 else tracking
    data, n = detect(img[tp:b, l:r])
    out.write(struct.pack('>ii', 1, n)); out.write(data); out.flush()
