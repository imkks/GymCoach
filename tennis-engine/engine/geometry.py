import numpy as np
from .schema import KP, FLIP, PoseTrack


def mirror(tr):
    '''Mirror horizontally and swap left/right labels. Used for left-handed players.'''
    xy = tr.xy.copy()
    xy[..., 0] = tr.meta.width - xy[..., 0]
    return PoseTrack(tr.meta, xy[:, FLIP], tr.conf[:, FLIP], tr.valid)


def clip_stats(xy):
    '''Per-clip normalizers: torso length L, upright shoulder width W0, series used by traits.'''
    sho = xy[:, [KP['l_sho'], KP['r_sho']]]
    hip = xy[:, [KP['l_hip'], KP['r_hip']]]
    torso = np.linalg.norm(sho.mean(axis=1) - hip.mean(axis=1), axis=1)
    sho_w = np.abs(sho[:, 1, 0] - sho[:, 0, 0])
    return dict(L=float(np.nanmedian(torso)),
                W0=float(np.nanpercentile(sho_w, 95)),
                sho_w=sho_w,
                hip_x=hip[:, :, 0].mean(axis=1))
