'''Per-frame series and per-rep metrics, all in real units (cm, degrees, seconds, m/s).'''
import numpy as np
from ..schema import KP
from ..angles import angle, trunk_lean, joint
from .motion import point_height_cm, speed_ms


def _tilt_deg(left, right):
    '''Deviation from horizontal of the line between two points, 0..90 degrees.'''
    d = right - left
    a = np.degrees(np.arctan2(d[:, 1], d[:, 0]))
    return np.abs(((a + 90) % 180) - 90)


def _valgus_cm(xy, side, c):
    '''Front view. Positive = the knee has moved toward the body midline compared with the
    straight line from hip to ankle (knee collapsing inward).'''
    hip, knee, ank = (xy[:, KP[side + '_' + n]] for n in ('hip', 'knee', 'ank'))
    mid_x = xy[:, [KP['l_hip'], KP['r_hip']], 0].mean(axis=1)
    frac = (knee[:, 1] - hip[:, 1]) / (ank[:, 1] - hip[:, 1] + 1e-9)
    line_x = hip[:, 0] + frac * (ank[:, 0] - hip[:, 0])
    inward = np.sign(mid_x - ank[:, 0])
    return (knee[:, 0] - line_x) * inward * c


def build_series(tr, calib, side, joint_name, base_s=0.5, signal='height'):
    '''Frame-by-frame signals. Baselines (start lean, start hip position) come from the
    first base_s seconds, so start the clip in the set-up position.'''
    xy, fps, c = tr.xy, tr.meta.fps, calib.cm_per_px
    hip, sho, elb = joint(xy, side, 'hip'), joint(xy, side, 'sho'), joint(xy, side, 'elb')
    wri, knee, ank = joint(xy, side, 'wri'), joint(xy, side, 'knee'), joint(xy, side, 'ank')
    n = max(3, int(base_s * fps))
    if signal == 'wrist_sep':                        # front view: distance between the wrists (fly, pec movements)
        h = np.abs(xy[:, KP['l_wri'], 0] - xy[:, KP['r_wri'], 0]) * c
    elif signal == 'wrist_reach':                    # side view: how far the wrist is in front of the shoulder (face pull)
        h = np.abs(wri[:, 0] - sho[:, 0]) * c
    else:
        h = point_height_cm(tr, calib, joint_name, side)
    lean = trunk_lean(xy)
    sho_hip_dy = (hip[:, 1] - sho[:, 1]) * c
    hip_x = hip[:, 0] * c
    knee_l = angle(xy[:, KP['l_hip']], xy[:, KP['l_knee']], xy[:, KP['l_ank']])
    knee_r = angle(xy[:, KP['r_hip']], xy[:, KP['r_knee']], xy[:, KP['r_ank']])
    S = dict(
        h=h,
        speed=speed_ms(h, fps),
        elbow=angle(sho, elb, wri),
        knee=angle(hip, knee, ank),
        knee_any=np.minimum(knee_l, knee_r),
        hip_angle=angle(sho, hip, knee),
        body_line=angle(sho, hip, ank),
        lean=lean,
        lean_change=lean - np.nanmedian(lean[:n]),
        sho_hip_dy=sho_hip_dy,
        sho_dy0=float(np.nanmedian(sho_hip_dy[:n])),
        hip_dx=hip_x - np.nanmedian(hip_x[:n]),
        elbow_rel=(elb - hip) * c,
        hip_below_knee=(hip[:, 1] - knee[:, 1]) * c,
        sho_h=point_height_cm(tr, calib, 'sho', side),
        hip_h=point_height_cm(tr, calib, 'hip', side),
        wri_h=point_height_cm(tr, calib, 'wri', side),
        nose_h=point_height_cm(tr, calib, 'nose', side),
        elb_h=point_height_cm(tr, calib, 'elb', side),
        ank_h=point_height_cm(tr, calib, 'ank', side),
        wri_ank_dx=(wri[:, 0] - ank[:, 0]) * c,
        valgus=np.maximum(_valgus_cm(xy, 'l', c), _valgus_cm(xy, 'r', c)),
        hip_tilt=_tilt_deg(xy[:, KP['l_hip']], xy[:, KP['r_hip']]),
        sho_tilt=_tilt_deg(xy[:, KP['l_sho']], xy[:, KP['r_sho']]),
    )
    return S


