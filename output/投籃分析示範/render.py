"""AI 籃球投籃分析系統 示範影片渲染（Python + OpenCV + cairo）。
輸入：src.mp4（投籃(2-4).mp4）、四球追蹤.json
輸出：silent.mp4（畫面），再由 ffmpeg 合併原始聲音。
"""
import json, math, subprocess, sys
import cv2, numpy as np, cairo

W, H, FPS = 1920, 1080, 30
TAIL = 4 * FPS                      # 結尾統計畫面 4 秒
J = json.load(open('四球追蹤.json', encoding='utf-8'))
SHOTS = J['shots']

# ---------- 版面 ----------
VX, VY, VW, VH = 32, 104, 1216, 684           # 左側影片（約 65%）
SC = VW / 1920
RX, RW = 1280, 608                             # 右側面板（約 35%）
STAT = (RX, 104, RW, 420)
CHART = (RX, 544, RW, 504)
TL = (VX, 812, VW, 96)                         # 時間軸
NOTE = (VX, 924, VW, 124)

BG = (0.035, 0.055, 0.105)
CARD = (0.067, 0.098, 0.169)
LINE = (0.16, 0.22, 0.33)
WHITE = (0.96, 0.97, 1.0)
DIM = (0.58, 0.64, 0.75)
YEL = (1.0, 0.84, 0.10)
GRN = (0.20, 0.86, 0.45)
RED = (1.0, 0.32, 0.32)
ORG = (1.0, 0.45, 0.15)
FONT = 'Noto Sans CJK TC'

# 籃板與籃框（在原始影像上手動量測的像素位置，只用於影像平面示意）
BOARD = [(352, 311), (580, 370), (577, 515), (350, 477)]
RIM = (480, 570, 476)                          # x1, x2, y
NET_BOTTOM = 545

def font(ctx, size, bold=False):
    ctx.select_font_face(FONT, cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD if bold else cairo.FONT_WEIGHT_NORMAL)
    ctx.set_font_size(size)

def text(ctx, s, x, y, size, color=WHITE, bold=False, align='l', alpha=1.0):
    font(ctx, size, bold)
    ext = ctx.text_extents(s)
    if align == 'c': x -= ext.x_advance / 2
    elif align == 'r': x -= ext.x_advance
    ctx.set_source_rgba(*color, alpha); ctx.move_to(x, y); ctx.show_text(s); ctx.new_path()
    return ext.x_advance

def rrect(ctx, x, y, w, h, r):
    ctx.new_sub_path()
    ctx.arc(x + w - r, y + r, r, -math.pi / 2, 0); ctx.arc(x + w - r, y + h - r, r, 0, math.pi / 2)
    ctx.arc(x + r, y + h - r, r, math.pi / 2, math.pi); ctx.arc(x + r, y + r, r, math.pi, 1.5 * math.pi)
    ctx.close_path()

def card(ctx, box, title, sub=None):
    x, y, w, h = box
    rrect(ctx, x, y, w, h, 14); ctx.set_source_rgb(*CARD); ctx.fill_preserve()
    ctx.set_source_rgb(*LINE); ctx.set_line_width(1.5); ctx.stroke()
    ctx.set_source_rgb(*YEL); ctx.rectangle(x + 24, y + 26, 5, 24); ctx.fill()
    text(ctx, title, x + 40, y + 47, 24, WHITE, True)
    if sub: text(ctx, sub, x + w - 24, y + 47, 16, DIM, align='r')

# ---------- 右下軌跡圖：影像平面座標 → 圖上座標 ----------
PX0, PY0, PW, PH = CHART[0] + 56, CHART[1] + 128, CHART[2] - 96, CHART[3] - 196
XR, YR = (300, 1200), (220, 820)
K = min(PW / (XR[1] - XR[0]), PH / (YR[1] - YR[0]))
OX = PX0 + (PW - K * (XR[1] - XR[0])) / 2
OY = PY0 + (PH - K * (YR[1] - YR[0])) / 2
def cp(x, y): return OX + (x - XR[0]) * K, OY + (y - YR[0]) * K
def vp(x, y): return VX + x * SC, VY + y * SC

