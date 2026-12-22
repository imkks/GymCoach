'''The 60-exercise catalog. Catalog is not the same as form-scored.

Tier A  full checklist scoring (validated on scripted motion; real-footage validation still to do)
Tier B  rep counting + 2-4 basic checks, starter configs in exercises_b.py (placeholders for a coach to review)
Tier C  log only (machine/cable occlusion makes pose checks unreliable); a custom template can still be recorded

Each entry: id, number, name, aliases, primary/secondary muscles, equipment, difficulty, movement pattern,
logging type (weight_reps | reps | time | weight_distance), form tier, preset key (None for tier C),
camera view, cues, common mistakes, alternatives, default rest (s), increment step (kg), validation status.
'''
import json


def _l(s):
    return [x.strip() for x in s.split(';') if x.strip()]


# (n, id, name, aliases, primary, secondary, equipment, difficulty, pattern, logging, tier, preset, cues, mistakes, alternatives, rest_s, step_kg, note)
_ROWS = [
    (1, 'back_squat', 'Barbell back squat', 'squat;back squat;bb squat', 'quads;glutes', 'hamstrings;adductors;core;spinal erectors', 'barbell;rack', 'intermediate', 'squat', 'weight_reps', 'A', 'squat',
     'Brace before you descend;Knees track over toes;Drive up through mid-foot', 'Heels lift;Knees cave in;Chest folds forward', 'front_squat;goblet_squat;leg_press', 180, 2.5, 'Film from the side; use preset squat_front for a front-view knee check'),
    (2, 'front_squat', 'Front squat', 'fs;barbell front squat', 'quads;glutes', 'core;upper back', 'barbell;rack', 'advanced', 'squat', 'weight_reps', 'B', 'front_squat',
     'Elbows high;Stay very upright;Sit straight down', 'Elbows drop;Torso leans forward;Heels lift', 'back_squat;goblet_squat', 180, 2.5, ''),
    (3, 'goblet_squat', 'Goblet squat', 'db goblet squat;kettlebell squat', 'quads;glutes', 'core;adductors', 'dumbbell;kettlebell', 'beginner', 'squat', 'weight_reps', 'B', 'goblet_squat',
     'Hold the weight at your chest;Elbows inside the knees;Chest up', 'Rounding forward;Knees cave in;Rising on toes', 'back_squat;front_squat', 90, 2.0, ''),
    (4, 'smith_squat', 'Smith machine squat', 'smith squat', 'quads;glutes', 'hamstrings;core', 'smith machine', 'beginner', 'squat', 'weight_reps', 'C', None,
     'Feet slightly forward of the bar;Control the descent;Keep your heels down', 'Feet too far back;Lower back rounds;Partial depth', 'back_squat;leg_press', 120, 2.5, 'Log only: the machine hides joints'),
    (5, 'leg_press', 'Leg press', 'seated leg press;45 degree leg press', 'quads;glutes', 'hamstrings;adductors', 'leg press machine', 'beginner', 'squat', 'weight_reps', 'C', None,
     'Lower under control;Keep your lower back on the pad;Do not lock your knees hard', 'Hips lift off the pad;Knees cave in;Bouncing at the bottom', 'back_squat;hack_squat', 120, 5.0, 'Log only'),
    (6, 'hack_squat', 'Hack squat', 'machine hack squat', 'quads', 'glutes;adductors', 'hack squat machine', 'intermediate', 'squat', 'weight_reps', 'C', None,
     'Back flat on the pad;Knees track over toes;Controlled depth', 'Heels lift;Hips peel off the pad;Bouncing', 'leg_press;back_squat', 120, 5.0, 'Log only'),
    (7, 'bulgarian_split_squat', 'Bulgarian split squat', 'rear foot elevated split squat;rfess', 'quads;glutes', 'adductors;core', 'dumbbell;bench', 'intermediate', 'lunge', 'weight_reps', 'B', 'bulgarian_split_squat',
     'Front foot far enough forward;Torso tall;Lower straight down', 'Front foot too close;Wobbling sideways;Leaning forward', 'lunge;goblet_squat', 90, 2.0, 'Film with the working (front) leg nearest the camera'),
    (8, 'lunge', 'Walking / stationary lunge', 'lunge;split squat;db lunge', 'quads;glutes', 'hamstrings;adductors;core', 'bodyweight;dumbbell;barbell', 'beginner', 'lunge', 'weight_reps', 'A', 'lunge',
     'Torso tall;Front knee over the middle of the foot;Lower straight down', 'Lurching sideways;Shallow depth;Leaning forward', 'bulgarian_split_squat;goblet_squat', 90, 2.0, 'Only the stationary lunge is form-scored; walking lunges are counted but not scored'),
    (9, 'romanian_deadlift', 'Romanian deadlift', 'rdl;stiff leg deadlift', 'hamstrings;glutes', 'spinal erectors;forearms', 'barbell;dumbbell', 'intermediate', 'hinge', 'weight_reps', 'A', 'deadlift',
     'Push your hips back;Soft knees;Keep the bar close to your legs', 'Squatting it down;Bar drifts forward;Rounding the back', 'deadlift;good_morning;hip_thrust', 150, 2.5, 'Shares the deadlift preset; reps starting from standing are detected automatically'),
    (10, 'deadlift', 'Conventional deadlift', 'dl;barbell deadlift', 'glutes;hamstrings;spinal erectors', 'quads;traps;forearms;core', 'barbell', 'intermediate', 'hinge', 'weight_reps', 'A', 'deadlift',
     'Push the floor away;Hips and chest rise together;Bar stays against your legs', 'Hips shoot up first;Bar drifts away;Not finishing standing tall', 'romanian_deadlift;trap_bar_deadlift', 180, 2.5, ''),
    (11, 'trap_bar_deadlift', 'Trap-bar deadlift', 'hex bar deadlift', 'quads;glutes;hamstrings', 'spinal erectors;traps;forearms', 'trap bar', 'beginner', 'hinge', 'weight_reps', 'B', 'trap_bar_deadlift',
     'Stand tall inside the bar;Push the floor away;Lock out with the hips', 'Hips shoot up;Arms bend;Leaning back at the top', 'deadlift;romanian_deadlift', 150, 2.5, ''),
    (12, 'good_morning', 'Good morning', 'barbell good morning', 'hamstrings;glutes', 'spinal erectors', 'barbell;rack', 'advanced', 'hinge', 'weight_reps', 'B', 'good_morning',
     'Soft knees;Push your hips back;Keep your chest proud', 'Turning it into a squat;Rounding the back;Too fast', 'romanian_deadlift;hyperextension', 120, 2.5, ''),
    (13, 'hyperextension', 'Hyperextension', 'back extension;45 degree back extension', 'spinal erectors;glutes', 'hamstrings', 'hyperextension bench', 'beginner', 'hinge', 'weight_reps', 'B', 'hyperextension',
     'Hinge at the hips;Stop at a straight line;Control the way down', 'Swinging up;Over-arching at the top;Dropping fast', 'good_morning;glute_bridge', 75, 2.5, ''),
    (14, 'hip_thrust', 'Hip thrust', 'barbell hip thrust', 'glutes', 'hamstrings;adductors', 'barbell;bench', 'intermediate', 'bridge', 'weight_reps', 'B', 'hip_bridge',
     'Chin tucked, ribs down;Drive through your heels;Pause at the top', 'Over-arching the lower back;Feet too far away;Not reaching full hip extension', 'glute_bridge;romanian_deadlift', 120, 2.5, ''),
    (15, 'glute_bridge', 'Glute bridge', 'floor bridge', 'glutes', 'hamstrings;core', 'bodyweight;barbell', 'beginner', 'bridge', 'reps', 'B', 'hip_bridge',
     'Push through your heels;Squeeze at the top;Ribs down', 'Arching the lower back;Pushing through toes;Rushing', 'hip_thrust', 60, None, ''),
    (16, 'cable_kickback', 'Cable kickback', 'glute kickback', 'glutes', 'hamstrings', 'cable', 'beginner', 'bridge', 'weight_reps', 'B', 'cable_kickback',
     'Keep your torso still;Squeeze at the top;Control the return', 'Swinging the torso;Arching the back;Using momentum', 'hip_thrust;glute_bridge', 60, 2.5, 'Film with the working leg nearest the camera'),
    (17, 'leg_extension', 'Leg extension', 'quad extension', 'quads', '', 'leg extension machine', 'beginner', 'isolation', 'weight_reps', 'C', None,
     'Control the lowering;Squeeze at the top;Do not swing', 'Using momentum;Hips lift off the seat;Dropping the weight', 'bulgarian_split_squat', 75, 5.0, 'Log only'),
    (18, 'leg_curl', 'Lying / seated leg curl', 'hamstring curl', 'hamstrings', 'calves', 'leg curl machine', 'beginner', 'isolation', 'weight_reps', 'C', None,
     'Hips stay down;Control the return;Full range', 'Hips lift;Jerking the weight;Short range', 'romanian_deadlift', 75, 5.0, 'Log only'),
    (19, 'hip_adductor', 'Hip adductor machine', 'adductor machine;inner thigh machine', 'adductors', '', 'adductor machine', 'beginner', 'isolation', 'weight_reps', 'C', None,
     'Controlled squeeze;Slow return;Sit tall', 'Using momentum;Leaning forward;Dropping the weight', 'goblet_squat', 60, 5.0, 'Log only'),
    (20, 'hip_abductor', 'Hip abductor machine', 'abductor machine;outer thigh machine', 'glutes', 'hip abductors', 'abductor machine', 'beginner', 'isolation', 'weight_reps', 'C', None,
     'Push out under control;Slow return;Sit tall', 'Using momentum;Lifting the hips;Short range', 'cable_kickback', 60, 5.0, 'Log only'),
    (21, 'standing_calf_raise', 'Standing calf raise', 'calf raise', 'calves', '', 'bodyweight;dumbbell;machine', 'beginner', 'calf', 'weight_reps', 'B', 'calf_raise',
     'Rise as high as you can;Pause at the top;Lower slowly', 'Bouncing;Short range;Knees bending', 'seated_calf_raise', 60, 2.5, 'Heel rise is only a few cm: needs a steady phone and good light'),
    (22, 'seated_calf_raise', 'Seated calf raise', 'calf raise seated', 'calves', '', 'seated calf machine', 'beginner', 'calf', 'weight_reps', 'C', None,
     'Full stretch at the bottom;Pause at the top;Slow lowering', 'Bouncing;Short range', 'standing_calf_raise', 60, 5.0, 'Log only'),
    (23, 'bench_press', 'Barbell bench press', 'bench;flat bench', 'chest', 'triceps;front delts', 'barbell;bench;rack', 'intermediate', 'horizontal push', 'weight_reps', 'B', 'bench_press',
     'Shoulder blades pinched;Lower under control;Press to full lockout', 'Bouncing off the chest;Uneven lockout;Elbows flared too wide', 'db_bench_press;incline_bench_press;push_up', 180, 2.5, 'Film from the side at bar height; the bench can hide the far arm'),
    (24, 'incline_bench_press', 'Incline barbell bench', 'incline bench', 'upper chest', 'front delts;triceps', 'barbell;incline bench;rack', 'intermediate', 'incline push', 'weight_reps', 'B', 'bench_press',
     'Bar to the upper chest;Control the descent;Press to lockout', 'Bouncing;Elbows flared;Lifting the hips', 'incline_db_press;bench_press', 150, 2.5, 'Uses the bench_press starter config'),
    (25, 'db_bench_press', 'Dumbbell bench press', 'db bench', 'chest', 'triceps;front delts', 'dumbbell;bench', 'beginner', 'horizontal push', 'weight_reps', 'B', 'db_bench_press',
     'Lower to a deep stretch;Press up and slightly in;Control both sides', 'Uneven arms;Dropping fast;Partial range', 'bench_press;push_up', 120, 2.0, ''),
    (26, 'incline_db_press', 'Incline dumbbell press', 'incline db press', 'upper chest', 'front delts;triceps', 'dumbbell;incline bench', 'beginner', 'incline push', 'weight_reps', 'B', 'db_bench_press',
     'Lower to a stretch;Press to lockout;Keep your back on the bench', 'Arching;Dropping fast;Partial range', 'incline_bench_press;db_bench_press', 120, 2.0, 'Uses the db_bench_press starter config'),
    (27, 'machine_chest_press', 'Machine chest press', 'chest press machine', 'chest', 'triceps;front delts', 'chest press machine', 'beginner', 'horizontal push', 'weight_reps', 'C', None,
     'Shoulders back;Press smoothly;Control the return', 'Shoulders roll forward;Locking out hard;Letting the stack slam', 'db_bench_press;push_up', 90, 5.0, 'Log only'),
    (28, 'cable_fly', 'Cable fly', 'cable crossover;standing cable fly', 'chest', 'front delts', 'cable', 'intermediate', 'fly', 'weight_reps', 'B', 'cable_fly',
     'Soft, fixed elbows;Hug a tree;Squeeze in front', 'Bending and straightening the elbows;Shrugging;Swinging the torso', 'pec_deck;db_bench_press', 75, 2.5, 'Film from the front so the wrists are visible'),
    (29, 'pec_deck', 'Pec deck', 'machine fly;chest fly machine', 'chest', 'front delts', 'pec deck machine', 'beginner', 'fly', 'weight_reps', 'C', None,
     'Back against the pad;Squeeze at the front;Slow return', 'Shoulders roll forward;Using momentum', 'cable_fly', 75, 5.0, 'Log only'),
    (30, 'push_up', 'Push-up', 'pushup;press-up', 'chest', 'triceps;front delts;core', 'bodyweight', 'beginner', 'horizontal push', 'reps', 'A', 'pushup',
     'Body in one straight line;Chest to the floor;Lock out at the top', 'Hips sag;Half reps;Flaring elbows', 'db_bench_press;plank', 60, None, ''),
    (31, 'pull_up', 'Pull-up / chin-up', 'pullup;chinup;chin-up', 'lats', 'biceps;rear delts;core', 'pull-up bar', 'intermediate', 'vertical pull', 'reps', 'A', 'pullup',
     'Start from a full hang;Chin over the bar;Lower slowly', 'Kipping;Half reps;Swinging', 'lat_pulldown;straight_arm_pulldown', 120, None, ''),
    (32, 'lat_pulldown', 'Lat pulldown', 'pulldown', 'lats', 'biceps;rear delts', 'cable;lat pulldown machine', 'beginner', 'vertical pull', 'weight_reps', 'B', 'lat_pulldown',
     'Chest up;Pull to your upper chest;Control the return', 'Leaning way back;Pulling behind the neck;Using momentum', 'pull_up;straight_arm_pulldown', 90, 5.0, 'Film from the side; the machine can hide your arms'),
    (33, 'bent_over_row', 'Barbell bent-over row', 'barbell row;bb row', 'lats;rhomboids', 'biceps;rear delts;spinal erectors', 'barbell', 'intermediate', 'horizontal pull', 'weight_reps', 'A', 'row',
     'Hold your hinge angle;Pull the elbows back;Squeeze, then lower slowly', 'Heaving the torso;Short range;Standing up as you pull', 'single_arm_db_row;t_bar_row', 150, 2.5, ''),
    (34, 'single_arm_db_row', 'Single-arm dumbbell row', 'one arm row;db row', 'lats', 'biceps;rear delts', 'dumbbell;bench', 'beginner', 'horizontal pull', 'weight_reps', 'B', 'single_arm_row',
     'Flat back;Pull to your hip;Full stretch at the bottom', 'Twisting;Short range;Jerking', 'bent_over_row;seated_cable_row', 90, 2.0, 'Film with the working arm nearest the camera'),
    (35, 'seated_cable_row', 'Seated cable row', 'cable row', 'lats;rhomboids', 'biceps;rear delts', 'cable', 'beginner', 'horizontal pull', 'weight_reps', 'C', None,
     'Tall chest;Pull the elbows back;Control the return', 'Rocking back and forth;Shrugging;Short range', 'single_arm_db_row', 90, 5.0, 'Log only'),
    (36, 'chest_supported_row', 'Chest-supported row', 'incline bench row;seal row', 'lats;rhomboids', 'biceps;rear delts', 'dumbbell;incline bench', 'beginner', 'horizontal pull', 'weight_reps', 'C', None,
     'Chest stays on the pad;Pull the elbows back;Slow lowering', 'Lifting the chest off the pad;Shrugging;Short range', 'single_arm_db_row', 90, 2.0, 'Log only: the bench hides the torso'),
    (37, 't_bar_row', 'T-bar row', 'landmine row', 'lats;rhomboids', 'biceps;rear delts;spinal erectors', 't-bar;landmine', 'intermediate', 'horizontal pull', 'weight_reps', 'B', 'tbar_row',
     'Hold your hinge angle;Pull to your lower chest;Control the lowering', 'Heaving;Standing up;Short range', 'bent_over_row;single_arm_db_row', 120, 2.5, ''),
    (38, 'straight_arm_pulldown', 'Straight-arm pulldown', 'lat prayer', 'lats', 'triceps long head;core', 'cable', 'intermediate', 'vertical pull', 'weight_reps', 'B', 'straight_arm_pulldown',
     'Arms nearly straight;Sweep down to your thighs;Control the return', 'Bending the elbows;Leaning forward and back;Using momentum', 'lat_pulldown;pull_up', 75, 2.5, ''),
    (39, 'overhead_press', 'Overhead press', 'ohp;military press;shoulder press', 'front delts;side delts', 'triceps;upper chest;core', 'barbell;rack', 'intermediate', 'vertical push', 'weight_reps', 'A', 'press',
     'Brace and squeeze your glutes;Press to full lockout;Head through at the top', 'Leaning back;Leg drive;Bar looping forward', 'db_shoulder_press;lateral_raise', 150, 2.5, ''),
    (40, 'db_shoulder_press', 'Dumbbell shoulder press', 'db press;seated db press', 'front delts;side delts', 'triceps', 'dumbbell;bench', 'beginner', 'vertical push', 'weight_reps', 'B', 'db_press',
     'Start with elbows under the dumbbells;Press to lockout;Do not arch', 'Leaning back;Partial lockout;Dumbbells drifting forward', 'overhead_press;lateral_raise', 90, 2.0, ''),
    (41, 'lateral_raise', 'Lateral raise', 'side raise;db lateral raise', 'side delts', 'traps', 'dumbbell', 'beginner', 'raise', 'weight_reps', 'A', 'lateral_raise',
     'Lead with the elbows;Raise to shoulder height;Lower slowly', 'Swinging;Shrugging;Going far above the shoulders', 'cable_lateral_raise;rear_delt_fly', 60, 1.0, 'Film from the front'),
    (42, 'cable_lateral_raise', 'Cable lateral raise', 'single-arm cable raise', 'side delts', 'traps', 'cable', 'intermediate', 'raise', 'weight_reps', 'B', 'cable_lateral_raise',
     'Lead with the elbow;Stop at shoulder height;Slow return', 'Swinging;Shrugging;Leaning away', 'lateral_raise', 60, 1.25, 'Film from the front'),
    (43, 'rear_delt_fly', 'Rear-delt fly', 'reverse fly;bent-over reverse fly', 'rear delts', 'rhomboids;traps', 'dumbbell;cable', 'beginner', 'raise', 'weight_reps', 'B', 'rear_delt_fly',
     'Hinge and hold;Soft elbows;Lead with the elbows', 'Swinging;Shrugging;Using the back', 'face_pull;lateral_raise', 60, 1.0, 'Film from the front'),
    (44, 'face_pull', 'Face pull', 'rope face pull', 'rear delts', 'rhomboids;traps;rotator cuff', 'cable;rope', 'beginner', 'horizontal pull', 'weight_reps', 'B', 'face_pull',
     'Pull to your face with high elbows;Pause at the end;Stay tall', 'Leaning back;Elbows too low;Rushing', 'rear_delt_fly', 60, 2.5, 'Film from the side'),
    (45, 'barbell_curl', 'Barbell curl', 'bb curl;ez bar curl', 'biceps', 'forearms', 'barbell;ez bar', 'beginner', 'curl', 'weight_reps', 'B', 'arm_curl_basic',
     'Elbows by your sides;Full range;Lower for two seconds', 'Swinging;Elbows drifting forward;Half reps', 'db_curl;cable_curl', 75, 2.5, ''),
    (46, 'db_curl', 'Dumbbell curl', 'dumbbell curl;bicep curl', 'biceps', 'forearms', 'dumbbell', 'beginner', 'curl', 'weight_reps', 'A', 'curl',
     'Elbows pinned to your sides;Squeeze at the top;Lower for two seconds', 'Swinging;Shrugging;Short range', 'barbell_curl;hammer_curl', 75, 1.0, ''),
    (47, 'hammer_curl', 'Hammer curl', 'neutral grip curl', 'biceps;brachialis', 'forearms', 'dumbbell', 'beginner', 'curl', 'weight_reps', 'B', 'arm_curl_basic',
     'Thumbs up;Elbows still;Slow lowering', 'Swinging;Elbows drifting;Half reps', 'db_curl', 75, 1.0, ''),
    (48, 'incline_db_curl', 'Incline dumbbell curl', 'incline curl', 'biceps long head', 'forearms', 'dumbbell;incline bench', 'intermediate', 'curl', 'weight_reps', 'B', 'incline_curl',
     'Let your arms hang;Keep your elbows back;Slow lowering', 'Elbows drifting forward;Shoulders rolling forward;Swinging', 'db_curl', 75, 1.0, 'Film from the side'),
    (49, 'cable_curl', 'Cable curl', 'standing cable curl', 'biceps', 'forearms', 'cable', 'beginner', 'curl', 'weight_reps', 'B', 'arm_curl_basic',
     'Elbows pinned;Squeeze at the top;Control the return', 'Leaning back;Swinging;Half reps', 'barbell_curl', 60, 2.5, ''),
    (50, 'preacher_curl', 'Preacher curl', 'preacher', 'biceps', 'forearms', 'preacher bench;ez bar;dumbbell', 'intermediate', 'curl', 'weight_reps', 'C', None,
     'Upper arms on the pad;Full stretch;Slow lowering', 'Hips lift;Dropping the weight;Partial stretch', 'barbell_curl;incline_db_curl', 60, 2.5, 'Log only: the bench hides the arm line'),
    (51, 'triceps_pushdown', 'Triceps pushdown', 'cable pushdown;rope pushdown', 'triceps', '', 'cable', 'beginner', 'extension', 'weight_reps', 'B', 'triceps_pushdown',
     'Elbows pinned;Push to full lockout;Slow return', 'Elbows flaring;Leaning over the weight;Half reps', 'overhead_cable_extension;dips', 60, 2.5, ''),
    (52, 'overhead_cable_extension', 'Overhead cable extension', 'overhead triceps extension', 'triceps', '', 'cable;rope', 'intermediate', 'extension', 'weight_reps', 'B', 'overhead_extension',
     'Elbows point forward and stay still;Extend to lockout;Control the stretch', 'Elbows flaring;Arching;Short range', 'triceps_pushdown;skull_crusher', 60, 2.5, ''),
    (53, 'skull_crusher', 'Skull crusher', 'lying triceps extension', 'triceps', '', 'ez bar;dumbbell;bench', 'intermediate', 'extension', 'weight_reps', 'B', 'skull_crusher',
     'Upper arms stay still;Lower under control;Extend to lockout', 'Elbows drifting;Dropping the weight;Half reps', 'triceps_pushdown;dips', 75, 2.0, ''),
    (54, 'dips', 'Parallel-bar dips', 'dip;tricep dip;chest dip', 'triceps;chest', 'front delts', 'dip bars', 'intermediate', 'vertical push', 'reps', 'B', 'dips',
     'Shoulders down and back;Lower until your upper arm is about parallel;Lock out at the top', 'Shrugging into the ears;Kipping;Half reps', 'push_up;triceps_pushdown', 90, None, ''),
    (55, 'db_shrug', 'Dumbbell shrug', 'shrug', 'traps', 'forearms', 'dumbbell', 'beginner', 'shrug', 'weight_reps', 'B', 'shrug',
     'Straight up and down;Pause at the top;Arms stay straight', 'Rolling the shoulders;Bending the elbows;Short range', 'farmers_carry', 60, 2.0, 'Shoulder rise is only a few cm: needs a steady phone'),
    (56, 'farmers_carry', "Farmer's carry", 'farmer walk', 'forearms;traps', 'core;glutes', 'dumbbell;kettlebell;trap bar', 'beginner', 'carry', 'weight_distance', 'C', None,
     'Tall posture;Short steady steps;Do not lean', 'Leaning to one side;Shrugging;Rushing', 'db_shrug', 90, 2.0, 'Log only (time or distance)'),
    (57, 'plank', 'Plank', 'forearm plank;front plank', 'core', 'shoulders;glutes', 'bodyweight', 'beginner', 'hold', 'time', 'B', 'plank',
     'Squeeze your glutes;Ribs down;Body in one line', 'Hips sag;Hips pike up;Holding your breath', 'push_up;hanging_leg_raise', 60, None, 'Timed hold with a body-line check; film from the side'),
    (58, 'crunch', 'Crunch', 'floor crunch;ab crunch', 'abs', '', 'bodyweight', 'beginner', 'flexion', 'reps', 'B', 'crunch',
     'Ribs toward hips;Pause at the top;Lower slowly', 'Pulling on the neck;Using momentum;Short range', 'cable_crunch;hanging_leg_raise', 45, None, 'Small range of motion: needs a steady phone'),
    (59, 'hanging_leg_raise', 'Hanging leg raise', 'leg raise;hanging knee raise', 'abs;hip flexors', 'forearms', 'pull-up bar', 'intermediate', 'flexion', 'reps', 'B', 'hanging_leg_raise',
     'Do not swing;Curl your pelvis up;Lower slowly', 'Swinging;Short range;Dropping the legs', 'crunch;cable_crunch', 75, None, ''),
    (60, 'cable_crunch', 'Cable crunch', 'kneeling cable crunch', 'abs', '', 'cable;rope', 'intermediate', 'flexion', 'weight_reps', 'B', 'cable_crunch',
     'Hips stay still;Crunch your ribs to your hips;Control the return', 'Sitting back onto the heels;Pulling with the arms;Using momentum', 'crunch;hanging_leg_raise', 60, 2.5, 'Film from the side'),
]