def _t50(x, lo, hi):
    '''First frame in [lo, hi] where x has covered half of its change over that span.'''
    seg = x[lo:hi + 1]
    total = seg[-1] - seg[0]
    if abs(total) < 1e-6:
        return None
    p = (seg - seg[0]) / total
    idx = np.nonzero(p >= 0.5)[0]
    return lo + int(idx[0]) if len(idx) else None


def rep_metrics(S, rep, fps):
    a, m, b = rep.t0, rep.t_mid, rep.t1
    pad = int(0.4 * fps)                # range metrics also look at the rest positions around the rep,
    lo, hi = max(rep.e0, a - pad), min(rep.e1, b + pad)     # but never reach into the neighbouring rep
    sl = slice(lo, hi + 1)
    h = S['h']
    iv = lo + int(np.argmin(h[sl]))                       # lowest point of the rep
    if rep.start == 'bottom':
        lift, lower = (a, m), (m, b)
    else:
        lower, lift = (a, m), (m, b)
    lift_s, lower_s = (lift[1] - lift[0]) / fps, (lower[1] - lower[0]) / fps
    hold_s = (rep.hold[1] - rep.hold[0] + 1) / fps
    er = S['elbow_rel'][sl]
    sp = S['speed'][lift[0]:lift[1] + 1]
    gain_m = (h[lift[1]] - h[lift[0]]) / 100.0
    lead = float('nan')                                   # hips shooting up before the shoulders (deadlift)
    if lift[1] - lift[0] >= 3 and np.ptp(S['hip_h'][lift[0]:lift[1] + 1]) > 5:
        th, ts = _t50(S['hip_h'], *lift), _t50(S['sho_h'], *lift)
        if th is not None and ts is not None:
            lead = (ts - th) / fps
    return dict(
        elbow_max_deg=float(np.max(S['elbow'][sl])),
        elbow_min_deg=float(np.min(S['elbow'][sl])),
        knee_min_deg=float(np.min(S['knee'][sl])),
        knee_min_any_deg=float(np.min(S['knee_any'][sl])),
        hip_angle_max_deg=float(np.max(S['hip_angle'][sl])),
        hip_angle_min_deg=float(np.min(S['hip_angle'][sl])),
        body_line_min_deg=float(np.min(S['body_line'][sl])),
        lean_max_deg=float(np.max(S['lean'][sl])),
        lean_med_deg=float(np.median(S['lean'][sl])),
        lean_change_max_deg=float(np.max(np.abs(S['lean_change'][sl]))),
        shoulder_rise_cm=float(max(0.0, np.max(S['sho_hip_dy'][sl] - S['sho_dy0']))),
        elbow_travel_cm=float(np.max(np.linalg.norm(er - er[0], axis=1))),
        hip_move_cm=float(np.max(np.abs(S['hip_dx'][sl]))),
        hip_below_knee_cm=float(S['hip_below_knee'][iv]),
        bar_ankle_dx_cm=float(np.max(np.abs(S['wri_ank_dx'][sl]))),
        hip_rise_lead_s=lead,
        wrist_above_shoulder_cm=float(np.max(S['wri_h'][sl] - S['sho_h'][sl])),
        elbow_above_shoulder_cm=float(S['elb_h'][m] - S['sho_h'][m]),      # at the turning point
        ankle_above_hip_cm=float(np.max(S['ank_h'][sl] - S['hip_h'][sl])),
        body_line_mean_deg=float(np.mean(S['body_line'][sl])),
        nose_above_wrist_cm=float(np.max(S['nose_h'][sl] - S['wri_h'][sl])),
        knee_valgus_cm=float(max(0.0, np.max(S['valgus'][sl]))),
        hip_tilt_max_deg=float(np.max(S['hip_tilt'][sl])),
        sho_tilt_max_deg=float(np.max(S['sho_tilt'][sl])),
        rom_cm=float(np.ptp(h[sl])),
        lift_s=lift_s,
        lower_s=lower_s,
        top_hold_s=hold_s if rep.start == 'bottom' else float('nan'),
        bottom_hold_s=hold_s if rep.start == 'top' else float('nan'),
        peak_speed_ms=float(np.max(sp)),
        avg_speed_ms=float(gain_m / lift_s) if lift_s > 0 else float('nan'),
    )