# ---------- 時間資訊 ----------
NSRC = int(cv2.VideoCapture('src.mp4').get(cv2.CAP_PROP_FRAME_COUNT))
DUR = NSRC / FPS
def end_frame(s): return s['points'][-1]['f']
def result_frame(s): return round(s['near_rim_s'] * FPS)
def release_frame(s): return round(s['release_s'] * FPS)

def state_at(f):
    """回傳每球狀態：0 未出手、1 飛行中、2 已判定。"""
    out = []
    for s in SHOTS:
        if f < release_frame(s): out.append(0)
        elif f < result_frame(s): out.append(1)
        else: out.append(2)
    return out

def color_for(s, f):
    return YEL if f < result_frame(s) else (GRN if s['made'] else RED)

# ---------- 靜態底圖 ----------
def static_base():
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, W, H); ctx = cairo.Context(surf)
    g = cairo.LinearGradient(0, 0, 0, H); g.add_color_stop_rgb(0, 0.045, 0.07, 0.13); g.add_color_stop_rgb(1, *BG)
    ctx.set_source(g); ctx.paint()
    # 標題列
    ctx.set_source_rgb(*YEL); ctx.rectangle(VX, 30, 8, 44); ctx.fill()
    text(ctx, 'AI 籃球投籃分析系統', VX + 24, 66, 38, WHITE, True)
    text(ctx, 'AI Shot Tracking Demo', VX + 420, 66, 22, DIM)
    text(ctx, '投籃(2-4).mp4 ・ 固定機位 ・ 原始現場聲音', W - 32, 66, 20, DIM, align='r')
    ctx.set_source_rgb(*LINE); ctx.set_line_width(1); ctx.move_to(VX, 88); ctx.line_to(W - 32, 88); ctx.stroke()
    # 影片外框
    rrect(ctx, VX - 2, VY - 2, VW + 4, VH + 4, 6); ctx.set_source_rgb(*LINE); ctx.set_line_width(2); ctx.stroke()
    card(ctx, STAT, '即時投籃統計', 'LIVE STATS')
    card(ctx, CHART, '投籃軌跡圖', 'SHOT TRAJECTORY')
    # 軌跡圖：說明、格線、籃板與籃框
    x, y, w, h = CHART
    text(ctx, '影像平面軌跡（像素座標，未經 3D 校正）', x + 40, y + 82, 17, YEL)
    ctx.set_line_width(1)
    for gx in range(400, 1201, 200):
        a, b = cp(gx, YR[0]), cp(gx, YR[1]); ctx.set_source_rgba(*LINE, .8); ctx.move_to(a[0], a[1]); ctx.line_to(b[0], b[1]); ctx.stroke()
        text(ctx, str(gx), b[0], b[1] + 18, 12, DIM, align='c')
    for gy in range(300, 801, 100):
        a, b = cp(XR[0], gy), cp(XR[1], gy); ctx.set_source_rgba(*LINE, .8); ctx.move_to(a[0], a[1]); ctx.line_to(b[0], b[1]); ctx.stroke()
        text(ctx, str(gy), a[0] - 6, a[1] + 4, 12, DIM, align='r')
    text(ctx, 'x：影像水平像素　y：影像垂直像素（向下為正）', x + 40, y + 106, 13, DIM)
    ctx.set_source_rgba(*WHITE, .55); ctx.set_line_width(2)
    for i, p in enumerate(BOARD):
        q = cp(*p); (ctx.move_to if i == 0 else ctx.line_to)(*q)
    ctx.close_path(); ctx.stroke()
    l, r = cp(RIM[0], RIM[2]), cp(RIM[1], RIM[2]); nb = cp((RIM[0] + RIM[1]) / 2, NET_BOTTOM)
    ctx.set_source_rgba(*WHITE, .35); ctx.set_line_width(1.2)
    for k in range(5):
        t = k / 4; ctx.move_to(l[0] + (r[0] - l[0]) * t, l[1]); ctx.line_to(nb[0] - 10 + 20 * t, nb[1]); ctx.stroke()
    ctx.set_source_rgb(*ORG); ctx.set_line_width(4); ctx.move_to(*l); ctx.line_to(*r); ctx.stroke()
    text(ctx, '籃框 RIM', l[0] - 8, l[1] + 5, 13, ORG, True, 'r')
    # 圖例
    lx, ly = x + 40, y + h - 26
    for c, s in [(YEL, '飛行中'), (GRN, '命中'), (RED, '未命中')]:
        ctx.set_source_rgb(*c); ctx.rectangle(lx, ly - 10, 22, 4); ctx.fill(); lx += 30 + text(ctx, s, lx + 30, ly, 14, DIM) + 18
    ctx.set_source_rgb(*WHITE); ctx.new_sub_path(); ctx.arc(lx + 6, ly - 8, 5, 0, 7); ctx.fill(); lx += 18 + text(ctx, '出手點', lx + 18, ly, 14, DIM) + 18
    diamond(ctx, lx + 6, ly - 8, 6, WHITE); lx += 18 + text(ctx, '最高點（畫面最上方）', lx + 18, ly, 14, DIM)
    # 時間軸
    x, y, w, h = TL
    text(ctx, '投籃時間軸 TIMELINE', x, y + 22, 17, DIM, True)
    ctx.set_source_rgb(*LINE); rrect(ctx, x, y + 50, w, 10, 5); ctx.fill()
    for t in range(0, int(DUR) + 1, 5):
        tx = x + w * t / DUR; text(ctx, f'{t}s', tx, y + 86, 13, DIM, align='c')
    # 說明列
    x, y, w, h = NOTE
    rrect(ctx, x, y, w, h, 12); ctx.set_source_rgb(*CARD); ctx.fill()
    text(ctx, '資料來源', x + 24, y + 38, 17, YEL, True)
    text(ctx, '球心座標：YOLO11n 籃球模型逐幀偵測（四球追蹤.json），缺口 ≤4 幀以直線補點；不畫運球、撿球。', x + 120, y + 38, 17, WHITE)
    text(ctx, '出手時間、接近籃框時間與進球結果：人工核對。軌跡為 2D 影像平面，未換算實際高度、距離或入射角。', x + 120, y + 72, 17, WHITE)
    text(ctx, '系統：x06fu.6 AI 智慧投籃訓練系統', x + 120, y + 106, 15, DIM)
    return surf

