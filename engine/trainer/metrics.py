'''Per-frame series and per-rep metrics, all in real units (cm, degrees, seconds, m/s).'''
import numpy as np
from ..schema import KP
from ..angles import angle, trunk_lean, joint
from .motion import point_height_cm, speed_ms


def build_series(tr, calib, side, joint_name, base_s=0.5):
    '''Frame-by-frame signals. Baselines (start lean, start hip position) come from the
    first base_s seconds, so start the clip in the set-up position.'''
    xy, fps, c = tr.xy, tr.meta.fps, calib.cm_per_px
    hip, sho, elb = joint(xy, side, 'hip'), joint(xy, side, 'sho'), joint(xy, side, 'elb')
    wri, knee, ank = joint(xy, side, 'wri'), joint(xy, side, 'knee'), joint(xy, side, 'ank')
    n = max(3, int(base_s * fps))
    h = point_height_cm(tr, calib, joint_name, side)
    lean = trunk_lean(xy)
    sho_hip_dy = (hip[:, 1] - sho[:, 1]) * c
    hip_x = hip[:, 0] * c
    S = dict(
        h=h,
        speed=speed_ms(h, fps),
        elbow=angle(sho, elb, wri),
        knee=angle(hip, knee, ank),
        body_line=angle(sho, hip, ank),
        lean=lean,
        lean_change=lean - np.nanmedian(lean[:n]),
        sho_hip_dy=sho_hip_dy,
        sho_dy0=float(np.nanmedian(sho_hip_dy[:n])),
        hip_dx=hip_x - np.nanmedian(hip_x[:n]),
        elbow_rel=(elb - hip) * c,
        hip_below_knee=(hip[:, 1] - knee[:, 1]) * c,
    )
    return S


def _nmax(arr):
    a = np.asarray(arr, dtype=float)
    return float(np.nanmax(a)) if np.isfinite(a).any() else float('nan')


def _nmin(arr):
    a = np.asarray(arr, dtype=float)
    return float(np.nanmin(a)) if np.isfinite(a).any() else float('nan')


def rep_metrics(S, rep, fps):
    a, m, b = rep.t0, rep.t_mid, rep.t1
    pad = int(0.4 * fps)                # range metrics also look at the rest positions around the rep,
    lo, hi = max(rep.e0, a - pad), min(rep.e1, b + pad)     # but never reach into the neighbouring rep
    sl = slice(lo, hi + 1)
    h = S['h']
    h_sl = h[sl]
    iv = lo + (int(np.nanargmin(h_sl)) if np.isfinite(h_sl).any() else 0)  # lowest point of the rep
    if rep.start == 'bottom':
        lift, lower = (a, m), (m, b)
    else:
        lower, lift = (a, m), (m, b)
    lift_s, lower_s = (lift[1] - lift[0]) / fps, (lower[1] - lower[0]) / fps
    hold_s = (rep.hold[1] - rep.hold[0] + 1) / fps
    er = S['elbow_rel'][sl]
    sp = S['speed'][lift[0]:lift[1] + 1]
    gain_m = (h[lift[1]] - h[lift[0]]) / 100.0
    rom_cm = (_nmax(h_sl) - _nmin(h_sl)) if np.isfinite(h_sl).any() else float('nan')
    return dict(
        elbow_max_deg=_nmax(S['elbow'][sl]),
        elbow_min_deg=_nmin(S['elbow'][sl]),
        knee_min_deg=_nmin(S['knee'][sl]),
        body_line_min_deg=_nmin(S['body_line'][sl]),
        lean_max_deg=_nmax(S['lean'][sl]),
        lean_change_max_deg=_nmax(np.abs(S['lean_change'][sl])),
        shoulder_rise_cm=float(max(0.0, _nmax(S['sho_hip_dy'][sl] - S['sho_dy0']))) if np.isfinite(S['sho_hip_dy'][sl]).any() else float('nan'),
        elbow_travel_cm=_nmax(np.linalg.norm(er - er[0], axis=1)),
        hip_move_cm=_nmax(np.abs(S['hip_dx'][sl])),
        hip_below_knee_cm=float(S['hip_below_knee'][iv]),
        rom_cm=rom_cm,
        lift_s=lift_s,
        lower_s=lower_s,
        top_hold_s=hold_s if rep.start == 'bottom' else float('nan'),
        bottom_hold_s=hold_s if rep.start == 'top' else float('nan'),
        peak_speed_ms=_nmax(sp),
        avg_speed_ms=float(gain_m / lift_s) if lift_s > 0 else float('nan'),
    )
