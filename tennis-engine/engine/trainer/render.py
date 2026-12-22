'''Render the coached 9:16 video: skeleton, live dashboard, per-rep tiles, checklist, fix banner.'''
import os
import shutil
import subprocess
import tempfile
import cv2
import numpy as np
from ..schema import KP
from ..video import iter_frames

W, H = 1080, 1920
TOP_H, BOT_Y = 300, 1180
BG, PANEL = (14, 14, 18), (28, 26, 22)
CYAN, PINK = (255, 230, 0), (160, 64, 255)        # BGR
WHITE, GREY, AMBER = (245, 245, 245), (120, 120, 125), (0, 190, 255)
FONT = cv2.FONT_HERSHEY_DUPLEX

BONES = [(5, 6), (5, 7), (7, 9), (6, 8), (8, 10), (5, 11), (6, 12), (11, 12),
         (11, 13), (13, 15), (12, 14), (14, 16), (0, 5), (0, 6)]


def put(img, text, x, y, scale=1.0, color=WHITE, thick=2, align='l'):
    (w, _), _ = cv2.getTextSize(text, FONT, scale, thick)
    if align == 'c':
        x -= w // 2
    elif align == 'r':
        x -= w
    cv2.putText(img, text, (int(x), int(y)), FONT, scale, color, thick, cv2.LINE_AA)


def _wrap(text, max_chars):
    words, lines, cur = text.split(), [], ''
    for w in words:
        if len(cur) + len(w) + 1 > max_chars and cur:
            lines.append(cur)
            cur = w
        else:
            cur = (cur + ' ' + w).strip()
    return lines + ([cur] if cur else [])


def _phase(rep, t):
    lo, hi = rep['hold']
    first, second = ('LIFT', 'LOWER') if rep['start'] == 'bottom' else ('LOWER', 'LIFT')
    pause = 'TOP' if rep['start'] == 'bottom' else 'BOTTOM'
    if lo <= t <= hi:
        return pause
    return first if t < rep['t_mid'] else second


def _eval_frame(rep, at):
    return {'start': rep['t0'], 'mid': rep['t_mid'], 'end': rep['t1']}[at]


