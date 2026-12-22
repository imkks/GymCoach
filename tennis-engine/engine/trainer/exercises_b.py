'''Tier B starter configs: rep counting plus 2-4 basic checks (depth / range / tempo / symmetry).

HONESTY RULE: these are starter configs. Every threshold is a placeholder for a coach to review, and
most have only been checked structurally (the metrics exist and the texts format) and, where a variant of
a tested Tier A movement, on scripted motion. Promote a preset to Tier A only with a validated checklist
and real test clips. Fields not in Tier A: `signal` (height | wrist_sep | wrist_reach), `kind` ('hold' for
timed holds), `signal_label`.
'''
from .items import item, lower_ctrl, lift_win, no_swing, lockout


def P(name, label, joint, start, view, min_range, items, min_gap=1.5, **extra):
    d = dict(name=name, label=label, joint=joint, start=start, view=view,
             min_range_cm=min_range, min_gap_s=min_gap, items=items, tier='B')
    d.update(extra)
    return d


def depth_hip(good, bad, w=2.0):
    return item('depth', 'Depth', 'hip_below_knee_cm', 'ge', 'mid', w, good=good, bad=bad,
                fix='Go deeper: hips {v:.0f} cm vs knees, aim for {good:.0f} or below')


def torso(good, bad, w=1.5, metric='lean_max_deg'):
    return item('torso', 'Torso angle', metric, 'le', 'mid', w, good=good, bad=bad,
                fix='Keep your chest up: torso leaned {v:.0f} deg, keep it under {good:.0f}')


def soft_elbows(good=150, bad=115, at='mid'):
    return item('soft_elbows', 'Arms nearly straight', 'elbow_min_deg', 'ge', at, 1.0, good=good, bad=bad,
                fix='Keep a steady, soft bend in your elbows: bent to {v:.0f} deg, aim for {good:.0f}+')


def stretch(good=160, bad=135, at='start'):
    return item('full_stretch', 'Full stretch', 'elbow_max_deg', 'ge', at, 1.0, good=good, bad=bad,
                fix='Let your arms fully straighten: {v:.0f} deg, aim for {good:.0f}+')


def pull_high(good=90, bad=125, w=1.5):
    return item('pull_high', 'Elbow pulled back', 'elbow_min_deg', 'le', 'mid', w, good=good, bad=bad,
                fix='Pull your elbow further back: {v:.0f} deg, aim for {good:.0f} or less')


def rom(good, bad, label='Range of motion', verb='Go further', w=1.5, at='mid', unit='cm'):
    return item('rom', label, 'rom_cm', 'ge', at, w, good=good, bad=bad,
                fix=verb + ': range was {v:.0f} cm, aim for {good:.0f}+')


def squeeze(good=0.4, bad=0.1, metric='top_hold_s', w=0.5):
    return item('squeeze', 'Pause at the peak', metric, 'ge', 'mid', w, good=good, bad=bad,
                fix='Pause at the peak: {v:.1f} s, aim for {good:.1f} s')


def elbows_still(good=6, bad=15):
    return item('elbow_pinned', 'Elbows stay put', 'elbow_travel_cm', 'le', 'end', 1.5, good=good, bad=bad,
                fix='Keep your elbows still: they moved {v:.0f} cm, keep it under {good:.0f}')


def return_ctrl(good=1.0, bad=0.4, w=1.0, label='Controlled return'):
    return item('return_ctrl', label, 'lift_s', 'ge', 'end', w, good=good, bad=bad,
                fix='Control the way back: {v:.1f} s, aim for {good:.1f} s')


def hip_open(good=165, bad=145, w=2.0, at='mid'):
    return item('lockout', 'Hips fully open', 'hip_angle_max_deg', 'ge', at, w, good=good, bad=bad,
                fix='Finish with your hips fully open: {v:.0f} deg, aim for {good:.0f}+')


def straight_arms(good=165, bad=140):
    return item('straight_arms', 'Arms stay straight', 'elbow_min_deg', 'ge', 'end', 1.0, good=good, bad=bad,
                fix='Keep your arms straight: elbows bent to {v:.0f} deg, aim for {good:.0f}+')