def diamond(ctx, x, y, r, c, a=1):
    ctx.new_path(); ctx.set_source_rgba(*c, a); ctx.move_to(x, y - r); ctx.line_to(x + r, y); ctx.line_to(x, y + r); ctx.line_to(x - r, y); ctx.close_path(); ctx.fill()

def stroke_path(ctx, pts, color, width, alpha, mapper):
    if len(pts) < 2: return
    ctx.set_line_cap(cairo.LINE_CAP_ROUND); ctx.set_line_join(cairo.LINE_JOIN_ROUND)
    ctx.set_source_rgba(*color, alpha); ctx.set_line_width(width)
    for i, q in enumerate(pts):
        p = mapper(q['x'], q['y']); (ctx.move_to if i == 0 else ctx.line_to)(*p)
    ctx.stroke()

def visible_points(s, f):
    return [q for q in s['points'] if q['f'] <= f]

def apex_of(pts):
    return min(pts, key=lambda q: q['y']) if pts else None

# ---------- 動態繪製 ----------
def draw_left(ctx, f, final, cards=True):
    ctx.save(); ctx.rectangle(VX, VY, VW, VH); ctx.clip()
    for s in SHOTS:
        if final:
            pts = s['points']; alpha = .95; c = GRN if s['made'] else RED
        else:
            if f < release_frame(s): continue
            pts = visible_points(s, f)
            fade_start = end_frame(s) + 10
            alpha = 1.0 if f <= fade_start else max(0.0, 1 - (f - fade_start) / 30)   # 球路結束後 1 秒淡出，不畫運球撿球
            if alpha <= 0: continue
            c = color_for(s, f)
        stroke_path(ctx, pts, (0, 0, 0), 9, .35 * alpha, vp)
        stroke_path(ctx, pts, c, 5, alpha, vp)
        if not final and pts and pts[-1]['f'] == f and f <= end_frame(s):
            x, y = vp(pts[-1]['x'], pts[-1]['y'])
            pulse = 1 + .12 * math.sin(f * .6)
            ctx.set_source_rgba(*c, .9); ctx.set_line_width(2.5); ctx.new_sub_path(); ctx.arc(x, y, 22 * pulse, 0, 7); ctx.stroke()
            ctx.set_source_rgba(*c, .35); ctx.set_line_width(1.5); ctx.new_sub_path(); ctx.arc(x, y, 30 * pulse, 0, 7); ctx.stroke()
        if final and pts:
            p0 = vp(pts[0]['x'], pts[0]['y']); text(ctx, f"#{s['id']}", p0[0] + 14 + 34 * (s['id'] - 1), p0[1] - 30, 18, c, True)
    ctx.restore()
    # 判定字卡（判定後 1.5 秒）
    if not final and cards:
        for s in SHOTS:
            r = result_frame(s)
            if r <= f < r + 45:
                a = min(1, (f - r) / 6, (r + 45 - f) / 8)
                c = GRN if s['made'] else RED; label = '命中 MADE' if s['made'] else '未命中 MISS'
                bx, by = VX + 28, VY + 28
                rrect(ctx, bx, by, 300, 64, 10); ctx.set_source_rgba(0.02, 0.04, 0.09, .78 * a); ctx.fill()
                ctx.set_source_rgba(*c, a); ctx.rectangle(bx, by, 8, 64); ctx.fill()
                text(ctx, f"第 {s['id']} 球", bx + 24, by + 42, 22, WHITE, True, alpha=a)
                text(ctx, label, bx + 130, by + 42, 26, c, True, alpha=a)