# how each preset was checked (see tests): synthetic = own scripted motion, variant = run on a tested movement's
# scripted motion, structural = metrics exist and texts format, but behaviour not tested yet (press is
# structural: it predates the scripted-motion tests and has none yet)
VALIDATION = {
    'squat': 'synthetic', 'lunge': 'synthetic', 'deadlift': 'synthetic', 'pushup': 'synthetic', 'pullup': 'synthetic',
    'row': 'synthetic', 'lateral_raise': 'synthetic', 'curl': 'synthetic', 'squat_front': 'synthetic',
    'goblet_squat': 'variant', 'front_squat': 'variant', 'bulgarian_split_squat': 'variant', 'trap_bar_deadlift': 'variant',
    'single_arm_row': 'variant', 'tbar_row': 'variant', 'cable_lateral_raise': 'variant', 'arm_curl_basic': 'variant',
    'cable_fly': 'synthetic', 'face_pull': 'synthetic', 'plank': 'synthetic', 'hanging_leg_raise': 'synthetic',
}

ALT_PRESETS = {'back_squat': ['squat_front']}


def _build():
    from .exercises import PRESETS
    out = []
    for (n, id_, name, aliases, pri, sec, equip, diff, pattern, logging, tier, preset, cues, mistakes, alts, rest, step, note) in _ROWS:
        view = PRESETS[preset]['view'] if preset else None
        out.append(dict(
            number=n, id=id_, name=name, aliases=_l(aliases), primary_muscles=_l(pri), secondary_muscles=_l(sec),
            equipment=_l(equip), difficulty=diff, movement_pattern=pattern, logging_type=logging,
            form_tier=tier, preset_key=preset, alt_preset_keys=ALT_PRESETS.get(id_, []), camera_view=view,
            cues=_l(cues), common_mistakes=_l(mistakes), alternatives=_l(alts), default_rest_s=rest,
            increment_step_kg=step, custom_template=(tier == 'C'),
            validation=VALIDATION.get(preset, 'structural') if preset else 'log_only', notes=note))
    return out


CATALOG = _build()
BY_ID = {e['id']: e for e in CATALOG}


def get(exercise_id):
    return BY_ID[exercise_id]


def by_tier(tier):
    return [e for e in CATALOG if e['form_tier'] == tier]


def to_json(path=None, indent=2):
    s = json.dumps(CATALOG, indent=indent, ensure_ascii=False)
    if path:
        open(path, 'w', encoding='utf-8').write(s)
    return s
