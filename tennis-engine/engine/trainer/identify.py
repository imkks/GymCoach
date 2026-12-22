'''Rule-based exercise and camera-view identification from the skeleton.
Simple on purpose and easy to override: pass exercise= to analyze_workout, or let the user
confirm the guess in the app. The returned features show why a choice was made.'''
import numpy as np
from ..schema import KP
from ..angles import angle, trunk_lean, pick_side, joint
from ..geometry import clip_stats
from ..preflight import view_check


def _rng(x):
    x = x[np.isfinite(x)]
    return float(np.percentile(x, 95) - np.percentile(x, 5)) if len(x) else 0.0


def exercise_features(tr):
    xy = tr.xy
    side = pick_side(tr.conf)
    L = clip_stats(xy)['L']
    sho, elb, wri = joint(xy, side, 'sho'), joint(xy, side, 'elb'), joint(xy, side, 'wri')
    hip, knee, ank = joint(xy, side, 'hip'), joint(xy, side, 'knee'), joint(xy, side, 'ank')
    elbow = angle(sho, elb, wri)
    f = dict(
        elbow_rng=_rng(elbow),
        elbow_med=float(np.nanmedian(elbow)),
        knee_rng=_rng(angle(hip, knee, ank)),
        hip_ang_rng=_rng(angle(sho, hip, knee)),
        hip_travel=_rng(hip[:, 1]) / L,
        sho_travel=_rng(sho[:, 1]) / L,
        wrist_travel=_rng(wri[:, 1]) / L,
        lean_med=float(np.nanmedian(trunk_lean(xy))),
        wrist_above_head=float(np.mean(wri[:, 1] < xy[:, KP['nose'], 1])),
        ankle_sep=float(np.nanmedian(np.abs(xy[:, KP['l_ank'], 0] - xy[:, KP['r_ank'], 0])) / L),
    )
    view, ratio = view_check(tr)
    return f, side, view, ratio


def identify_exercise(tr):
    f, side, view, ratio = exercise_features(tr)
    if f['lean_med'] > 50 and f['elbow_rng'] > 40 and f['wrist_travel'] < 0.3:
        name, why = 'pushup', 'body is near horizontal, the hands stay put and the elbows bend'
    elif f['wrist_above_head'] > 0.5 and f['sho_travel'] > 0.25 and f['knee_rng'] < 50:
        name, why = 'pullup', 'hands stay above the head while the body moves up and down'
    elif view == 'front' and f['hip_travel'] > 0.35 and f['elbow_rng'] < 40 and f['wrist_above_head'] < 0.2:
        name, why = 'squat_front', 'front view and the hips drop (knee angles are foreshortened from the front)'
    elif f['knee_rng'] > 40 and f['hip_travel'] > 0.25 and f['ankle_sep'] > 0.5:
        name, why = 'lunge', 'knees bend, hips drop and the feet are far apart'
    elif f['knee_rng'] > 50 and f['hip_travel'] > 0.35 and f['knee_rng'] >= 0.9 * f['hip_ang_rng']:
        name, why = 'squat', 'knees bend at least as much as the hips and the hips drop'
    elif f['hip_ang_rng'] > 45 and f['elbow_med'] > 150 and f['wrist_travel'] > 0.5:
        name, why = 'deadlift', 'hips hinge a lot with straight arms and the hands travel far'
    elif f['lean_med'] > 25 and f['elbow_rng'] > 45 and f['knee_rng'] < 40:
        name, why = 'row', 'torso stays bent forward while the elbows bend and straighten'
    elif f['elbow_rng'] > 50 and f['knee_rng'] < 30 and f['wrist_above_head'] > 0.15:
        name, why = 'press', 'elbows bend, hands go above the head, legs stay straight'
    elif f['elbow_rng'] > 50 and f['knee_rng'] < 30:
        name, why = 'curl', 'elbows bend a lot, legs and hips stay still'
    elif (f['elbow_rng'] < 35 and f['elbow_med'] > 150 and f['knee_rng'] < 30 and f['hip_ang_rng'] < 30
          and f['wrist_travel'] > 0.5):
        name, why = 'lateral_raise', 'arms stay nearly straight while the hands travel up and down'
    else:
        name, why = 'unknown', 'no clear pattern'
    return dict(name=name, reason=why, view=view, view_ratio=ratio, side=side, features=f)
