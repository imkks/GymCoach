'''Convert pixels to real units from the person's height.

The pose models give no head-top or floor point, so height is estimated from the length of the
body chain nose-shoulder-hip-knee-ankle measured on the skeleton and standard body proportions
(neck 0.112 H + torso 0.288 H + thigh 0.245 H + shank 0.246 H = 0.891 H; the ankle joint is about
0.04 H above the floor). Segment lengths do not change when you bend, so this works in any posture
(hinging, hanging, in a plank), not only standing. Expect an error of a few percent, more if the
camera is not square to you. For better accuracy pass cm_per_px measured from a known object.
'''
from dataclasses import dataclass
import numpy as np
from ..schema import KP

CHAIN_FRAC = 0.891
ANKLE_HEIGHT_FRAC = 0.04


@dataclass
class Calibration:
    cm_per_px: float
    floor_y: float        # image y (pixels) of the floor under the person
    height_px: float
    height_cm: float
    n_frames: int         # frames used for the estimate
    method: str           # 'height' or 'manual'
    upright: bool = True  # informational: was the person upright in the frames used


def _chain_px(xy):
    out = []
    for s in ('l', 'r'):
        pts = [xy[:, KP['nose']]] + [xy[:, KP[s + '_' + n]] for n in ('sho', 'hip', 'knee', 'ank')]
        out.append(sum(np.linalg.norm(pts[i + 1] - pts[i], axis=1) for i in range(4)))
    return np.nanmean(np.stack(out), axis=0)


def calibrate(tr, height_cm, min_conf=0.3, cm_per_px=None):
    xy, conf = tr.xy, tr.conf
    idx = [KP[n] for n in ('nose', 'l_sho', 'r_sho', 'l_hip', 'r_hip', 'l_knee', 'r_knee', 'l_ank', 'r_ank')]
    ok = (conf[:, idx] >= min_conf).all(axis=1) & np.isfinite(xy[:, idx]).all(axis=(1, 2))
    if ok.sum() < 5:
        raise ValueError('Not enough frames with the whole body visible to calibrate. '
                         'Film the whole body, head to feet, for at least a moment.')
    chain = _chain_px(xy)
    use = ok & (chain >= 0.97 * np.percentile(chain[ok], 90))     # frames where the limbs are in the image plane
    height_px = float(np.median(chain[use]) / CHAIN_FRAC)
    ank_y = xy[:, [KP['l_ank'], KP['r_ank']], 1].mean(axis=1)
    floor_y = float(np.percentile(ank_y[ok], 75) + ANKLE_HEIGHT_FRAC * height_px)
    sho = xy[:, [KP['l_sho'], KP['r_sho']]].mean(axis=1)
    hip = xy[:, [KP['l_hip'], KP['r_hip']]].mean(axis=1)
    d = (sho - hip)[use]
    upright = bool(np.median(np.degrees(np.arctan2(np.abs(d[:, 0]), -d[:, 1]))) < 25)
    if cm_per_px is not None:
        return Calibration(float(cm_per_px), floor_y, height_px, height_px * cm_per_px,
                           int(use.sum()), 'manual', upright)
    return Calibration(height_cm / height_px, floor_y, height_px, float(height_cm),
                       int(use.sum()), 'height', upright)
