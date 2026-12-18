"""AI 分析過程模擬｜3D 球路估算 展示影片。
用現有資料（四球追蹤.json 的球心座標與核對結果、原始影片聲音）模擬分析過程；
3D 球路為依籃框尺寸比例與假設值估算，非量測。"""
import json, math, subprocess
import cv2, numpy as np, cairo
from scipy.signal import find_peaks
import render as R
from render import text, rrect, stroke_path, vp, SHOTS, release_frame, result_frame, end_frame, visible_points
from render import BG, CARD, LINE, WHITE, DIM, YEL, GRN, RED, ORG, W, H, FPS, VX, VY, VW, VH

TAIL = 4 * FPS
STAT = (1280, 104, 608, 300)
D3 = (1280, 424, 608, 624)
WAVE = (VX, 812, VW, 236)

# ---------- 聲音：包絡與聲峰 ----------
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', 'src.mp4', '-ac', '1', '-ar', '16000', '-f', 'f32le', 'audio.f32'], check=True)
AUD = np.fromfile('audio.f32', np.float32); SR = 16000; BIN = 160            # 10 ms
nb = len(AUD) // BIN
blk = AUD[:nb * BIN].reshape(nb, BIN)
AMAX, AMIN = blk.max(1), blk.min(1)
ENV = np.sqrt((blk ** 2).mean(1)); MED = float(np.median(ENV))
PK, _ = find_peaks(ENV, height=MED * 6, distance=25)
PEAKS = [(p / 100, float(ENV[p])) for p in PK]
SHOT_PEAK = {}
for s in SHOTS:                                   # 接近籃框後 0.6 秒內第一個明顯聲峰 = 碰撞聲峰
    cand = [(t, v) for t, v in PEAKS if s['near_rim_s'] - .1 <= t <= s['near_rim_s'] + .6]
    if not cand:
        lo, hi = int((s['near_rim_s'] - .1) * 100), int((s['near_rim_s'] + .6) * 100)
        k = lo + int(np.argmax(ENV[lo:hi])); cand = [(k / 100, float(ENV[k]))]
    SHOT_PEAK[s['id']] = cand[0]
print('collision peaks', SHOT_PEAK)
SCALE_A = 0.9 / max(np.abs(AUD).max(), 1e-6)

# ---------- 3D 估算 ----------
PX_PER_M = 90 / 0.45            # 籃框影像寬約 90 px = 實際直徑 0.45 m（只在籃框附近成立）
RIM_IMG = (525, 476)
RIM_H = 3.05; REL_H = 2.2       # 出手高度為假設值
def build3d(s):
    p0 = s['points'][0]; ap = s['apex']
    d = (p0['x'] - RIM_IMG[0]) / PX_PER_M                     # 出手水平距離（估算）
    lat = (p0['x'] - 1110) / PX_PER_M * .25                    # 左右偏移：小幅示意
    h = RIM_H + (RIM_IMG[1] - ap['y']) / PX_PER_M              # 最高點高度（估算）
    target = (0.0, 0.0, RIM_H) if s['made'] else (0.22, lat * .3, RIM_H)   # 沒進：打在前框
    start = (d, lat, REL_H)
    # z(u)=a u^2+b u+c，過 (0,REL_H)、(1,zt)，最大值 h
    zt = target[2]; c = REL_H
    # 解 b：頂點值 c - b^2/(4a) = h，且 a + b = zt - c
    D = zt - c; k = max(h - c, D + .05)
    b = 2 * k + 2 * math.sqrt(max(0.0, k * k - k * D)); a = D - b; top = c - b * b / (4 * a)
    def pos(u): return (start[0] + (target[0] - start[0]) * u, start[1] + (target[1] - start[1]) * u, a * u * u + b * u + c)
    slope = (2 * a + b) / max(1e-6, abs(target[0] - start[0]))   # dz/dx 在籃框處
    entry = math.degrees(math.atan(abs(slope)))
    return {'pos': pos, 'd': d, 'apex': top, 'entry': entry, 'target': target}
M3 = {s['id']: build3d(s) for s in SHOTS}
for k, v in M3.items(): print(k, 'dist %.2f apex %.2f entry %.1f' % (v['d'], v['apex'], v['entry']))

