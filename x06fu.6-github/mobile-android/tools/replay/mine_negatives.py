"""收集「紅框被當成球」的負樣本（hard negatives），準備重新訓練。

用法（Windows，在 tools\\replay 資料夾）：
    .venv\\Scripts\\python.exe mine_negatives.py <影片或資料夾> <輸出資料夾> [--mask x1,y1,x2,y2;...] [--every 0.5]

做法：
  1. 用目前的模型（app/src/main/assets/basketball.onnx）逐格偵測（每 --every 秒一張）。
  2. 找出「假球」：落在 --mask 遮罩內的球，或同一位置連續 ≥ 6 次、跨 ≥ 1 秒幾乎不動的球（與 App 的靜止過濾相同規則）。
  3. 有假球的畫面存成 images/xxx.jpg，並寫出 labels/xxx.txt（YOLO 格式）：
       - 其他物件（球員、籃框、真的球）用目前模型的結果「預先標好」，信心 ≥ 0.4 才寫
       - 假球那一框「不寫」→ 訓練時模型會學到那裡不是球
     另存 review/xxx.jpg：綠框 = 保留的標註，紅框 = 被當成負樣本移除的假球，方便人工檢查。
  4. 一定要人工檢查 review/（或把 images+labels 匯入 Roboflow / CVAT / labelImg 修正）：
     預標可能漏標球員或籃框，漏標的物件會變成錯誤的負樣本，讓模型變差。
類別編號沿用訓練資料：0 籃球、1 框內球、2 球員、3 籃框、4 投籃者。
"""
import argparse, os, sys, glob
import cv2
import numpy as np
import onnxruntime as ort

here = os.path.dirname(os.path.abspath(__file__))
model_path = os.path.join(here, '..', '..', 'app', 'src', 'main', 'assets', 'basketball.onnx')
ap = argparse.ArgumentParser()
ap.add_argument('source'); ap.add_argument('out')
ap.add_argument('--mask', default='', help='畫面比例 x1,y1,x2,y2，多塊用分號')
ap.add_argument('--every', type=float, default=0.5, help='每幾秒取一張')
ap.add_argument('--size', type=int, default=640, help='模型輸入大小')
ap.add_argument('--static-frames', type=int, default=6)
ap.add_argument('--static-seconds', type=float, default=1.0)
args = ap.parse_args()

masks = []
for part in filter(None, args.mask.split(';')):
    x1, y1, x2, y2 = map(float, part.split(','))
    masks.append((min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2)))

sess = ort.InferenceSession(model_path, providers=['CPUExecutionProvider'])
name = sess.get_inputs()[0].name

def detect(img, size):
    h, w = img.shape[:2]; s = min(size / w, size / h)
    nw, nh = round(w * s), round(h * s); left, top = (size - nw) // 2, (size - nh) // 2
    canvas = np.full((size, size, 3), 114, np.uint8)
    canvas[top:top + nh, left:left + nw] = cv2.resize(img, (nw, nh))
    x = cv2.cvtColor(canvas, cv2.COLOR_BGR2RGB).astype(np.float32).transpose(2, 0, 1)[None] / 255
    y = sess.run(None, {name: x})[0][0]
    cls = y[4:].argmax(0); conf = y[4:].max(0); keep = conf >= 0.05
    out = []
    for (cx, cy, bw, bh), c, p in zip(y[:4, keep].T, cls[keep], conf[keep]):
        x1, y1 = (cx - bw / 2 - left) / s, (cy - bh / 2 - top) / s
        x2, y2 = (cx + bw / 2 - left) / s, (cy + bh / 2 - top) / s
        out.append([int(c), float(p), max(0, x1), max(0, y1), min(w, x2), min(h, y2)])
    out.sort(key=lambda d: -d[1]); kept = []
    for d in out:  # 同類別 NMS
        if all(k[0] != d[0] or iou(k, d) < 0.6 for k in kept): kept.append(d)
    return kept

def iou(a, b):
    ix = max(0, min(a[4], b[4]) - max(a[2], b[2])); iy = max(0, min(a[5], b[5]) - max(a[3], b[3]))
    inter = ix * iy; return inter / max(1e-6, (a[4] - a[2]) * (a[5] - a[3]) + (b[4] - b[2]) * (b[5] - b[3]) - inter)

videos = sorted(glob.glob(os.path.join(args.source, '*.mp4'))) if os.path.isdir(args.source) else [args.source]
for sub in ('images', 'labels', 'review'):
    os.makedirs(os.path.join(args.out, sub), exist_ok=True)
saved = 0
for video in videos:
    cap = cv2.VideoCapture(video); fps = cap.get(cv2.CAP_PROP_FPS) or 30
    step = max(1, round(fps * args.every)); spots = []; index = 0
    stem = os.path.splitext(os.path.basename(video))[0]
    while True:
        ok, frame = cap.read()
        if not ok: break
        if index % step: index += 1; continue
        t = index / fps; index += 1
        h, w = frame.shape[:2]
        dets = detect(frame, args.size); fake = []
        for d in dets:
            if d[0] != 0 or d[1] < 0.1: continue
            cx, cy = (d[2] + d[4]) / 2, (d[3] + d[5]) / 2; bw = max(d[4] - d[2], d[5] - d[3])
            if any(m[0] <= cx / w <= m[2] and m[1] <= cy / h <= m[3] for m in masks): fake.append(d); continue
            r = max(3 * w / 640, 0.3 * bw); spot = next((s for s in spots if np.hypot(cx - s['x'], cy - s['y']) <= r), None)
            if spot is None: spots.append({'x': cx, 'y': cy, 'first': t, 'last': t, 'hits': 1}); continue
            if t - spot['last'] > max(0.6, 2 * args.every): spot.update(first=t, hits=0)
            spot['hits'] += 1; spot['last'] = t
            if spot['hits'] >= args.static_frames and t - spot['first'] >= args.static_seconds: fake.append(d)
        if not fake: continue
        base = f'{stem}_{t:07.2f}'.replace(' ', '_')
        cv2.imwrite(os.path.join(args.out, 'images', base + '.jpg'), frame)
        review = frame.copy(); lines = []
        for d in dets:
            if d in fake:
                cv2.rectangle(review, (int(d[2]), int(d[3])), (int(d[4]), int(d[5])), (0, 0, 255), 3); continue
            if d[1] < 0.4: continue
            c, _, x1, y1, x2, y2 = d
            lines.append(f'{c} {(x1 + x2) / 2 / w:.6f} {(y1 + y2) / 2 / h:.6f} {(x2 - x1) / w:.6f} {(y2 - y1) / h:.6f}')
            cv2.rectangle(review, (int(x1), int(y1)), (int(x2), int(y2)), (0, 200, 0), 2)
            cv2.putText(review, str(c), (int(x1), int(y1) - 4), cv2.FONT_HERSHEY_SIMPLEX, 0.8, (0, 200, 0), 2)
        open(os.path.join(args.out, 'labels', base + '.txt'), 'w').write('\n'.join(lines) + ('\n' if lines else ''))
        cv2.imwrite(os.path.join(args.out, 'review', base + '.jpg'), review); saved += 1
    print(f'{os.path.basename(video)}: 累計 {saved} 張')
print(f'完成：{saved} 張負樣本候選在 {args.out}。請先人工檢查 review/ 再加入訓練資料。')
