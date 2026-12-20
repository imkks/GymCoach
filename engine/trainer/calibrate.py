'''Convert pixels to real units from the person's height.

The pose models give no head-top or floor point, so the standing height is
estimated from the nose-to-ankle distance using standard body proportions
(nose is about 0.93 H above the floor, ankle joint about 0.04 H). Expect an
error of a few percent. For better accuracy pass cm_per_px measured from a
known object, or film the person standing fully in view for a moment.
'''
from dataclasses import dataclass
import numpy as np
from ..schema import KP

NOSE_TO_ANKLE_FRAC = 0.89
ANKLE_HEIGHT_FRAC = 0.04


@dataclass
class Calibration:
    cm_per_px: float
    floor_y: float        # image y (pixels) of the floor under the person
    height_px: float
    height_cm: float
    n_frames: int         # frames used for the estimate
    method: str           # 'height' or 'manual'


def calibrate(tr, height_cm, min_conf=0.3, cm_per_px=None):
    xy, conf = tr.xy, tr.conf
    nose = xy[:, KP['nose']]
    ank = xy[:, [KP['l_ank'], KP['r_ank']]].mean(axis=1)
    ok = ((conf[:, KP['nose']] >= min_conf) &
          (conf[:, [KP['l_ank'], KP['r_ank']]].min(axis=1) >= min_conf) &
          np.isfinite(nose).all(axis=1) & np.isfinite(ank).all(axis=1))
    if ok.sum() < 5:
        raise ValueError('Not enough frames with head and feet visible to calibrate. '
                         'Film the whole body, head to feet, for at least a moment.')
    ext = np.linalg.norm(ank - nose, axis=1)       # Euclidean, so it also works lying down
    top = np.percentile(ext[ok], 90)
    stand = ok & (ext >= 0.95 * top)
    height_px = float(np.median(ext[stand]) / NOSE_TO_ANKLE_FRAC)
    floor_y = float(np.median(ank[stand, 1]) + ANKLE_HEIGHT_FRAC * height_px)
    if cm_per_px is not None:
        return Calibration(float(cm_per_px), floor_y, height_px, height_px * cm_per_px,
                           int(stand.sum()), 'manual')
    return Calibration(height_cm / height_px, floor_y, height_px, float(height_cm),
                       int(stand.sum()), 'height')
