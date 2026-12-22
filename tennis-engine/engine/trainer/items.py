def item(id, label, metric, kind, at, weight=1.0, fix='', **thr):
    '''One checklist item. kind: ge (higher better), le (lower better), range (plateau between range[1] and range[2]).
    at: when it can be judged: start, mid (turning point) or end of the rep.'''
    return dict(id=id, label=label, metric=metric, kind=kind, at=at, weight=weight, fix=fix, **thr)


def lower_ctrl(good=1.5, bad=0.7, at='end', w=1.0, label='Controlled lowering', metric='lower_s', word='Lower'):
    return item('lower_time', label, metric, 'ge', at, w, good=good, bad=bad,
                fix=word + ' slower: {v:.1f} s, aim for {good:.1f} s')


def lift_win(lo_bad, lo_good, hi_good, hi_bad, at='mid', w=0.5, label='Lift time', word='Lift', metric='lift_s'):
    return item('lift_time', label, metric, 'range', at, w, range=(lo_bad, lo_good, hi_good, hi_bad),
                fix_lo=word + ' under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
                fix_hi=word + ' a bit faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}')


def no_swing(good=5, bad=14, at='end', w=1.5, label='No body swing'):
    return item('no_swing', label, 'lean_change_max_deg', 'le', at, w, good=good, bad=bad,
                fix='Stop swinging: your body moved {v:.0f} deg, keep it under {good:.0f}')


def lockout(good=165, bad=145, at='mid', w=1.5, label='Full lockout'):
    return item('lockout', label, 'elbow_max_deg', 'ge', at, w, good=good, bad=bad,
                fix='Finish with straight arms: elbows at {v:.0f} deg, aim for {good:.0f}+')