def draw_stats(ctx, f, final):
    st = [2] * 4 if final else state_at(f)
    att = sum(1 for v in st if v >= 1)
    made = sum(1 for s, v in zip(SHOTS, st) if v == 2 and s['made'])
    miss = sum(1 for s, v in zip(SHOTS, st) if v == 2 and not s['made'])
    done = made + miss
    x, y, w, h = STAT
    text(ctx, '命中 / 出手', x + 40, y + 100, 18, DIM)
    text(ctx, f'{made} / {att}', x + 40, y + 182, 76, WHITE, True)
    text(ctx, '命中率 FG%', x + w - 40, y + 100, 18, DIM, align='r')
    fg = f'{round(100 * made / done)}%' if done else '—'
    text(ctx, fg, x + w - 40, y + 182, 76, YEL if done else DIM, True, 'r')
    ctx.set_source_rgb(*LINE); ctx.set_line_width(1); ctx.move_to(x + 24, y + 210); ctx.line_to(x + w - 24, y + 210); ctx.stroke()
    cols = [('出手', 'ATTEMPTS', att, WHITE), ('命中', 'MADE', made, GRN), ('未命中', 'MISSED', miss, RED)]
    cw = (w - 48) / 3
    for i, (zh, en, v, c) in enumerate(cols):
        cx = x + 24 + cw * i + cw / 2
        text(ctx, f'{zh} {en}', cx, y + 244, 15, DIM, align='c')
        text(ctx, str(v), cx, y + 296, 46, c, True, 'c')
    ctx.set_source_rgb(*LINE); ctx.move_to(x + 24, y + 318); ctx.line_to(x + w - 24, y + 318); ctx.stroke()
    # 當前球號
    cur = None
    if not final:
        for i, s in enumerate(SHOTS):
            if f >= release_frame(s): cur = i
    text(ctx, '當前球號', x + 40, y + 360, 16, DIM)
    if final: label, c = '全部完成 4 / 4', WHITE
    elif cur is None: label, c = '等待出手', DIM
    else:
        s = SHOTS[cur]; v = st[cur]
        label = f"第 {s['id']} 球 ・ " + ('飛行中' if v == 1 else ('命中' if s['made'] else '未命中'))
        c = YEL if v == 1 else (GRN if s['made'] else RED)
    text(ctx, label, x + 40, y + 396, 26, c, True)
    # 四球結果指示燈
    text(ctx, '四球結果', x + w - 40, y + 360, 16, DIM, align='r')
    for i, s in enumerate(SHOTS):
        cx, cy = x + w - 40 - 22 - (3 - i) * 52, y + 386
        v = st[i]
        if v == 0: ctx.set_source_rgb(*LINE); ctx.new_sub_path(); ctx.arc(cx, cy, 19, 0, 7); ctx.fill(); tc = DIM
        else:
            c = YEL if v == 1 else (GRN if s['made'] else RED)
            ctx.set_source_rgba(*c, .25); ctx.new_sub_path(); ctx.arc(cx, cy, 23, 0, 7); ctx.fill()
            ctx.set_source_rgb(*c); ctx.new_sub_path(); ctx.arc(cx, cy, 19, 0, 7); ctx.fill(); tc = BG
        text(ctx, str(i + 1), cx, cy + 7, 18, tc, True, 'c')