def ball3d(s, f):
    """模擬球在 3D 中的位置，回傳 (點列, 目前位置或 None)。"""
    m = M3[s['id']]; r0, r1 = release_frame(s), result_frame(s)
    path = [m['pos'](u / 40) for u in range(41)]
    if f <= r0: return [], None
    if f < r1:
        u = (f - r0) / (r1 - r0); n = max(2, int(u * 40) + 1)
        cur = m['pos'](u); return path[:n] + [cur], cur
    after = (f - r1) / FPS
    tail = []
    for k in range(0, 31):
        t = min(after, .9) * k / 30
        if s['made']: p = (0.0, 0.0, max(0.12, RIM_H - 4.9 * t * t - .5 * t))
        else:
            tx = m['target']; p = (tx[0] + 2.6 * t, tx[1], max(0.12, tx[2] + 2.8 * t - 4.9 * t * t))
        tail.append(p)
    cur = tail[-1] if after <= .9 else None
    return path + tail, cur

# 相機：繞籃框緩慢旋轉的透視投影
CX, CY, CW, CH = D3[0], D3[1] + 70, D3[2], D3[3] - 140
def camera(f):
    az = math.radians(22 + 10 * math.sin(f / (FPS * 9)))
    return az, math.radians(30)
def project(p, f):
    az, el = camera(f)
    x, y, z = p[0] - 1.35, p[1], p[2] - 2.0                    # 看向籃框與出手點之間
    xr = x * math.cos(az) - y * math.sin(az); yr = x * math.sin(az) + y * math.cos(az)
    depth = yr * math.cos(el) + z * math.sin(el) + 11.5
    up = -yr * math.sin(el) + z * math.cos(el)
    fz = 1000 / depth
    return CX + CW / 2 + xr * fz, CY + CH * .50 - up * fz, fz

def poly3(ctx, pts, f, close=False):
    for i, p in enumerate(pts):
        q = project(p, f); (ctx.move_to if i == 0 else ctx.line_to)(q[0], q[1])
    if close: ctx.close_path()

def draw_court(ctx, f):
    ctx.set_line_width(1.6); ctx.set_source_rgba(*WHITE, .28)
    base = -1.575
    poly3(ctx, [(base, -3.2, 0), (base, 3.2, 0)], f); ctx.stroke()                       # 底線
    poly3(ctx, [(base, -2.45, 0), (4.225, -2.45, 0), (4.225, 2.45, 0), (base, 2.45, 0)], f); ctx.stroke()  # 禁區
    poly3(ctx, [(4.225 + 1.8 * math.cos(a), 1.8 * math.sin(a), 0) for a in np.linspace(-math.pi / 2, math.pi / 2, 30)], f); ctx.stroke()
    ctx.set_source_rgba(*WHITE, .5); ctx.set_line_width(2)
    poly3(ctx, [(-1.2, 0, 0), (-1.2, 0, 3.4), (-.375, 0, 3.4)], f); ctx.stroke()           # 支柱
    poly3(ctx, [(-.375, -.9, 2.9), (-.375, .9, 2.9), (-.375, .9, 3.95), (-.375, -.9, 3.95)], f, True)
    ctx.set_source_rgba(.75, .85, 1, .10); ctx.fill_preserve(); ctx.set_source_rgba(*WHITE, .6); ctx.stroke()
    ctx.set_source_rgb(*ORG); ctx.set_line_width(3)
    poly3(ctx, [(.225 * math.cos(a), .225 * math.sin(a), RIM_H) for a in np.linspace(0, 2 * math.pi, 40)], f, True); ctx.stroke()
    ctx.set_source_rgba(*WHITE, .3); ctx.set_line_width(1)
    for a in np.linspace(0, 2 * math.pi, 12, endpoint=False):
        poly3(ctx, [(.225 * math.cos(a), .225 * math.sin(a), RIM_H), (.13 * math.cos(a), .13 * math.sin(a), RIM_H - .45)], f); ctx.stroke()

