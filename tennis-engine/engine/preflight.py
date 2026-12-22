import numpy as np
from .schema import KP
from .geometry import clip_stats


def view_check(tr, side_max=0.45, front_min=0.7):
    '''Classify the camera view from apparent shoulder width over torso length.
    Placeholder thresholds: tune on real clips.'''
    st = clip_stats(tr.xy)
    ratio = float(np.nanmedian(st['sho_w']) / st['L'])
    view = 'side' if ratio < side_max else ('front' if ratio > front_min else 'diagonal')
    return view, ratio


def body_in_frame(tr, margin=0.03, min_frac=0.95):
    '''Share of frames where ankles and head are inside the frame with a margin.'''
    m = tr.meta
    pts = tr.xy[:, [KP['nose'], KP['l_ank'], KP['r_ank']]]
    inside = ((pts[..., 0] > margin * m.width) & (pts[..., 0] < (1 - margin) * m.width) &
              (pts[..., 1] > margin * m.height) & (pts[..., 1] < (1 - margin) * m.height))
    return float(np.nanmean(inside.all(axis=1))) >= min_frac