def draw_chart(ctx, f, final):
    x, y, w, h = CHART
    ctx.save(); ctx.rectangle(x + 8, y + 90, w - 16, h - 130); ctx.clip()
    active = None
    for i, s in enumerate(SHOTS):
        if not final and f < release_frame(s): continue
        if final:
            pts, c, a = s['points'], (GRN if s['made'] else RED), .95
        else:
            pts = visible_points(s, f); c = color_for(s, f)
            later = any(f >= release_frame(t) for t in SHOTS[i + 1:])
            a = .32 if later else 1.0                       # 之前的球路半透明保留
            if not later: active = (s, pts, c)
        stroke_path(ctx, pts, c, 3 if a < 1 else 4, a, cp)
        if pts:
            p0 = cp(pts[0]['x'], pts[0]['y'])
            ctx.set_source_rgba(*WHITE, a); ctx.new_sub_path(); ctx.arc(*p0, 5, 0, 7); ctx.fill()
            text(ctx, f"#{s['id']}", p0[0] + 8 + 24 * (s['id'] - 1), p0[1] + 22, 13, c, True, alpha=a)
    # 目前這球：出手點、最高點標註（最高點在球過頂點後才標）
    if active and not final:
        s, pts, c = active
        if pts:
            p0 = cp(pts[0]['x'], pts[0]['y'])
            text(ctx, '出手點', p0[0] + 10, p0[1] - 10, 14, WHITE, True)
            ap = apex_of(pts)
            if ap is not None and pts[-1]['y'] > ap['y'] + 15:
                q = cp(ap['x'], ap['y']); diamond(ctx, q[0], q[1], 7, WHITE)
                text(ctx, f"最高點（y={ap['y']:.0f}px）", q[0], q[1] - 14, 14, WHITE, True, 'c')
            last = pts[-1]
            if last['f'] == f:
                q = cp(last['x'], last['y']); ctx.set_source_rgba(*c, .9); ctx.set_line_width(2); ctx.new_sub_path(); ctx.arc(*q, 8, 0, 7); ctx.stroke()
    if final:
        for s in SHOTS:
            ap = s['apex']; q = cp(ap['x'], ap['y']); diamond(ctx, q[0], q[1], 6, WHITE, .9)
        text(ctx, '◆ 各球最高點（畫面最上方）', x + w - 40, y + 118, 13, WHITE, align='r')
    ctx.restore()

def draw_timeline(ctx, f, final):
    x, y, w, h = TL
    t = min(f, NSRC - 1) / FPS
    ctx.set_source_rgb(*DIM); rrect(ctx, x, y + 50, max(10, w * t / DUR), 10, 5); ctx.fill()
    for s in SHOTS:
        tx = x + w * s['release_s'] / DUR
        known = final or f >= result_frame(s); c = (GRN if s['made'] else RED) if known else (YEL if f >= release_frame(s) else LINE)
        ctx.set_source_rgb(*c); ctx.new_sub_path(); ctx.arc(tx, y + 55, 11, 0, 7); ctx.fill()
        text(ctx, str(s['id']), tx, y + 60, 13, BG if c != LINE else DIM, True, 'c')
    if not final:
        px = x + w * t / DUR; ctx.set_source_rgb(*WHITE); ctx.rectangle(px - 1.5, y + 40, 3, 30); ctx.fill()
    text(ctx, f'{int(t // 60):02d}:{t % 60:05.2f}', x + w, y + 22, 17, WHITE, True, 'r')