def draw3d(ctx, f, final):
    x, y, w, h = D3
    ctx.save(); ctx.rectangle(x + 4, y + 96, w - 8, h - 152); ctx.clip()
    draw_court(ctx, f)
    shown = [s for s in SHOTS if final or f >= release_frame(s)]
    for s in shown:
        pts, cur = ball3d(s, 10 ** 9 if final else f)
        if not pts: continue
        later = (not final) and any(f >= release_frame(t) for t in SHOTS if t['id'] > s['id'])
        c = YEL if (not final and f < result_frame(s)) else (GRN if s['made'] else RED)
        a = .30 if later else 1.0
        # 地面投影（虛線）幫助看出深度
        ctx.set_dash([4, 6]); ctx.set_source_rgba(*c, .25 * a); ctx.set_line_width(1.2)
        poly3(ctx, [(p[0], p[1], 0) for p in pts], f); ctx.stroke(); ctx.set_dash([])
        ctx.set_line_cap(cairo.LINE_CAP_ROUND); ctx.set_line_join(cairo.LINE_JOIN_ROUND)
        ctx.set_source_rgba(*c, a); ctx.set_line_width(3.5 if a == 1 else 2.5); poly3(ctx, pts, f); ctx.stroke()
        p0 = project(pts[0], f); ctx.new_sub_path(); ctx.set_source_rgba(*WHITE, a); ctx.arc(p0[0], p0[1], 4, 0, 7); ctx.fill()
        if cur is not None and not final and not later:
            q = project(cur, f); g = project((cur[0], cur[1], 0), f)
            ctx.new_sub_path(); ctx.set_source_rgba(0, 0, 0, .35); ctx.save(); ctx.translate(g[0], g[1]); ctx.scale(1, .35); ctx.arc(0, 0, .2 * g[2], 0, 7); ctx.restore(); ctx.fill()
            ctx.new_sub_path(); ctx.set_source_rgb(.95, .5, .15); ctx.arc(q[0], q[1], max(5, .12 * q[2]), 0, 7); ctx.fill()
            ctx.new_sub_path(); ctx.set_source_rgba(*c, .9); ctx.set_line_width(2); ctx.arc(q[0], q[1], max(5, .12 * q[2]) + 6, 0, 7); ctx.stroke()
        m = M3[s['id']]
        if not later and (final or f >= release_frame(s) + 10):
            u_top = max(range(41), key=lambda k: m['pos'](k / 40)[2]); tp = m['pos'](u_top / 40); q = project(tp, f)
            ctx.new_path(); ctx.set_source_rgba(*WHITE, .9 if not final else .6)
            ctx.move_to(q[0], q[1] - 6); ctx.line_to(q[0] + 6, q[1]); ctx.line_to(q[0], q[1] + 6); ctx.line_to(q[0] - 6, q[1]); ctx.close_path(); ctx.fill()
            if not final: text(ctx, f"最高點 ≈ {m['apex']:.2f} m", q[0], q[1] - 14, 15, WHITE, True, 'c')
    ctx.restore()
    # 數值（目前這一球）
    cur_s = None
    if not final:
        for s in SHOTS:
            if f >= release_frame(s): cur_s = s
    yy = y + h - 46
    if final:
        text(ctx, '四球估算　' + '　'.join(f"#{s['id']} 頂點 {M3[s['id']]['apex']:.1f} m" for s in SHOTS), x + 28, yy, 15, WHITE)
    elif cur_s:
        m = M3[cur_s['id']]
        vals = [('出手距離', f"≈ {m['d']:.1f} m"), ('最高點', f"≈ {m['apex']:.2f} m"), ('入射角', f"≈ {m['entry']:.0f}°")]
        cw = (w - 56) / 3
        for i, (k, v) in enumerate(vals):
            text(ctx, k, x + 28 + cw * i, yy - 6, 14, DIM); text(ctx, v, x + 28 + cw * i, yy + 22, 24, WHITE, True)
    else:
        text(ctx, '等待出手…', x + 28, yy + 10, 18, DIM)

def draw_stats(ctx, f, final):
    st = [2] * 4 if final else R.state_at(f)
    att = sum(v >= 1 for v in st); made = sum(v == 2 and s['made'] for s, v in zip(SHOTS, st))
    done = sum(v == 2 for v in st)
    x, y, w, h = STAT
    cols = [('出手數', str(att), WHITE), ('進球數', str(made), GRN), ('命中率', f'{round(100 * made / done)}%' if done else '—', YEL if done else DIM)]
    cw = (w - 48) / 3
    for i, (k, v, c) in enumerate(cols):
        cx = x + 24 + cw * i + cw / 2
        text(ctx, k, cx, y + 92, 18, DIM, align='c'); text(ctx, v, cx, y + 168, 64, c, True, 'c')
    ctx.set_source_rgb(*LINE); ctx.set_line_width(1); ctx.move_to(x + 24, y + 200); ctx.line_to(x + w - 24, y + 200); ctx.stroke()
    text(ctx, '各球結果', x + 28, y + 254, 16, DIM)
    for i, s in enumerate(SHOTS):
        cx, cy = x + 170 + i * 104, y + 248; v = st[i]
        if v == 0: col, lab = LINE, '—'
        elif v == 1: col, lab = YEL, '飛行中'
        else: col, lab = (GRN, '進') if s['made'] else (RED, '沒進')
        ctx.new_sub_path(); ctx.set_source_rgb(*col); ctx.arc(cx, cy - 6, 17, 0, 7); ctx.fill()
        text(ctx, str(i + 1), cx, cy + 1, 16, BG if v else DIM, True, 'c')
        text(ctx, lab, cx, cy + 36, 14, col if v else DIM, True, 'c')

