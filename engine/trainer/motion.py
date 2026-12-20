'''Height and speed of the tracked point, rep detection and phase timing.'''
from dataclasses import dataclass
import numpy as np
from scipy.signal import find_peaks, savgol_filter
from ..schema import KP


@dataclass
class Rep:
    t0: int
    t_mid: int
    t1: int
    start: str      # 'bottom': lift first (curl, press). 'top': lower first (squat, push-up).
    hold: tuple     # (lo, hi) frames of the pause around the turning point t_mid
    e0: int = 0     # valley/peak before the rep, middle of the rest pause (for range metrics)
    e1: int = 0     # valley/peak after the rep


def point_height_cm(tr, calib, joint_name, side):
    '''Height of a joint above the floor in cm (y up). joint_name: wri, sho, hip, knee, nose.'''
    if joint_name == 'nose':
        y = tr.xy[:, KP['nose'], 1]
    else:
        y = tr.xy[:, KP[side + '_' + joint_name], 1]
    return (calib.floor_y - y) * calib.cm_per_px


def speed_ms(h_cm, fps):
    '''Vertical speed in m/s, positive = rising.'''
    w = max(5, int(0.25 * fps) | 1)
    h = np.asarray(h_cm) / 100.0
    if len(h) <= w:
        return np.gradient(h) * fps
    return savgol_filter(h, w, 2, deriv=1, delta=1.0 / fps)


def _extrema(h, fps, min_range, min_gap_s):
    dist = max(1, int(min_gap_s * fps / 2))
    pk, _ = find_peaks(h, prominence=min_range, distance=dist)
    vl, _ = find_peaks(-h, prominence=min_range, distance=dist)
    ev = sorted([(int(i), 'p') for i in pk] + [(int(i), 'v') for i in vl])
    out = []
    for i, k in ev:                       # enforce alternation, keep the more extreme one
        if out and out[-1][1] == k:
            j = out[-1][0]
            if (k == 'p' and h[i] > h[j]) or (k == 'v' and h[i] < h[j]):
                out[-1] = (i, k)
        else:
            out.append((i, k))
    if not out:
        return out
    i, k = out[0]                         # find_peaks ignores the clip ends: add them back
    if k == 'p':
        j = int(np.argmin(h[:i + 1]))
        if h[i] - h[j] >= min_range:
            out.insert(0, (j, 'v'))
    else:
        j = int(np.argmax(h[:i + 1]))
        if h[j] - h[i] >= min_range:
            out.insert(0, (j, 'p'))
    i, k = out[-1]
    if k == 'p':
        j = i + int(np.argmin(h[i:]))
        if h[i] - h[j] >= min_range:
            out.append((j, 'v'))
    else:
        j = i + int(np.argmax(h[i:]))
        if h[j] - h[i] >= min_range:
            out.append((j, 'p'))
    return out


def _hold(h, m, a, b, top, frac):
    rng = abs(h[m] - 0.5 * (h[a] + h[b]))
    tol = frac * max(rng, 1e-6)
    ok = (lambda v: v >= h[m] - tol) if top else (lambda v: v <= h[m] + tol)
    lo = m
    while lo > a and ok(h[lo - 1]):
        lo -= 1
    hi = m
    while hi < b and ok(h[hi + 1]):
        hi += 1
    return lo, hi


def _refine(h, a, m, b, tol_frac=0.015, tol_cm=0.8):
    '''Move the rep edges from the middle of a rest pause to where the movement actually
    starts (and ends): the last frame still more than ~1.5% of the range (min 0.8 cm) from rest.'''
    ta = max(tol_frac * abs(h[m] - h[a]), tol_cm)
    tb = max(tol_frac * abs(h[m] - h[b]), tol_cm)
    ia = m
    while ia > a and abs(h[ia] - h[a]) > ta:
        ia -= 1
    ib = m
    while ib < b and abs(h[ib] - h[b]) > tb:
        ib += 1
    return ia, ib


def find_reps(h, fps, start, min_range_cm, min_gap_s, hold_frac=0.04):
    '''Detect every rep from the tracked point's height. start='bottom' means a rep
    runs valley -> peak -> valley (curl, press); start='top' means peak -> valley -> peak
    (squat, push-up).'''
    h = np.nan_to_num(np.asarray(h, dtype=float), nan=float(np.nanmedian(h)))
    ev = _extrema(h, fps, min_range_cm, min_gap_s)
    want = ('v', 'p', 'v') if start == 'bottom' else ('p', 'v', 'p')
    reps = []
    for k in range(len(ev) - 2):
        if tuple(e[1] for e in ev[k:k + 3]) == want:
            a, m, b = ev[k][0], ev[k + 1][0], ev[k + 2][0]
            hold = _hold(h, m, a, b, start == 'bottom', hold_frac)
            ra, rb = _refine(h, a, m, b)
            reps.append(Rep(ra, m, rb, start, hold, a, b))
    return reps
