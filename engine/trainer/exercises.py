'''Exercise presets: what to track, how reps run, and the trainer checklist.

All thresholds are PLACEHOLDERS to be reviewed by a qualified coach. Item kinds:
  ge     higher is better: full marks at >= good, zero at <= bad
  le     lower is better:  full marks at <= good, zero at >= bad
  range  full marks between range[1] and range[2], zero at <= range[0] or >= range[3]
`at` says when during the rep the item can be judged: start, mid (turning point), end.
'''


def item(id, label, metric, kind, at, weight=1.0, fix='', **thr):
    return dict(id=id, label=label, metric=metric, kind=kind, at=at, weight=weight, fix=fix, **thr)


CURL = [
    item('extension', 'Full extension at bottom', 'elbow_max_deg', 'ge', 'start', good=160, bad=135,
         fix='Straighten your arm fully at the bottom: {v:.0f} deg, aim for {good:.0f}+'),
    item('full_curl', 'Full curl at top', 'elbow_min_deg', 'le', 'mid', good=50, bad=80,
         fix='Curl higher: elbow at {v:.0f} deg, aim for {good:.0f} or less'),
    item('elbow_pinned', 'Elbow pinned', 'elbow_travel_cm', 'le', 'end', 1.5, good=5, bad=15,
         fix='Pin your elbow to your side: it drifted {v:.0f} cm, keep it under {good:.0f}'),
    item('no_swing', 'No torso swing', 'lean_change_max_deg', 'le', 'end', 1.5, good=4, bad=12,
         fix='Stop swinging: torso moved {v:.0f} deg, keep it under {good:.0f}'),
    item('shoulder_down', 'Shoulder stays down', 'shoulder_rise_cm', 'le', 'mid', good=1.5, bad=5,
         fix='Keep your shoulder down: it rose {v:.1f} cm, keep it under {good:.1f}'),
    item('lift_time', 'Lift time', 'lift_s', 'range', 'mid', 0.5, range=(0.3, 0.8, 2.5, 4.0),
         fix_lo='Lift under control: {v:.1f} s up, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Lift a bit faster: {v:.1f} s up, aim for {lo:.1f} to {hi:.1f}'),
    item('squeeze', 'Squeeze at top', 'top_hold_s', 'ge', 'mid', 0.5, good=0.6, bad=0.2,
         fix='Squeeze at the top: hold {v:.1f} s, aim for {good:.1f}'),
    item('lower_time', 'Lowering time', 'lower_s', 'ge', 'end', 1.5, good=2.0, bad=1.0,
         fix='Lower slower: {v:.1f} s down, aim for {good:.0f} s'),
]

SQUAT = [
    item('depth', 'Depth', 'hip_below_knee_cm', 'ge', 'mid', 2.0, good=0, bad=-10,
         fix='Go deeper: hips {v:.0f} cm vs knees, aim for 0 or below'),
    item('torso', 'Torso angle', 'lean_max_deg', 'le', 'mid', 1.5, good=45, bad=70,
         fix='Keep your chest up: torso leaned {v:.0f} deg, keep it under {good:.0f}'),
    item('knee_bend', 'Knee bend', 'knee_min_deg', 'le', 'mid', good=100, bad=140,
         fix='Bend your knees more: {v:.0f} deg at the bottom, aim for {good:.0f}'),
    item('descent', 'Controlled descent', 'lower_s', 'ge', 'mid', good=1.5, bad=0.6,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
    item('ascent', 'Ascent time', 'lift_s', 'range', 'end', 0.5, range=(0.3, 0.6, 2.5, 4.0),
         fix_lo='Stand up under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Drive up faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}'),
]

PUSHUP = [
    item('depth', 'Chest depth', 'elbow_min_deg', 'le', 'mid', 2.0, good=90, bad=120,
         fix='Go lower: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
    item('lockout', 'Full lockout', 'elbow_max_deg', 'ge', 'start', good=165, bad=145,
         fix='Fully straighten your arms at the top: {v:.0f} deg, aim for {good:.0f}+'),
    item('body_line', 'Straight body line', 'body_line_min_deg', 'ge', 'end', 2.0, good=165, bad=145,
         fix='Keep your body in one line: hips off by {d:.0f} deg'),
    item('descent', 'Controlled descent', 'lower_s', 'ge', 'mid', good=1.0, bad=0.4,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
    item('press_time', 'Press time', 'lift_s', 'range', 'end', 0.5, range=(0.2, 0.5, 2.0, 3.5),
         fix_lo='Press up under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Press up faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}'),
]

PRESS = [
    item('lockout', 'Full lockout', 'elbow_max_deg', 'ge', 'mid', 2.0, good=165, bad=145,
         fix='Press all the way up: elbows at {v:.0f} deg, aim for {good:.0f}+'),
    item('start_rack', 'Starting position', 'elbow_min_deg', 'le', 'start', good=80, bad=110,
         fix='Start with the weight at shoulder height: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
    item('no_lean_back', 'No leaning back', 'lean_change_max_deg', 'le', 'end', 1.5, good=5, bad=15,
         fix='Stay tall: you leaned {v:.0f} deg, keep it under {good:.0f}'),
    item('no_leg_drive', 'Legs stay still', 'knee_min_deg', 'ge', 'end', good=165, bad=145,
         fix='Keep your legs still: knees bent to {v:.0f} deg, aim for {good:.0f}+'),
    item('press_time', 'Press time', 'lift_s', 'range', 'mid', 0.5, range=(0.3, 0.7, 2.5, 4.0),
         fix_lo='Press under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Press a bit faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}'),
    item('lower_time', 'Lowering time', 'lower_s', 'ge', 'end', good=1.5, bad=0.7,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
]

PRESETS = {
    'curl':   dict(name='curl', label='BICEP CURL', joint='wri', start='bottom',
                   min_range_cm=15, min_gap_s=1.5, view='side', items=CURL),
    'squat':  dict(name='squat', label='SQUAT', joint='sho', start='top',
                   min_range_cm=20, min_gap_s=1.5, view='side', items=SQUAT),
    'pushup': dict(name='pushup', label='PUSH-UP', joint='sho', start='top',
                   min_range_cm=8, min_gap_s=1.0, view='side', items=PUSHUP),
    'press':  dict(name='press', label='OVERHEAD PRESS', joint='wri', start='bottom',
                   min_range_cm=25, min_gap_s=1.5, view='side', items=PRESS),
}
