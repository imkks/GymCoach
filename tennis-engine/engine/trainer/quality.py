'''Say so when tracking is unreliable instead of guessing.'''
import numpy as np
from ..schema import KP
from ..preflight import body_in_frame


def quality_report(tr, cfg, side, view, preset, n_reps):
    names = ['sho', 'elb', 'wri', 'hip', 'knee', 'ank']
    idx = [KP[side + '_' + n] for n in names] + [KP['nose']]
    good = (tr.conf[:, idx] >= cfg.min_conf).all(axis=1) & tr.valid
    frac = float(good.mean()) if len(good) else 0.0
    warnings = []
    if frac < 0.9:
        warnings.append('Tracking was unreliable on %d%% of frames (body partly out of frame, '
                        'hidden or too dark). Scores for those moments may be wrong.' % round(100 * (1 - frac)))
    if not body_in_frame(tr):
        warnings.append('Part of the body leaves the frame. Film head to feet.')
    if preset and view != preset['view']:
        warnings.append('Camera looks %s but %s is best filmed from the %s. Angle-based '
                        'checks may be off.' % (view, preset['label'].lower(), preset['view']))
    need = 1 if (preset and preset.get('kind') == 'hold') else 2
    if n_reps < need:
        warnings.append('Fewer than %d reps were detected. Check the exercise and that the clip shows the whole set.' % need)
    return dict(reliable=good, tracked_fraction=frac, warnings=warnings)
