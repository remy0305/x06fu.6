"""Frame/detection server for Replay.java.

Mirrors the phone input: the video frame is scaled so its long side is `longSide`
(the phone analyses ~640x480 camera frames), the requested crop is cut, then
letterboxed to 416x416 with gray 114 and bilinear scaling, RGB/255, NCHW.
Returns the raw YOLO output (9 x 3549 float32, little endian).
"""
import sys, struct
import cv2
import numpy as np
import onnxruntime as ort
import mediapipe as mp
pose_model = mp.solutions.pose.Pose(static_image_mode=False, model_complexity=0, min_detection_confidence=0.5, min_tracking_confidence=0.5)

MODEL = sys.argv[3] if len(sys.argv) > 3 else None
video, long_side = sys.argv[1], int(sys.argv[2])
model = MODEL or __import__('os').path.join(__import__('os').path.dirname(__file__), 'basketball.onnx')
opts = ort.SessionOptions(); opts.intra_op_num_threads = 4
sess = ort.InferenceSession(model, opts, providers=['CPUExecutionProvider'])
name = sess.get_inputs()[0].name

cap = cv2.VideoCapture(video)
vfps = cap.get(cv2.CAP_PROP_FPS) or 30.0
count = cap.get(cv2.CAP_PROP_FRAME_COUNT)
ok, frame = cap.read()
if not ok:
    sys.exit("cannot read " + video)
h0, w0 = frame.shape[:2]
s = long_side / max(w0, h0)
W, H = max(1, round(w0 * s)), max(1, round(h0 * s))
duration = count / vfps if count > 0 else 0
out = sys.stdout.buffer
out.write(struct.pack('>iid', W, H, duration)); out.flush()
index = 0
current = cv2.resize(frame, (W, H), interpolation=cv2.INTER_AREA)
SIZE = 416

def detect(img):
    h, w = img.shape[:2]
    scale = min(SIZE / w, SIZE / h)
    nw, nh = round(w * scale), round(h * scale)
    left, top = (SIZE - nw) // 2, (SIZE - nh) // 2
    canvas = np.full((SIZE, SIZE, 3), 114, np.uint8)
    canvas[top:top + nh, left:left + nw] = cv2.resize(img, (nw, nh), interpolation=cv2.INTER_LINEAR)
    x = cv2.cvtColor(canvas, cv2.COLOR_BGR2RGB).astype(np.float32).transpose(2, 0, 1)[None] / 255.0
    y = sess.run(None, {name: x})[0][0]
    assert y.shape == (9, 3549), y.shape
    return np.ascontiguousarray(y, dtype='<f4').tobytes()

for line in sys.stdin:
    line = line.strip()
    if line == 'END':
        break
    t, l, tp, r, b = line.split()
    t = float(t); l, tp, r, b = int(l), int(tp), int(r), int(b)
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
            current = cv2.resize(frame, (W, H), interpolation=cv2.INTER_AREA)
        index += 1
    if eof:
        out.write(struct.pack('>i', 0)); out.flush(); break
    crop = current[tp:b, l:r]
    out.write(struct.pack('>i', 1)); out.write(detect(crop))
    res = pose_model.process(cv2.cvtColor(current, cv2.COLOR_BGR2RGB))
    if res.pose_landmarks:
        out.write(struct.pack('>i', 33))
        for lm in res.pose_landmarks.landmark:
            out.write(struct.pack('>fff', lm.x * W, lm.y * H, min(lm.visibility, 1.0)))
    else:
        out.write(struct.pack('>i', 0))
    out.flush()