def render_coached_video(video_path, out_path, tr, result):
    '''tr: cleaned PoseTrack (un-mirrored). result: dict from analyze_workout.'''
    S, reps, fps = result['series'], result['reps'], tr.meta.fps
    side = result['side']
    n_reps = len(reps)
    graph = np.nan_to_num(S['h'])
    gmin, gmax = float(graph.min()), float(graph.max())
    hip0_x = float(np.nanmedian(tr.xy[:max(3, int(0.5 * fps)), KP[side + '_hip'], 0]))
    tmp = tempfile.NamedTemporaryFile(suffix='.mp4', delete=False).name
    vw = cv2.VideoWriter(tmp, cv2.VideoWriter_fourcc(*'mp4v'), fps, (W, H))
    last_end = max([r['t1'] for r in reps], default=-1)
    for t, frame in iter_frames(video_path):
        if t >= len(tr.xy):
            break
        vh, vwid = frame.shape[:2]
        s = min(W / vwid, (BOT_Y - TOP_H) / vh)
        rw, rh = int(vwid * s), int(vh * s)
        ox, oy = (W - rw) // 2, TOP_H + ((BOT_Y - TOP_H) - rh) // 2
        img = np.full((H, W, 3), BG, np.uint8)
        img[oy:oy + rh, ox:ox + rw] = cv2.resize(frame, (rw, rh))
        _skeleton(img, tr.xy[t], side, s, ox, oy, hip0_x)
        if not result['reliable'][t]:
            cv2.rectangle(img, (0, oy), (W, oy + 46), AMBER, -1)
            put(img, 'TRACKING LOW - SCORES MAY BE OFF', W // 2, oy + 34, 0.9, (20, 20, 20), 2, 'c')
        # current rep: the one in progress, else the last one that finished
        cur = next((i for i, r in enumerate(reps) if r['t0'] <= t <= r['t1']), None)
        shown = cur if cur is not None else max((i for i, r in enumerate(reps) if r['t1'] < t), default=None)
        _top_panel(img, result, reps, t, cur, shown, n_reps, last_end)
        _bottom_panel(img, result, S, reps, t, cur, shown, graph, gmin, gmax, fps)
        vw.write(img)
    vw.release()
    _mux_audio(tmp, video_path, out_path)
    os.remove(tmp)
    return out_path


def _skeleton(img, pts, side, s, ox, oy, hip0_x):
    p = [(int(x * s + ox), int(y * s + oy)) if np.isfinite(x) else None for x, y in pts]
    cv2.line(img, (int(hip0_x * s + ox), 330), (int(hip0_x * s + ox), BOT_Y - 10), GREY, 1, cv2.LINE_AA)
    for a, b in BONES:
        if p[a] and p[b]:
            near = (KP[side + '_hip'] in (a, b)) or any(KP[side + '_' + n] in (a, b)
                                                         for n in ('sho', 'elb', 'wri', 'knee', 'ank'))
            cv2.line(img, p[a], p[b], CYAN if near else (150, 150, 100), 4 if near else 2, cv2.LINE_AA)
    for num, n in enumerate(('sho', 'elb', 'wri', 'hip', 'knee', 'ank'), 1):
        q = p[KP[side + '_' + n]]
        if q:
            cv2.circle(img, q, 9, WHITE, -1, cv2.LINE_AA)
            put(img, str(num), q[0] + 12, q[1] - 8, 0.7, WHITE, 2)


def _top_panel(img, result, reps, t, cur, shown, n_reps, last_end):
    cv2.rectangle(img, (0, 0), (W, TOP_H), PANEL, -1)
    put(img, result['label'], 30, 60, 1.5, WHITE, 3)
    put(img, '%s VIEW' % result['view'].upper(), 30, 100, 0.8, GREY, 2)
    rep_no = (shown + 1) if shown is not None else 0
    put(img, 'REP %d of %d' % (rep_no, n_reps), 30, 160, 1.3, CYAN, 3)
    done = shown is not None and t >= reps[shown]['t1']
    sc = reps[shown]['score'] if done else None
    put(img, '--' if sc is None else str(sc), W - 40, 120, 3.2, CYAN if (sc or 0) >= 75 else PINK, 6, 'r')
    if t > last_end >= 0 and result['summary']['score'] is not None:
        put(img, 'REP SCORE  |  SET %d' % result['summary']['score'], W - 40, 160, 0.8, WHITE, 2, 'r')
    else:
        put(img, 'SCORE /100', W - 40, 160, 0.8, GREY, 2, 'r')
    n = min(n_reps, 12)
    if n:
        tw = (W - 60) / n
        for i in range(n):
            x0 = int(30 + i * tw)
            x1 = int(30 + (i + 1) * tw - 8)
            fin = t >= reps[i]['t1']
            col = (CYAN if reps[i]['score'] >= 75 else PINK) if fin else (60, 60, 64)
            cv2.rectangle(img, (x0, 185), (x1, 245), col, -1)
            if i == shown:
                cv2.rectangle(img, (x0, 185), (x1, 245), WHITE, 3)
            put(img, str(reps[i]['score']) if fin else str(i + 1), (x0 + x1) // 2, 226, 0.9,
                (20, 20, 20) if fin else WHITE, 2, 'c')
    segs = ['LIFT', 'TOP', 'LOWER'] if (shown is None or reps[shown]['start'] == 'bottom') \
        else ['LOWER', 'BOTTOM', 'LIFT']
    ph = _phase(reps[cur], t) if cur is not None else None
    sw = (W - 60) / 3
    for i, name in enumerate(segs):
        x0, x1 = int(30 + i * sw), int(30 + (i + 1) * sw - 8)
        cv2.rectangle(img, (x0, 258), (x1, 290), CYAN if name == ph else (60, 60, 64), -1)
        put(img, name, (x0 + x1) // 2, 282, 0.7, (20, 20, 20) if name == ph else GREY, 2, 'c')


def _bottom_panel(img, result, S, reps, t, cur, shown, graph, gmin, gmax, fps):
    cv2.rectangle(img, (0, BOT_Y), (W, H), PANEL, -1)
    sp = float(S['speed'][t])
    label, col = ('RISING', CYAN) if sp > 0.02 else (('LOWERING', PINK) if sp < -0.02 else ('HOLD', GREY))
    put(img, 'BAR SPEED', 30, BOT_Y + 38, 0.7, GREY, 2)
    put(img, '%.2f m/s' % abs(sp), 30, BOT_Y + 100, 1.8, col, 4)
    put(img, label, 30, BOT_Y + 135, 0.9, col, 2)
    rows = [('ELBOW', '%.0f deg' % S['elbow'][t]), ('TORSO LEAN', '%+.0f deg' % S['lean_change'][t]),
            ('HIPS MOVED', '%+.0f cm' % S['hip_dx'][t]), (result.get('signal_row', 'HEIGHT'), '%.0f cm' % S['h'][t])]
    for i, (k, v) in enumerate(rows):
        y = BOT_Y + 180 + i * 40
        put(img, k, 30, y, 0.75, GREY, 2)
        put(img, v, 330, y, 0.9, WHITE, 2, 'r')
    if shown is not None:                                  # trainer checklist
        rep = reps[shown]
        put(img, 'TRAINER CHECKLIST', 560, BOT_Y + 38, 0.7, GREY, 2)
        for i, it in enumerate(rep['items']):
            y = BOT_Y + 75 + i * 30
            known = it['passed'] is not None and t >= _eval_frame(rep, it['at'])
            if not known:
                cv2.circle(img, (575, y - 8), 8, GREY, 2, cv2.LINE_AA)
                put(img, it['label'], 600, y, 0.62, GREY, 1)
            else:
                c = CYAN if it['passed'] else PINK
                cv2.circle(img, (575, y - 8), 8, c, -1, cv2.LINE_AA)
                put(img, it['label'], 600, y, 0.62, WHITE, 1)
    gx0, gx1, gy0, gy1 = 30, W - 30, BOT_Y + 330, BOT_Y + 430       # height graph
    cv2.rectangle(img, (gx0, gy0), (gx1, gy1), (40, 38, 34), -1)
    put(img, '%s (cm)' % result.get('signal_label', 'WEIGHT HEIGHT'), gx0 + 8, gy0 + 22, 0.55, GREY, 1)
    xs = np.linspace(gx0, gx1, min(len(graph), gx1 - gx0)).astype(int)
    idx = np.linspace(0, len(graph) - 1, len(xs)).astype(int)
    ys = gy1 - 8 - (graph[idx] - gmin) / max(gmax - gmin, 1e-6) * (gy1 - gy0 - 36)
    cv2.polylines(img, [np.stack([xs, ys.astype(int)], 1)], False, CYAN, 2, cv2.LINE_AA)
    mx = int(gx0 + t / max(len(graph) - 1, 1) * (gx1 - gx0))
    cv2.line(img, (mx, gy0), (mx, gy1), PINK, 2)
    if shown is not None:                                  # per-rep numbers
        rep = reps[shown]
        m = rep['metrics']
        lift_end = rep['t_mid'] if rep['start'] == 'bottom' else rep['t1']
        lower_end = rep['t1'] if rep['start'] == 'bottom' else rep['t_mid']
        parts = [('LIFT', '%.1fs' % m['lift_s'] if t >= lift_end else '..'),
                 ('LOWER', '%.1fs' % m['lower_s'] if t >= lower_end else '..'),
                 ('PEAK', '%.2f m/s' % m['peak_speed_ms'] if t >= lift_end else '..'),
                 ('AVG', '%.2f m/s' % m['avg_speed_ms'] if t >= lift_end else '..')]
        for i, (k, v) in enumerate(parts):
            x = 30 + i * 255
            put(img, k, x, BOT_Y + 462, 0.6, GREY, 1)
            put(img, v, x, BOT_Y + 500, 1.0, WHITE, 2)
    y0 = BOT_Y + 525
    if cur is not None or (shown is not None and t <= reps[shown]['t1'] + int(0.5 * fps)):
        rep = reps[shown]
        fix = rep['top_fix']
        cv2.rectangle(img, (20, y0), (W - 20, H - 20), PINK if fix else CYAN, -1)
        text = fix if fix else 'GOOD REP - keep it up'
        for i, line in enumerate(_wrap(text, 34)[:3]):
            put(img, line, W // 2, y0 + 62 + i * 58, 1.25, (20, 20, 20), 3, 'c')
    elif reps and t > reps[-1]['t1'] + int(0.5 * fps):         # closing summary
        sm = result['summary']
        cv2.rectangle(img, (20, y0), (W - 20, H - 20), PINK if sm.get('fix_first') else CYAN, -1)
        text = 'SET %s/100. ' % sm['score'] + (('FIX FIRST: ' + sm['fix_first']) if sm.get('fix_first')
                                                else 'Great set, keep it up')
        for i, line in enumerate(_wrap(text, 34)[:3]):
            put(img, line, W // 2, y0 + 62 + i * 58, 1.25, (20, 20, 20), 3, 'c')


def _mux_audio(silent, src, out):
    if shutil.which('ffmpeg'):
        r = subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', silent, '-i', src,
                            '-map', '0:v:0', '-map', '1:a:0?', '-c:v', 'libx264', '-pix_fmt', 'yuv420p',
                            '-c:a', 'aac', '-shortest', out], capture_output=True)
        if r.returncode == 0:
            return
    shutil.copy(silent, out)       # no ffmpeg: keep the (silent) video
