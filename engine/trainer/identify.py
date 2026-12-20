'''Rule-based exercise and camera-view identification from the skeleton.
Simple on purpose: pass exercise= to analyze_workout to override it.'''
import numpy as np
from ..schema import KP
from ..angles import angle, trunk_lean, pick_side, joint
from ..geometry import clip_stats
from ..preflight import view_check


def _rng(x):
    x = x[np.isfinite(x)]
    return float(np.percentile(x, 95) - np.percentile(x, 5)) if len(x) else 0.0


def identify_exercise(tr):
    xy = tr.xy
    side = pick_side(tr.conf)
    L = clip_stats(xy)['L']
    sho, elb, wri = joint(xy, side, 'sho'), joint(xy, side, 'elb'), joint(xy, side, 'wri')
    hip, knee, ank = joint(xy, side, 'hip'), joint(xy, side, 'knee'), joint(xy, side, 'ank')
    elbow_rng = _rng(angle(sho, elb, wri))
    knee_rng = _rng(angle(hip, knee, ank))
    hip_travel = _rng(hip[:, 1]) / L
    lean_med = float(np.nanmedian(trunk_lean(xy)))
    wrist_above_head = float(np.mean(wri[:, 1] < xy[:, KP['nose'], 1]))
    view, ratio = view_check(tr)
    if lean_med > 60 and elbow_rng > 40:
        name, why = 'pushup', 'body is horizontal and the elbows bend'
    elif knee_rng > 50 and hip_travel > 0.35:
        name, why = 'squat', 'knees bend a lot and the hips travel down'
    elif elbow_rng > 50 and knee_rng < 30 and wrist_above_head > 0.15:
        name, why = 'press', 'elbows bend and the wrists go above the head, legs stay straight'
    elif elbow_rng > 50 and knee_rng < 30:
        name, why = 'curl', 'elbows bend a lot, legs and hips stay still'
    else:
        name, why = 'unknown', 'no clear pattern'
    return dict(name=name, reason=why, view=view, view_ratio=ratio, side=side,
                elbow_range_deg=elbow_rng, knee_range_deg=knee_rng, hip_travel_tl=hip_travel)
