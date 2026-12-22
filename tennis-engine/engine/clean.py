import numpy as np
from scipy.signal import savgol_filter
from .schema import PoseTrack


def clean(tr, cfg):
    '''Drop low-confidence keypoints, fill gaps by interpolation, smooth.'''
    xy = tr.xy.copy()
    xy[tr.conf < cfg.min_conf] = np.nan
    T = len(xy)
    idx = np.arange(T)
    for j in range(xy.shape[1]):
        for c in range(2):
            y = xy[:, j, c]
            ok = ~np.isnan(y)
            if ok.sum() < 5:
                continue
            y = np.interp(idx, idx[ok], y[ok])
            if T > cfg.smooth_window:
                y = savgol_filter(y, cfg.smooth_window, cfg.smooth_poly)
            xy[:, j, c] = y
    return PoseTrack(tr.meta, xy, tr.conf, tr.valid)
