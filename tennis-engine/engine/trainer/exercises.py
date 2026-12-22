'''Exercise presets: what to track, how reps run, and the trainer checklist.

All thresholds are PLACEHOLDERS to be reviewed by a qualified coach. Item kinds:
  ge     higher is better: full marks at >= good, zero at <= bad
  le     lower is better:  full marks at <= good, zero at >= bad
  range  full marks between range[1] and range[2], zero at <= range[0] or >= range[3]
`at` says when during the rep the item can be judged: start, mid (turning point), end.
'''


from .items import item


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


DEADLIFT = [
    item('lockout', 'Full lockout', 'hip_angle_max_deg', 'ge', 'mid', 1.5, good=170, bad=150,
         fix='Stand all the way up: hips open to {v:.0f} deg, aim for {good:.0f}+'),
    item('hips_shoot', 'Hips and chest rise together', 'hip_rise_lead_s', 'le', 'mid', 2.0, good=0.15, bad=0.5,
         fix='Your hips shot up {v:.2f} s before your shoulders: push the floor away, keep it under {good:.2f} s'),
    item('straight_arms', 'Arms stay straight', 'elbow_min_deg', 'ge', 'end', good=165, bad=140,
         fix='Keep your arms straight: elbows bent to {v:.0f} deg, aim for {good:.0f}+'),
    item('bar_close', 'Bar close to the legs', 'bar_ankle_dx_cm', 'le', 'end', 1.5, good=12, bad=25,
         fix='Keep the bar closer to your legs: it drifted {v:.0f} cm from your feet, keep it under {good:.0f}'),
    item('lift_time', 'Lift time', 'lift_s', 'range', 'mid', 0.5, range=(0.4, 0.8, 3.0, 5.0),
         fix_lo='Lift under control: {v:.1f} s up, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Lift a bit faster: {v:.1f} s up, aim for {lo:.1f} to {hi:.1f}'),
    item('lower_time', 'Controlled lowering', 'lower_s', 'ge', 'end', good=1.5, bad=0.7,
         fix='Lower under control: {v:.1f} s down, aim for {good:.1f} s'),
]

