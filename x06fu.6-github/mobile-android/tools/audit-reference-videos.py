"""Offline numeric model evidence matching Android letterbox/decoder; never labels shots automatically."""
import argparse
import json
import pathlib
import time
import cv2
import numpy as np
import onnxruntime as ort

def infer(session, image, size):
    h, w = image.shape[:2]
    scale = min(size / w, size / h)
    nw, nh = int(w * scale + .5), int(h * scale + .5)
    left, top = (size - nw) // 2, (size - nh) // 2
    padded = np.full((size, size, 3), 114, np.uint8)
    padded[top:top + nh, left:left + nw] = cv2.resize(image, (nw, nh), interpolation=cv2.INTER_LINEAR)
    tensor = np.ascontiguousarray(padded[:, :, ::-1].transpose(2, 0, 1)[None], dtype=np.float32) / 255
    output = session.run(None, {session.get_inputs()[0].name: tensor})[0][0]
    classes = output[4:].argmax(axis=0)
    scores = output[4:].max(axis=0)
    selected = np.flatnonzero(scores >= .05)
    boxes = []
    for i in selected[np.argsort(-scores[selected])]:
        cx, cy, bw, bh = output[:4, i]
        if not np.isfinite([cx, cy, bw, bh, scores[i]]).all() or bw <= 0 or bh <= 0:
            continue
        b = [int(classes[i]), float(scores[i]), float(np.clip((cx - bw / 2 - left) / scale, 0, w)),
             float(np.clip((cy - bh / 2 - top) / scale, 0, h)), float(np.clip((cx + bw / 2 - left) / scale, 0, w)),
             float(np.clip((cy + bh / 2 - top) / scale, 0, h))]
        duplicate = False
        for a in boxes:
            if a[0] != b[0]:
                continue
            overlap = max(0, min(a[4], b[4]) - max(a[2], b[2])) * max(0, min(a[5], b[5]) - max(a[3], b[3]))
            union = (a[4] - a[2]) * (a[5] - a[3]) + (b[4] - b[2]) * (b[5] - b[3]) - overlap
            if overlap / max(1, union) > .7:
                duplicate = True
                break
        if not duplicate:
            boxes.append(b)
        if len(boxes) >= 300:
            break
    return boxes

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("folder")
    parser.add_argument("--size", type=int, default=320)
    parser.add_argument("--fps", type=float, default=12)
    parser.add_argument("--indices", default="")
    parser.add_argument("--max-frame", type=int, default=640, help="Maximum decoded frame dimension before model preprocessing")
    parser.add_argument("--output-dir", default="")
    args = parser.parse_args()
    root = pathlib.Path(__file__).resolve().parent.parent
    output_dir = pathlib.Path(args.output_dir) if args.output_dir else root / "verification-a54/reference-videos"
    output_dir.mkdir(parents=True, exist_ok=True)
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(root / "app/src/main/assets/basketball.onnx"), options, providers=["CPUExecutionProvider"])
    indices = set(map(int, args.indices.split(","))) if args.indices else None
    for index, path in enumerate(sorted(pathlib.Path(args.folder).glob("*.mp4"))):
        if indices is not None and index not in indices:
            continue
        capture = cv2.VideoCapture(str(path))
        fps = capture.get(cv2.CAP_PROP_FPS)
        count = int(capture.get(cv2.CAP_PROP_FRAME_COUNT))
        if not capture.isOpened() or fps <= 0:
            raise RuntimeError(f"Cannot open {path}")
        next_sample, number, sampled, ball_frames, hoop_frames = 0., 0, 0, 0, 0
        destination = output_dir / f"video-{index:02}-size{args.size}-fps{args.fps:g}.jsonl"
        began = time.monotonic()
        with destination.open("w", encoding="utf-8") as target:
            while True:
                ok, frame = capture.read()
                if not ok:
                    break
                seconds = number / fps
                number += 1
                if seconds + .0001 < next_sample:
                    continue
                next_sample += 1 / args.fps
                h, w = frame.shape[:2]
                factor = min(1, args.max_frame / max(w, h))
                frame = cv2.resize(frame, (round(w * factor), round(h * factor)), interpolation=cv2.INTER_LINEAR)
                start = time.monotonic()
                detections = infer(session, frame, args.size)
                row = dict(session=f"reference-{index:02}", analysis_token=1, camera_binding=1,
                           source_seconds=seconds, width=frame.shape[1], height=frame.shape[0], detections=detections,
                           desktop_latency_ms=(time.monotonic() - start) * 1000, source_path=str(path), model_size=args.size)
                target.write(json.dumps(row) + "\n")
                sampled += 1
                ball_frames += any(d[0] == 0 and d[1] >= .15 for d in detections)
                hoop_frames += any(d[0] == 3 and d[1] >= .5 for d in detections)
                if sampled % round(args.fps * 2) == 1:
                    for cls, conf, x1, y1, x2, y2 in detections:
                        if cls not in (0, 1, 3) or conf < .15:
                            continue
                        color = (0, 255, 0) if cls == 0 else (0, 0, 255)
                        cv2.rectangle(frame, (round(x1), round(y1)), (round(x2), round(y2)), color, 1)
                        cv2.putText(frame, f"{cls} {conf:.2f}", (round(x1), max(12, round(y1))), cv2.FONT_HERSHEY_SIMPLEX, .4, color, 1)
                    cv2.imwrite(str(output_dir / f"video-{index:02}-size{args.size}-t{seconds:.1f}.jpg"), frame)
            if number < count - 3:
                raise RuntimeError(f"Premature video decode termination: {path}")
        capture.release()
        print(json.dumps(dict(index=index, name=path.name, sampled=sampled, ball_frames=ball_frames,
                              hoop_frames=hoop_frames, elapsed_seconds=time.monotonic()-began, log=str(destination)), ensure_ascii=True), flush=True)