def draw_wave(ctx, f, final):
    x, y, w, h = WAVE
    t = min(f, R.NSRC - 1) / FPS
    win = 6.0; t0 = t - win + 1.0                                 # 顯示過去 5 秒、未來 1 秒
    gx, gy, gw, gh = x + 20, y + 70, w - 40, 100
    mid = gy + gh / 2
    ctx.set_source_rgba(*LINE, .9); ctx.set_line_width(1); ctx.move_to(gx, mid); ctx.line_to(gx + gw, mid); ctx.stroke()
    n = 600
    for k in range(n):
        tt = t0 + win * k / n; i = int(tt * 100)
        if i < 0 or i >= len(AMAX): continue
        px = gx + gw * k / n
        past = tt <= t
        ctx.set_source_rgba(*(WHITE if past else DIM), .75 if past else .25)
        ctx.move_to(px, mid - math.sqrt(max(0, AMAX[i] * SCALE_A)) * gh / 2); ctx.line_to(px, mid + math.sqrt(max(0, -AMIN[i] * SCALE_A)) * gh / 2)
    ctx.set_line_width(1.6); ctx.stroke()
    # 其他聲峰（運球、落地等）
    for pt, v in PEAKS:
        if t0 <= pt <= t and pt not in [p[0] for p in SHOT_PEAK.values()]:
            px = gx + gw * (pt - t0) / win
            ctx.new_sub_path(); ctx.set_source_rgba(*DIM, .7); ctx.arc(px, gy - 6, 3, 0, 7); ctx.fill()
    # 碰撞聲峰
    for s in SHOTS:
        pt, v = SHOT_PEAK[s['id']]
        if t0 <= pt <= t:
            px = gx + gw * (pt - t0) / win; c = GRN if s['made'] else RED
            ctx.set_source_rgba(*c, .9); ctx.set_line_width(2); ctx.move_to(px, gy - 2); ctx.line_to(px, gy + gh); ctx.stroke()
            ctx.new_sub_path(); ctx.arc(px, gy - 8, 6, 0, 7); ctx.fill()
            text(ctx, f"碰撞聲峰 #{s['id']}　{pt:.2f}s", px + 10, gy + 4, 14, c, True)
    # 播放頭
    px = gx + gw * (t - t0) / win
    ctx.set_source_rgb(*YEL); ctx.rectangle(px - 1, gy - 14, 2, gh + 20); ctx.fill()
    for k in range(int(math.ceil(t0)), int(t0 + win) + 1):
        if k < 0: continue
        tx = gx + gw * (k - t0) / win; text(ctx, f'{k}s', tx, gy + gh + 22, 12, DIM, align='c')
    # 圖例
    ly = y + h - 14; lx = x + w - 20
    lx -= text(ctx, '其他聲響（運球、落地）', lx, ly, 13, DIM, align='r') + 14
    ctx.new_sub_path(); ctx.set_source_rgba(*DIM, .8); ctx.arc(lx, ly - 5, 3, 0, 7); ctx.fill(); lx -= 22
    lx -= text(ctx, '碰撞聲峰（綠＝進、紅＝沒進）', lx, ly, 13, WHITE, align='r') + 14
    ctx.set_source_rgb(*WHITE); ctx.rectangle(lx - 1, ly - 12, 2, 14); ctx.fill()

def flash_peak(ctx, f):
    for s in SHOTS:
        pt, _ = SHOT_PEAK[s['id']]; pf = int(pt * FPS)
        if pf <= f < pf + 40:
            a = min(1, (f - pf) / 4, (pf + 40 - f) / 8); c = GRN if s['made'] else RED
            bx, by = VX + VW - 360, VY + 24
            rrect(ctx, bx, by, 336, 74, 10); ctx.set_source_rgba(0.02, 0.04, 0.09, .8 * a); ctx.fill()
            ctx.set_source_rgba(*c, a); ctx.rectangle(bx, by, 6, 74); ctx.fill()
            text(ctx, f"第 {s['id']} 球　{'進球 MADE' if s['made'] else '沒進 MISS'}", bx + 22, by + 32, 22, c, True, alpha=a)
            text(ctx, f'聲峰 {pt:.2f}s ＋ 球路判定', bx + 22, by + 60, 15, WHITE, alpha=a)