def steady(good=10, bad=25, w=1.0):
    return item('steady', 'Steady, no drifting', 'hip_move_cm', 'le', 'end', w, good=good, bad=bad,
                fix='Stay steady: hips drifted {v:.0f} cm, keep it under {good:.0f}')


PRESETS_B = {
    # ---------------------------------------------------------------- legs
    'front_squat': P('front_squat', 'FRONT SQUAT', 'sho', 'top', 'side', 20,
                     [depth_hip(0, -10), torso(35, 60, 2.0), lower_ctrl(1.5, 0.6, 'mid', 1.0, 'Controlled descent')]),
    'goblet_squat': P('goblet_squat', 'GOBLET SQUAT', 'sho', 'top', 'side', 20,
                      [depth_hip(0, -10), torso(40, 65), lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled descent')]),
    'bulgarian_split_squat': P('bulgarian_split_squat', 'BULGARIAN SPLIT SQUAT', 'hip', 'top', 'side', 10,
                               [item('depth', 'Depth', 'knee_min_any_deg', 'le', 'mid', 2.0, good=100, bad=130,
                                     fix='Go lower: front knee at {v:.0f} deg, aim for {good:.0f} or less'),
                                torso(25, 45, 1.5), steady(10, 25), lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled descent')]),
    'calf_raise': P('calf_raise', 'STANDING CALF RAISE', 'ank', 'bottom', 'side', 3,
                    [rom(6, 2, 'Heel rise', 'Rise higher', 2.0, 'mid'), squeeze(0.3, 0.0),
                     lower_ctrl(1.0, 0.4, 'end'), no_swing(4, 10, 'end', 1.0)], min_gap=1.0),
    # ---------------------------------------------------------------- posterior chain / glutes
    'trap_bar_deadlift': P('trap_bar_deadlift', 'TRAP-BAR DEADLIFT', 'wri', 'auto', 'side', 30,
                           [item('lockout', 'Full lockout', 'hip_angle_max_deg', 'ge', 'mid', 1.5, good=170, bad=150,
                                 fix='Stand all the way up: hips open to {v:.0f} deg, aim for {good:.0f}+'),
                            item('hips_shoot', 'Hips and chest rise together', 'hip_rise_lead_s', 'le', 'mid', 1.5,
                                 good=0.2, bad=0.6,
                                 fix='Your hips rose {v:.2f} s before your shoulders: push the floor away, keep it under {good:.2f} s'),
                            straight_arms(), lower_ctrl(1.5, 0.7, 'end')], min_gap=2.0),
    'good_morning': P('good_morning', 'GOOD MORNING', 'sho', 'top', 'side', 20,
                      [item('hinge', 'Hinge depth', 'hip_angle_min_deg', 'le', 'mid', 2.0, good=105, bad=140,
                            fix='Hinge deeper: hips folded to {v:.0f} deg, aim for {good:.0f} or less'),
                       item('soft_knees', 'Knees stay soft', 'knee_min_deg', 'ge', 'mid', 1.0, good=140, bad=115,
                            fix='Keep your knees soft, not a squat: bent to {v:.0f} deg, aim for {good:.0f}+'),
                       hip_open(168, 150, 1.5, 'end'), lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled lowering')]),
    'hyperextension': P('hyperextension', 'HYPEREXTENSION', 'sho', 'auto', 'side', 10,
                        [hip_open(165, 145, 1.5, 'mid'), rom(20, 8, 'Lowering depth', 'Lower further', 1.0, 'mid'),
                         lower_ctrl(1.2, 0.5, 'end'), lift_win(0.3, 0.6, 2.5, 4.0, 'end', 0.5, 'Raise time', 'Raise')]),
    'hip_bridge': P('hip_bridge', 'HIP THRUST / GLUTE BRIDGE', 'hip', 'bottom', 'side', 8,
                    [hip_open(165, 145, 2.0, 'mid'), squeeze(0.5, 0.1), lower_ctrl(1.2, 0.5, 'end'),
                     lift_win(0.3, 0.6, 2.5, 4.0, 'mid', 0.5, 'Lift time', 'Lift')]),
    'cable_kickback': P('cable_kickback', 'CABLE KICKBACK', 'ank', 'bottom', 'side', 10,
                        [rom(25, 10, 'Kick-back range', 'Kick back further', 1.5, 'mid'), no_swing(6, 15, 'end', 1.5),
                         squeeze(0.3, 0.05), lower_ctrl(1.0, 0.4, 'end')]),
    # ---------------------------------------------------------------- chest
    'bench_press': P('bench_press', 'BENCH PRESS (BARBELL)', 'wri', 'top', 'side', 20,
                     [lockout(165, 145, 'start', 1.5),
                      item('depth', 'Depth', 'elbow_min_deg', 'le', 'mid', 2.0, good=95, bad=125,
                           fix='Lower the bar further: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                      lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled lowering'),
                      lift_win(0.3, 0.6, 2.5, 4.0, 'end', 0.5, 'Press time', 'Press')]),
    'db_bench_press': P('db_bench_press', 'BENCH PRESS (DUMBBELL)', 'wri', 'top', 'side', 20,
                        [lockout(165, 145, 'start', 1.5),
                         item('depth', 'Depth', 'elbow_min_deg', 'le', 'mid', 2.0, good=85, bad=120,
                              fix='Lower the dumbbells further: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                         lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled lowering'),
                         lift_win(0.3, 0.6, 2.5, 4.0, 'end', 0.5, 'Press time', 'Press')]),
    'cable_fly': P('cable_fly', 'CABLE FLY', 'wri', 'top', 'front', 25,
                   [soft_elbows(140, 110), item('no_shrug', 'Shoulders stay down', 'shoulder_rise_cm', 'le', 'mid', 1.0,
                                                good=2, bad=6, fix='Keep your shoulders down: they rose {v:.1f} cm, keep it under {good:.1f}'),
                    no_swing(5, 12, 'end', 1.5),
                    squeeze(0.3, 0.05, 'bottom_hold_s')],
                   signal='wrist_sep', signal_label='WRIST SPACING'),
    # ---------------------------------------------------------------- back
    'lat_pulldown': P('lat_pulldown', 'LAT PULLDOWN', 'wri', 'top', 'side', 20,
                      [stretch(160, 135, 'start'),
                       item('pull_low', 'Pull to the chest', 'elbow_min_deg', 'le', 'mid', 2.0, good=85, bad=115,
                            fix='Pull the bar lower: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                       no_swing(10, 22, 'end', 1.0), return_ctrl(1.2, 0.5, 1.0, 'Controlled return')]),
    'single_arm_row': P('single_arm_row', 'SINGLE-ARM DUMBBELL ROW', 'wri', 'bottom', 'side', 10,
                        [stretch(), pull_high(90, 125), no_swing(6, 15, 'end', 1.5), lower_ctrl(1.5, 0.7)]),
    'tbar_row': P('tbar_row', 'T-BAR ROW', 'wri', 'auto', 'side', 10,
                  [item('hinge', 'Hinge angle held', 'lean_med_deg', 'range', 'start', 1.0, range=(20, 35, 75, 85),
                        fix_lo='Hinge forward more: torso at {v:.0f} deg, aim for {lo:.0f} to {hi:.0f}',
                        fix_hi='Stand a bit taller: torso at {v:.0f} deg, aim for {lo:.0f} to {hi:.0f}'),
                   pull_high(95, 130), no_swing(6, 15, 'end', 1.5), lower_ctrl(1.5, 0.7)]),
    'straight_arm_pulldown': P('straight_arm_pulldown', 'STRAIGHT-ARM PULLDOWN', 'wri', 'top', 'side', 20,
                               [straight_arms(150, 120), no_swing(6, 15, 'end', 1.5), return_ctrl(1.2, 0.5)]),
    # ---------------------------------------------------------------- shoulders
    'db_press': P('db_press', 'DUMBBELL SHOULDER PRESS', 'wri', 'bottom', 'side', 20,
                  [lockout(165, 145, 'mid', 2.0),
                   item('start_rack', 'Starting position', 'elbow_min_deg', 'le', 'start', 1.0, good=85, bad=115,
                        fix='Start with the dumbbells at shoulder height: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                   item('no_lean_back', 'No leaning back', 'lean_change_max_deg', 'le', 'end', 1.5, good=5, bad=15,
                        fix='Stay tall: you leaned {v:.0f} deg, keep it under {good:.0f}'),
                   lift_win(0.3, 0.7, 2.5, 4.0, 'mid', 0.5, 'Press time', 'Press')]),
    'cable_lateral_raise': P('cable_lateral_raise', 'CABLE LATERAL RAISE', 'wri', 'bottom', 'front', 20,
                             [item('height', 'Raise to shoulder height', 'wrist_above_shoulder_cm', 'range', 'mid', 1.5,
                                   range=(-20, -8, 8, 22),
                                   fix_lo='Raise higher: hands reached {v:.0f} cm vs your shoulders, aim for {lo:.0f} to {hi:.0f}',
                                   fix_hi='Do not go above shoulder height: {v:.0f} cm, aim for {lo:.0f} to {hi:.0f}'),
                              soft_elbows(150, 115, 'end'),
                              item('no_shrug', 'Shoulders stay down', 'shoulder_rise_cm', 'le', 'mid', 1.0, good=2, bad=6,
                                   fix='Keep your shoulders down: they rose {v:.1f} cm, keep it under {good:.1f}'),
                              lower_ctrl(1.5, 0.7)]),
    'rear_delt_fly': P('rear_delt_fly', 'REAR-DELT FLY', 'wri', 'bottom', 'front', 15,
                       [soft_elbows(150, 115, 'mid'), no_swing(5, 12, 'end', 1.5),
                        lift_win(0.3, 0.7, 2.5, 4.0, 'mid', 0.5, 'Raise time', 'Raise'), lower_ctrl(1.5, 0.7)]),
    'face_pull': P('face_pull', 'FACE PULL', 'wri', 'top', 'side', 15,
                   [item('elbows_high', 'Elbows high', 'elbow_above_shoulder_cm', 'ge', 'mid', 2.0, good=-3, bad=-15,
                         fix='Pull with high elbows: they were {v:.0f} cm vs your shoulders, aim for {good:.0f} or higher'),
                    item('no_lean_back', 'No leaning back', 'lean_change_max_deg', 'le', 'end', 1.5, good=6, bad=15,
                         fix='Stay tall: you leaned back {v:.0f} deg, keep it under {good:.0f}'),
                    squeeze(0.3, 0.05, 'bottom_hold_s'), return_ctrl(1.0, 0.4)],
                   signal='wrist_reach', signal_label='REACH'),
    'shrug': P('shrug', 'DUMBBELL SHRUG', 'sho', 'bottom', 'side', 2.5,
               [rom(4, 1.5, 'Shrug height', 'Shrug higher', 2.0, 'mid'), squeeze(0.3, 0.0),
                straight_arms(160, 135), no_swing(4, 10, 'end', 1.0)], min_gap=1.0),
    # ---------------------------------------------------------------- arms
    'arm_curl_basic': P('arm_curl_basic', 'CURL (BARBELL / HAMMER / CABLE)', 'wri', 'bottom', 'side', 15,
                        [item('extension', 'Full extension at bottom', 'elbow_max_deg', 'ge', 'start', 1.0, good=160, bad=135,
                              fix='Straighten your arms fully at the bottom: {v:.0f} deg, aim for {good:.0f}+'),
                         item('full_curl', 'Full curl at top', 'elbow_min_deg', 'le', 'mid', 1.0, good=55, bad=85,
                              fix='Curl higher: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                         no_swing(4, 12, 'end', 1.5), lower_ctrl(2.0, 1.0, 'end', 1.0, 'Lowering time')]),
    'incline_curl': P('incline_curl', 'INCLINE DUMBBELL CURL', 'wri', 'bottom', 'side', 15,
                      [item('stretch', 'Full stretch at bottom', 'elbow_max_deg', 'ge', 'start', 1.0, good=150, bad=125,
                            fix='Let your arms hang fully: {v:.0f} deg, aim for {good:.0f}+'),
                       item('full_curl', 'Full curl at top', 'elbow_min_deg', 'le', 'mid', 1.0, good=55, bad=85,
                            fix='Curl higher: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                       elbows_still(6, 16), lower_ctrl(2.0, 1.0, 'end', 1.0, 'Lowering time')]),
    'triceps_pushdown': P('triceps_pushdown', 'TRICEPS PUSHDOWN', 'wri', 'top', 'side', 15,
                          [lockout(165, 140, 'mid', 2.0), elbows_still(6, 15), no_swing(6, 15, 'end', 1.5), return_ctrl(1.0, 0.4)]),
    'overhead_extension': P('overhead_extension', 'OVERHEAD CABLE EXTENSION', 'wri', 'bottom', 'side', 15,
                            [lockout(165, 140, 'mid', 2.0), elbows_still(8, 20), no_swing(6, 15, 'end', 1.5), lower_ctrl(1.2, 0.5)]),
    'skull_crusher': P('skull_crusher', 'SKULL CRUSHER', 'wri', 'top', 'side', 15,
                       [lockout(165, 140, 'start', 1.5),
                        item('depth', 'Lowering depth', 'elbow_min_deg', 'le', 'mid', 1.5, good=80, bad=110,
                             fix='Lower the weight further: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
                        elbows_still(8, 20), lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled lowering')]),
    'dips': P('dips', 'PARALLEL-BAR DIPS', 'sho', 'top', 'side', 8,
              [item('depth', 'Depth', 'elbow_min_deg', 'le', 'mid', 2.0, good=90, bad=120,
                    fix='Lower further: elbows at {v:.0f} deg, aim for {good:.0f} or less'),
               lockout(165, 145, 'start', 1.5),
               item('no_kip', 'No kipping', 'hip_move_cm', 'le', 'end', 1.0, good=10, bad=25,
                    fix='Stop swinging: hips moved {v:.0f} cm, keep it under {good:.0f}'),
               lower_ctrl(1.2, 0.5, 'mid', 1.0, 'Controlled descent')]),
    # ---------------------------------------------------------------- core
    'plank': P('plank', 'PLANK', 'sho', 'top', 'side', 0,
               [item('hold_time', 'Hold time', 'bottom_hold_s', 'ge', 'end', 1.0, good=30, bad=10,
                     fix='Hold longer: {v:.0f} s, aim for {good:.0f}+ s'),
                item('body_line', 'Straight body line (average)', 'body_line_mean_deg', 'ge', 'end', 1.5, good=168, bad=150,
                     fix='Keep your body in one line: hips off by {d:.0f} deg on average'),
                item('worst_moment', 'Straight body line (worst moment)', 'body_line_min_deg', 'ge', 'end', 1.0, good=160, bad=140,
                     fix='Your hips sagged or piked by {d:.0f} deg at the worst moment: stop the set before form breaks')],
               kind='hold', hold_body_line_min=140, signal_label='SHOULDER HEIGHT'),
    'crunch': P('crunch', 'CRUNCH', 'sho', 'bottom', 'side', 6,
                [rom(12, 5, 'Curl-up height', 'Curl up further', 1.5, 'mid'), squeeze(0.3, 0.05),
                 lower_ctrl(1.2, 0.5, 'end')], min_gap=1.0),
    'hanging_leg_raise': P('hanging_leg_raise', 'HANGING LEG RAISE', 'ank', 'bottom', 'side', 20,
                           [item('raise', 'Raise height', 'ankle_above_hip_cm', 'ge', 'mid', 2.0, good=-5, bad=-35,
                                 fix='Raise your legs higher: feet reached {v:.0f} cm vs your hips, aim for {good:.0f} or higher'),
                            item('no_swing', 'No swinging', 'hip_move_cm', 'le', 'end', 1.5, good=10, bad=25,
                                 fix='Stop swinging: hips moved {v:.0f} cm, keep it under {good:.0f}'),
                            lower_ctrl(1.2, 0.5, 'end')]),
    'cable_crunch': P('cable_crunch', 'CABLE CRUNCH', 'sho', 'top', 'side', 10,
                      [rom(20, 8, 'Crunch depth', 'Crunch down further', 1.5, 'mid'),
                       item('hips_still', 'Hips stay still', 'hip_move_cm', 'le', 'end', 1.5, good=8, bad=20,
                            fix='Keep your hips still: they moved {v:.0f} cm, keep it under {good:.0f}'),
                       return_ctrl(1.0, 0.4)]),
}