ROW = [
    item('hinge', 'Hinge angle held', 'lean_med_deg', 'range', 'start', 1.0, range=(20, 35, 75, 85),
         fix_lo='Hinge forward more: torso at {v:.0f} deg, aim for {lo:.0f} to {hi:.0f}',
         fix_hi='Stand a bit taller: torso at {v:.0f} deg, aim for {lo:.0f} to {hi:.0f}'),
    item('no_swing', 'No torso swing', 'lean_change_max_deg', 'le', 'end', 1.5, good=6, bad=15,
         fix='Stop heaving: torso moved {v:.0f} deg, keep it under {good:.0f}'),
    item('full_stretch', 'Full stretch at the bottom', 'elbow_max_deg', 'ge', 'start', good=160, bad=135,
         fix='Let your arms fully straighten at the bottom: {v:.0f} deg, aim for {good:.0f}+'),
    item('pull_high', 'Elbow pulled back', 'elbow_min_deg', 'le', 'mid', 1.5, good=90, bad=125,
         fix='Pull your elbow further back: {v:.0f} deg, aim for {good:.0f} or less'),
    item('squeeze', 'Squeeze at the top', 'top_hold_s', 'ge', 'mid', 0.5, good=0.4, bad=0.1,
         fix='Squeeze at the top: hold {v:.1f} s, aim for {good:.1f}'),
    item('lower_time', 'Controlled lowering', 'lower_s', 'ge', 'end', good=1.5, bad=0.7,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
]

PULLUP = [
    item('dead_hang', 'Full hang at the bottom', 'elbow_max_deg', 'ge', 'start', good=165, bad=140,
         fix='Hang with straight arms at the bottom: {v:.0f} deg, aim for {good:.0f}+'),
    item('chin_over', 'Chin over the bar', 'nose_above_wrist_cm', 'ge', 'mid', 2.0, good=0, bad=-15,
         fix='Pull higher: your nose got to {v:.0f} cm vs your hands, aim for 0 or above'),
    item('no_kip', 'No kipping', 'hip_move_cm', 'le', 'end', 1.5, good=10, bad=25,
         fix='Stop swinging: hips moved {v:.0f} cm, keep it under {good:.0f}'),
    item('no_swing', 'Body stays vertical', 'lean_change_max_deg', 'le', 'end', good=8, bad=20,
         fix='Keep your body still: it swung {v:.0f} deg, keep it under {good:.0f}'),
    item('lift_time', 'Pull time', 'lift_s', 'range', 'mid', 0.5, range=(0.3, 0.7, 3.0, 5.0),
         fix_lo='Pull under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Pull a bit faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}'),
    item('lower_time', 'Controlled lowering', 'lower_s', 'ge', 'end', good=1.5, bad=0.7,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
]

LUNGE = [
    item('depth', 'Depth', 'knee_min_any_deg', 'le', 'mid', 2.0, good=100, bad=130,
         fix='Go lower: front knee at {v:.0f} deg, aim for {good:.0f} or less'),
    item('upright', 'Upright torso', 'lean_max_deg', 'le', 'mid', 1.5, good=20, bad=40,
         fix='Stay tall: torso leaned {v:.0f} deg, keep it under {good:.0f}'),
    item('steady', 'Steady, no lurching', 'hip_move_cm', 'le', 'end', good=10, bad=25,
         fix='Stay steady: hips drifted {v:.0f} cm sideways, keep it under {good:.0f}'),
    item('descent', 'Controlled descent', 'lower_s', 'ge', 'mid', good=1.2, bad=0.5,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
    item('ascent', 'Ascent time', 'lift_s', 'range', 'end', 0.5, range=(0.3, 0.6, 2.5, 4.0),
         fix_lo='Stand up under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Drive up faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}'),
]

SQUAT_FRONT = [
    item('knees_track', 'Knees track over feet', 'knee_valgus_cm', 'le', 'mid', 2.0, good=1.5, bad=5,
         fix='Push your knees out: they caved in {v:.1f} cm, keep it under {good:.1f}'),
    item('level_hips', 'Hips level', 'hip_tilt_max_deg', 'le', 'mid', 1.0, good=4, bad=10,
         fix='Keep your hips level: they tilted {v:.0f} deg, keep it under {good:.0f}'),
    item('level_shoulders', 'Shoulders level', 'sho_tilt_max_deg', 'le', 'mid', 1.0, good=4, bad=10,
         fix='Keep your shoulders level: they tilted {v:.0f} deg, keep it under {good:.0f}'),
    item('depth', 'Depth', 'hip_below_knee_cm', 'ge', 'mid', 1.5, good=-3, bad=-15,
         fix='Go deeper: hips {v:.0f} cm vs knees, aim for {good:.0f} or below'),
    item('descent', 'Controlled descent', 'lower_s', 'ge', 'mid', good=1.5, bad=0.6,
         fix='Lower slower: {v:.1f} s down, aim for {good:.1f} s'),
]

LATERAL_RAISE = [
    item('height', 'Raise to shoulder height', 'wrist_above_shoulder_cm', 'range', 'mid', 1.5,
         range=(-15, -5, 8, 20),
         fix_lo='Raise higher: hands reached {v:.0f} cm vs your shoulders, aim for {lo:.0f} to {hi:.0f}',
         fix_hi='Do not go above shoulder height: {v:.0f} cm, aim for {lo:.0f} to {hi:.0f}'),
    item('soft_elbows', 'Arms nearly straight', 'elbow_min_deg', 'ge', 'end', good=150, bad=115,
         fix='Keep your arms longer: elbows bent to {v:.0f} deg, aim for {good:.0f}+'),
    item('no_shrug', 'Shoulders stay down', 'shoulder_rise_cm', 'le', 'mid', 1.0, good=2, bad=6,
         fix='Keep your shoulders down: they rose {v:.1f} cm, keep it under {good:.1f}'),
    item('no_swing', 'No body swing', 'lean_change_max_deg', 'le', 'end', 1.5, good=4, bad=12,
         fix='Stop swinging: body moved {v:.0f} deg, keep it under {good:.0f}'),
    item('lift_time', 'Raise time', 'lift_s', 'range', 'mid', 0.5, range=(0.3, 0.8, 2.5, 4.0),
         fix_lo='Raise under control: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}',
         fix_hi='Raise a bit faster: {v:.1f} s, aim for {lo:.1f} to {hi:.1f}'),
    item('lower_time', 'Controlled lowering', 'lower_s', 'ge', 'end', good=2.0, bad=1.0,
         fix='Lower slower: {v:.1f} s down, aim for {good:.0f} s'),
]

PRESETS = {
    'curl':   dict(name='curl', label='BICEP CURL', joint='wri', start='bottom',
                   min_range_cm=15, min_gap_s=1.5, view='side', items=CURL),
    'squat':  dict(name='squat', label='SQUAT', joint='sho', start='top',
                   min_range_cm=20, min_gap_s=1.5, view='side', items=SQUAT),
    'squat_front': dict(name='squat_front', label='SQUAT (FRONT VIEW)', joint='sho', start='top',
                   min_range_cm=20, min_gap_s=1.5, view='front', items=SQUAT_FRONT),
    'pushup': dict(name='pushup', label='PUSH-UP', joint='sho', start='top',
                   min_range_cm=8, min_gap_s=1.0, view='side', items=PUSHUP),
    'press':  dict(name='press', label='OVERHEAD PRESS', joint='wri', start='bottom',
                   min_range_cm=25, min_gap_s=1.5, view='side', items=PRESS),
    'deadlift': dict(name='deadlift', label='DEADLIFT / RDL', joint='wri', start='auto',
                   min_range_cm=30, min_gap_s=2.0, view='side', items=DEADLIFT),
    'row':    dict(name='row', label='BENT-OVER ROW', joint='wri', start='auto',
                   min_range_cm=10, min_gap_s=1.5, view='side', items=ROW),
    'pullup': dict(name='pullup', label='PULL-UP', joint='sho', start='bottom',
                   min_range_cm=15, min_gap_s=1.5, view='side', items=PULLUP),
    'lunge':  dict(name='lunge', label='LUNGE (STATIONARY)', joint='hip', start='top',
                   min_range_cm=10, min_gap_s=1.5, view='side', items=LUNGE),
    'lateral_raise': dict(name='lateral_raise', label='LATERAL RAISE', joint='wri', start='bottom',
                   min_range_cm=25, min_gap_s=1.5, view='front', items=LATERAL_RAISE),
}


def with_overrides(overrides=None, base=None):
    '''Return a copy of the presets with your own parameters applied. Example:
    {'curl': {'min_range_cm': 12, 'items': {'no_swing': {'good': 3, 'bad': 10}}}}
    Any preset field can be changed; under 'items' give an item id and the fields to change
    (good, bad, range, weight, fix, ...).'''
    import copy
    out = copy.deepcopy(base or PRESETS)
    for ex, patch in (overrides or {}).items():
        if ex not in out:
            raise KeyError('unknown exercise in overrides: ' + ex)
        for k, v in patch.items():
            if k != 'items':
                out[ex][k] = v
                continue
            by = {it['id']: it for it in out[ex]['items']}
            for iid, fields in v.items():
                if iid not in by:
                    raise KeyError('unknown item %s for %s (have %s)' % (iid, ex, sorted(by)))
                by[iid].update(fields)
    return out


def load_overrides(path):
    import json
    return json.load(open(path))


for _p in PRESETS.values():
    _p.setdefault('tier', 'A')

from .exercises_b import PRESETS_B  # noqa: E402  (Tier B starter configs, defined in exercises_b.py)
PRESETS.update(PRESETS_B)