def draw_final_banner(ctx, k):
    a = min(1, k / 10)
    bx, by, bw, bh = VX + VW / 2 - 330, VY + VH - 150, 660, 120
    rrect(ctx, bx, by, bw, bh, 14); ctx.set_source_rgba(0.02, 0.04, 0.09, .86 * a); ctx.fill()
    ctx.set_source_rgba(*YEL, a); ctx.rectangle(bx, by, 8, bh); ctx.fill()
    text(ctx, '最終統計 FINAL', bx + 32, by + 44, 22, YEL, True, alpha=a)
    text(ctx, '出手 4 ・ 命中 2 ・ 未命中 2', bx + 32, by + 92, 32, WHITE, True, alpha=a)
    text(ctx, '50%', bx + bw - 32, by + 92, 64, YEL, True, 'r', alpha=a)

def main():
    base_surf = static_base(); base = np.ndarray((H, W, 4), np.uint8, base_surf.get_data()).copy()
    cap = cv2.VideoCapture('src.mp4')
    ff = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgra', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-',
                           '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '18', '-pix_fmt', 'yuv420p', 'silent.mp4'], stdin=subprocess.PIPE)
    total = NSRC + TAIL; last_small = None
    for f in range(total):
        final = f >= NSRC
        if not final:
            ok, img = cap.read()
            if not ok: final = True
            else: last_small = cv2.resize(img, (VW, VH), interpolation=cv2.INTER_AREA)
        buf = base.copy()
        small = last_small
        if final: small = cv2.addWeighted(small, .45, np.zeros_like(small), .55, 0)
        buf[VY:VY + VH, VX:VX + VW, :3] = small; buf[VY:VY + VH, VX:VX + VW, 3] = 255
        surf = cairo.ImageSurface.create_for_data(buf, cairo.FORMAT_ARGB32, W, H); ctx = cairo.Context(surf)
        draw_left(ctx, f, final); draw_stats(ctx, f, final); draw_chart(ctx, f, final); draw_timeline(ctx, f, final)
        if final: draw_final_banner(ctx, f - NSRC)
        surf.flush(); ff.stdin.write(buf.tobytes())
        if f % 300 == 0: print(f, '/', total, flush=True)
    ff.stdin.close(); ff.wait()

if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == 'still':
        # 檢查用：輸出指定幀
        import itertools
        frames = [int(a) for a in sys.argv[2:]]
        cap = cv2.VideoCapture('src.mp4'); base_surf = static_base(); base = np.ndarray((H, W, 4), np.uint8, base_surf.get_data()).copy()
        for f in frames:
            final = f >= NSRC; cap.set(cv2.CAP_PROP_POS_FRAMES, min(f, NSRC - 1)); ok, img = cap.read()
            small = cv2.resize(img, (VW, VH), interpolation=cv2.INTER_AREA)
            if final: small = cv2.addWeighted(small, .45, np.zeros_like(small), .55, 0)
            buf = base.copy(); buf[VY:VY + VH, VX:VX + VW, :3] = small; buf[VY:VY + VH, VX:VX + VW, 3] = 255
            surf = cairo.ImageSurface.create_for_data(buf, cairo.FORMAT_ARGB32, W, H); ctx = cairo.Context(surf)
            draw_left(ctx, f, final); draw_stats(ctx, f, final); draw_chart(ctx, f, final); draw_timeline(ctx, f, final)
            if final: draw_final_banner(ctx, f - NSRC)
            surf.flush(); cv2.imwrite(f'still_{f}.jpg', buf[:, :, :3])
    else:
        main()