def static_base():
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, W, H); ctx = cairo.Context(surf)
    g = cairo.LinearGradient(0, 0, 0, H); g.add_color_stop_rgb(0, 0.045, 0.07, 0.13); g.add_color_stop_rgb(1, *BG); ctx.set_source(g); ctx.paint()
    ctx.set_source_rgb(*YEL); ctx.rectangle(VX, 30, 8, 44); ctx.fill()
    text(ctx, 'AI 籃球投籃分析', VX + 24, 66, 36, WHITE, True)
    tagw = text(ctx, 'AI 分析過程模擬｜3D 球路估算', 0, -100, 20, YEL, True)
    rrect(ctx, VX + 330, 38, tagw + 32, 38, 19); ctx.set_source_rgba(*YEL, .14); ctx.fill_preserve(); ctx.set_source_rgba(*YEL, .7); ctx.set_line_width(1.5); ctx.stroke()
    text(ctx, 'AI 分析過程模擬｜3D 球路估算', VX + 346, 64, 20, YEL, True)
    text(ctx, '投籃(2-4).mp4 ・ 固定機位 ・ 原始現場聲音', W - 32, 66, 20, DIM, align='r')
    ctx.set_source_rgb(*LINE); ctx.set_line_width(1); ctx.move_to(VX, 88); ctx.line_to(W - 32, 88); ctx.stroke()
    rrect(ctx, VX - 2, VY - 2, VW + 4, VH + 4, 6); ctx.set_source_rgb(*LINE); ctx.set_line_width(2); ctx.stroke()
    R.card(ctx, STAT, '投籃計數・命中率', 'SHOT COUNT')
    R.card(ctx, D3, '3D 球路還原', '3D TRAJECTORY · 估算')
    x, y, w, h = D3
    text(ctx, '依籃框直徑 0.45 m 換算比例、出手高度假設 2.2 m，為示意估算', x + 40, y + 84, 13, DIM)
    R.card(ctx, WAVE, '聲音波形', 'AUDIO · 碰撞聲峰')
    return surf

def frame(buf_base, small, f, final):
    buf = buf_base.copy()
    if final: small = cv2.addWeighted(small, .45, np.zeros_like(small), .55, 0)
    buf[VY:VY + VH, VX:VX + VW, :3] = small; buf[VY:VY + VH, VX:VX + VW, 3] = 255
    surf = cairo.ImageSurface.create_for_data(buf, cairo.FORMAT_ARGB32, W, H); ctx = cairo.Context(surf)
    R.draw_left(ctx, f, final, cards=False)
    if not final: flash_peak(ctx, f)
    draw_stats(ctx, f, final); draw3d(ctx, f, final); draw_wave(ctx, f, final)
    if final: R.draw_final_banner(ctx, f - R.NSRC)
    surf.flush(); return buf

def main(stills=None):
    base_s = static_base(); base = np.ndarray((H, W, 4), np.uint8, base_s.get_data()).copy()
    cap = cv2.VideoCapture('src.mp4')
    if stills:
        for f in stills:
            cap.set(cv2.CAP_PROP_POS_FRAMES, min(f, R.NSRC - 1)); ok, img = cap.read()
            buf = frame(base, cv2.resize(img, (VW, VH), interpolation=cv2.INTER_AREA), f, f >= R.NSRC)
            cv2.imwrite(f's3d_{f}.jpg', buf[:, :, :3])
        return
    ff = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgra', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-',
                           '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '18', '-pix_fmt', 'yuv420p', 'silent3d.mp4'], stdin=subprocess.PIPE)
    small = None
    for f in range(R.NSRC + TAIL):
        final = f >= R.NSRC
        if not final:
            ok, img = cap.read()
            if ok: small = cv2.resize(img, (VW, VH), interpolation=cv2.INTER_AREA)
            else: final = True
        ff.stdin.write(frame(base, small, f, final).tobytes())
        if f % 300 == 0: print(f, flush=True)
    ff.stdin.close(); ff.wait()

if __name__ == '__main__':
    import sys
    main([int(a) for a in sys.argv[1:]] or None)
