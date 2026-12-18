"""在影片的一張畫面上用滑鼠框出遮罩，印出 detection.properties 要填的 ballMaskRects。

用法（Windows，在 tools\\replay 資料夾）：
    .venv\\Scripts\\python.exe pick_mask.py "影片.mp4" [秒數]
操作：拖曳框出籃板紅框（框大一點點，包含紅框四邊即可，不要蓋到籃框本身），按 Enter 確認；
      可以連續框多塊，全部框完按 Esc。
注意：遮罩是「畫面比例」座標，手機或腳架移動、換拍攝位置後要重新框。
"""
import sys
import cv2

video = sys.argv[1]
second = float(sys.argv[2]) if len(sys.argv) > 2 else 1.0
cap = cv2.VideoCapture(video)
cap.set(cv2.CAP_PROP_POS_MSEC, second * 1000)
ok, frame = cap.read()
if not ok:
    sys.exit('讀不到影片畫面：' + video)
h, w = frame.shape[:2]
scale = min(1.0, 1400 / max(w, h))
shown = cv2.resize(frame, (round(w * scale), round(h * scale)))
rects = cv2.selectROIs('框出要忽略「球」偵測的區域（Enter 確認一塊，Esc 結束）', shown, showCrosshair=False)
cv2.destroyAllWindows()
parts = []
for x, y, rw, rh in rects:
    if rw <= 0 or rh <= 0:
        continue
    x1, y1 = x / scale / w, y / scale / h
    x2, y2 = (x + rw) / scale / w, (y + rh) / scale / h
    parts.append(f'{x1:.4f},{y1:.4f},{x2:.4f},{y2:.4f}')
if not parts:
    sys.exit('沒有框選任何區域')
print('\n把下面這一行加到 detection.properties：\n')
print('ballMaskRects=' + ';'.join(parts))
