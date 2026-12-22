# Exercise reference (generated)

Tier A = full checklist scoring. Tier B = rep counting + 2-4 basic checks (starter configs). Tier C = log only. Every threshold is a placeholder for a coach to review.

## Catalog

| # | Exercise | Tier | Preset | Film from | Validation |
|---|---|---|---|---|---|
| 1 | Barbell back squat | A | squat | side | synthetic |
| 2 | Front squat | B | front_squat | side | variant |
| 3 | Goblet squat | B | goblet_squat | side | variant |
| 4 | Smith machine squat | C | - | - | log_only |
| 5 | Leg press | C | - | - | log_only |
| 6 | Hack squat | C | - | - | log_only |
| 7 | Bulgarian split squat | B | bulgarian_split_squat | side | variant |
| 8 | Walking / stationary lunge | A | lunge | side | synthetic |
| 9 | Romanian deadlift | A | deadlift | side | synthetic |
| 10 | Conventional deadlift | A | deadlift | side | synthetic |
| 11 | Trap-bar deadlift | B | trap_bar_deadlift | side | variant |
| 12 | Good morning | B | good_morning | side | structural |
| 13 | Hyperextension | B | hyperextension | side | structural |
| 14 | Hip thrust | B | hip_bridge | side | structural |
| 15 | Glute bridge | B | hip_bridge | side | structural |
| 16 | Cable kickback | B | cable_kickback | side | structural |
| 17 | Leg extension | C | - | - | log_only |
| 18 | Lying / seated leg curl | C | - | - | log_only |
| 19 | Hip adductor machine | C | - | - | log_only |
| 20 | Hip abductor machine | C | - | - | log_only |
| 21 | Standing calf raise | B | calf_raise | side | structural |
| 22 | Seated calf raise | C | - | - | log_only |
| 23 | Barbell bench press | B | bench_press | side | structural |
| 24 | Incline barbell bench | B | bench_press | side | structural |
| 25 | Dumbbell bench press | B | db_bench_press | side | structural |
| 26 | Incline dumbbell press | B | db_bench_press | side | structural |
| 27 | Machine chest press | C | - | - | log_only |
| 28 | Cable fly | B | cable_fly | front | synthetic |
| 29 | Pec deck | C | - | - | log_only |
| 30 | Push-up | A | pushup | side | synthetic |
| 31 | Pull-up / chin-up | A | pullup | side | synthetic |
| 32 | Lat pulldown | B | lat_pulldown | side | structural |
| 33 | Barbell bent-over row | A | row | side | synthetic |
| 34 | Single-arm dumbbell row | B | single_arm_row | side | variant |
| 35 | Seated cable row | C | - | - | log_only |
| 36 | Chest-supported row | C | - | - | log_only |
| 37 | T-bar row | B | tbar_row | side | variant |
| 38 | Straight-arm pulldown | B | straight_arm_pulldown | side | structural |
| 39 | Overhead press | A | press | side | structural |
| 40 | Dumbbell shoulder press | B | db_press | side | structural |
| 41 | Lateral raise | A | lateral_raise | front | synthetic |
| 42 | Cable lateral raise | B | cable_lateral_raise | front | variant |
| 43 | Rear-delt fly | B | rear_delt_fly | front | structural |
| 44 | Face pull | B | face_pull | side | synthetic |
| 45 | Barbell curl | B | arm_curl_basic | side | variant |
| 46 | Dumbbell curl | A | curl | side | synthetic |
| 47 | Hammer curl | B | arm_curl_basic | side | variant |
| 48 | Incline dumbbell curl | B | incline_curl | side | structural |
| 49 | Cable curl | B | arm_curl_basic | side | variant |
| 50 | Preacher curl | C | - | - | log_only |
| 51 | Triceps pushdown | B | triceps_pushdown | side | structural |
| 52 | Overhead cable extension | B | overhead_extension | side | structural |
| 53 | Skull crusher | B | skull_crusher | side | structural |
| 54 | Parallel-bar dips | B | dips | side | structural |
| 55 | Dumbbell shrug | B | shrug | side | structural |
| 56 | Farmer's carry | C | - | - | log_only |
| 57 | Plank | B | plank | side | synthetic |
| 58 | Crunch | B | crunch | side | structural |
| 59 | Hanging leg raise | B | hanging_leg_raise | side | synthetic |
| 60 | Cable crunch | B | cable_crunch | side | structural |

## Presets

### BICEP CURL (`curl`, tier A, synthetic)
view side, tracked wri, rep starts bottom, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full extension at bottom | elbow_max_deg | start | 1 | good >= 160, bad <= 135 |
| Full curl at top | elbow_min_deg | mid | 1 | good <= 50, bad >= 80 |
| Elbow pinned | elbow_travel_cm | end | 1.5 | good <= 5, bad >= 15 |
| No torso swing | lean_change_max_deg | end | 1.5 | good <= 4, bad >= 12 |
| Shoulder stays down | shoulder_rise_cm | mid | 1 | good <= 1.5, bad >= 5 |
| Lift time | lift_s | mid | 0.5 | full marks 0.8 to 2.5, zero at <=0.3 or >=4 |
| Squeeze at top | top_hold_s | mid | 0.5 | good >= 0.6, bad <= 0.2 |
| Lowering time | lower_s | end | 1.5 | good >= 2, bad <= 1 |

### DEADLIFT / RDL (`deadlift`, tier A, synthetic)
view side, tracked wri, rep starts auto, min range 30 cm, min gap 2 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | hip_angle_max_deg | mid | 1.5 | good >= 170, bad <= 150 |
| Hips and chest rise together | hip_rise_lead_s | mid | 2 | good <= 0.15, bad >= 0.5 |
| Arms stay straight | elbow_min_deg | end | 1 | good >= 165, bad <= 140 |
| Bar close to the legs | bar_ankle_dx_cm | end | 1.5 | good <= 12, bad >= 25 |
| Lift time | lift_s | mid | 0.5 | full marks 0.8 to 3, zero at <=0.4 or >=5 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### LATERAL RAISE (`lateral_raise`, tier A, synthetic)
view front, tracked wri, rep starts bottom, min range 25 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Raise to shoulder height | wrist_above_shoulder_cm | mid | 1.5 | full marks -5 to 8, zero at <=-15 or >=20 |
| Arms nearly straight | elbow_min_deg | end | 1 | good >= 150, bad <= 115 |
| Shoulders stay down | shoulder_rise_cm | mid | 1 | good <= 2, bad >= 6 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 4, bad >= 12 |
| Raise time | lift_s | mid | 0.5 | full marks 0.8 to 2.5, zero at <=0.3 or >=4 |
| Controlled lowering | lower_s | end | 1 | good >= 2, bad <= 1 |

### LUNGE (STATIONARY) (`lunge`, tier A, synthetic)
view side, tracked hip, rep starts top, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Depth | knee_min_any_deg | mid | 2 | good <= 100, bad >= 130 |
| Upright torso | lean_max_deg | mid | 1.5 | good <= 20, bad >= 40 |
| Steady, no lurching | hip_move_cm | end | 1 | good <= 10, bad >= 25 |
| Controlled descent | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |
| Ascent time | lift_s | end | 0.5 | full marks 0.6 to 2.5, zero at <=0.3 or >=4 |

### OVERHEAD PRESS (`press`, tier A, structural)
view side, tracked wri, rep starts bottom, min range 25 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | mid | 2 | good >= 165, bad <= 145 |
| Starting position | elbow_min_deg | start | 1 | good <= 80, bad >= 110 |
| No leaning back | lean_change_max_deg | end | 1.5 | good <= 5, bad >= 15 |
| Legs stay still | knee_min_deg | end | 1 | good >= 165, bad <= 145 |
| Press time | lift_s | mid | 0.5 | full marks 0.7 to 2.5, zero at <=0.3 or >=4 |
| Lowering time | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### PULL-UP (`pullup`, tier A, synthetic)
view side, tracked sho, rep starts bottom, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full hang at the bottom | elbow_max_deg | start | 1 | good >= 165, bad <= 140 |
| Chin over the bar | nose_above_wrist_cm | mid | 2 | good >= 0, bad <= -15 |
| No kipping | hip_move_cm | end | 1.5 | good <= 10, bad >= 25 |
| Body stays vertical | lean_change_max_deg | end | 1 | good <= 8, bad >= 20 |
| Pull time | lift_s | mid | 0.5 | full marks 0.7 to 3, zero at <=0.3 or >=5 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### PUSH-UP (`pushup`, tier A, synthetic)
view side, tracked sho, rep starts top, min range 8 cm, min gap 1 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Chest depth | elbow_min_deg | mid | 2 | good <= 90, bad >= 120 |
| Full lockout | elbow_max_deg | start | 1 | good >= 165, bad <= 145 |
| Straight body line | body_line_min_deg | end | 2 | good >= 165, bad <= 145 |
| Controlled descent | lower_s | mid | 1 | good >= 1, bad <= 0.4 |
| Press time | lift_s | end | 0.5 | full marks 0.5 to 2, zero at <=0.2 or >=3.5 |

### BENT-OVER ROW (`row`, tier A, synthetic)
view side, tracked wri, rep starts auto, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Hinge angle held | lean_med_deg | start | 1 | full marks 35 to 75, zero at <=20 or >=85 |
| No torso swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Full stretch at the bottom | elbow_max_deg | start | 1 | good >= 160, bad <= 135 |
| Elbow pulled back | elbow_min_deg | mid | 1.5 | good <= 90, bad >= 125 |
| Squeeze at the top | top_hold_s | mid | 0.5 | good >= 0.4, bad <= 0.1 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### SQUAT (`squat`, tier A, synthetic)
view side, tracked sho, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Depth | hip_below_knee_cm | mid | 2 | good >= 0, bad <= -10 |
| Torso angle | lean_max_deg | mid | 1.5 | good <= 45, bad >= 70 |
| Knee bend | knee_min_deg | mid | 1 | good <= 100, bad >= 140 |
| Controlled descent | lower_s | mid | 1 | good >= 1.5, bad <= 0.6 |
| Ascent time | lift_s | end | 0.5 | full marks 0.6 to 2.5, zero at <=0.3 or >=4 |

### SQUAT (FRONT VIEW) (`squat_front`, tier A, synthetic)
view front, tracked sho, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Knees track over feet | knee_valgus_cm | mid | 2 | good <= 1.5, bad >= 5 |
| Hips level | hip_tilt_max_deg | mid | 1 | good <= 4, bad >= 10 |
| Shoulders level | sho_tilt_max_deg | mid | 1 | good <= 4, bad >= 10 |
| Depth | hip_below_knee_cm | mid | 1.5 | good >= -3, bad <= -15 |
| Controlled descent | lower_s | mid | 1 | good >= 1.5, bad <= 0.6 |

### CURL (BARBELL / HAMMER / CABLE) (`arm_curl_basic`, tier B, variant)
view side, tracked wri, rep starts bottom, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full extension at bottom | elbow_max_deg | start | 1 | good >= 160, bad <= 135 |
| Full curl at top | elbow_min_deg | mid | 1 | good <= 55, bad >= 85 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 4, bad >= 12 |
| Lowering time | lower_s | end | 1 | good >= 2, bad <= 1 |

### BENCH PRESS (BARBELL) (`bench_press`, tier B, structural)
view side, tracked wri, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | start | 1.5 | good >= 165, bad <= 145 |
| Depth | elbow_min_deg | mid | 2 | good <= 95, bad >= 125 |
| Controlled lowering | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |
| Press time | lift_s | end | 0.5 | full marks 0.6 to 2.5, zero at <=0.3 or >=4 |

### BULGARIAN SPLIT SQUAT (`bulgarian_split_squat`, tier B, variant)
view side, tracked hip, rep starts top, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Depth | knee_min_any_deg | mid | 2 | good <= 100, bad >= 130 |
| Torso angle | lean_max_deg | mid | 1.5 | good <= 25, bad >= 45 |
| Steady, no drifting | hip_move_cm | end | 1 | good <= 10, bad >= 25 |
| Controlled descent | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |

### CABLE CRUNCH (`cable_crunch`, tier B, structural)
view side, tracked sho, rep starts top, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Crunch depth | rom_cm | mid | 1.5 | good >= 20, bad <= 8 |
| Hips stay still | hip_move_cm | end | 1.5 | good <= 8, bad >= 20 |
| Controlled return | lift_s | end | 1 | good >= 1, bad <= 0.4 |

### CABLE FLY (`cable_fly`, tier B, synthetic)
view front, tracked wri, rep starts top, min range 25 cm, min gap 1.5 s, signal=wrist_sep

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Arms nearly straight | elbow_min_deg | mid | 1 | good >= 140, bad <= 110 |
| Shoulders stay down | shoulder_rise_cm | mid | 1 | good <= 2, bad >= 6 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 5, bad >= 12 |
| Pause at the peak | bottom_hold_s | mid | 0.5 | good >= 0.3, bad <= 0.05 |

### CABLE KICKBACK (`cable_kickback`, tier B, structural)
view side, tracked ank, rep starts bottom, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Kick-back range | rom_cm | mid | 1.5 | good >= 25, bad <= 10 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Pause at the peak | top_hold_s | mid | 0.5 | good >= 0.3, bad <= 0.05 |
| Controlled lowering | lower_s | end | 1 | good >= 1, bad <= 0.4 |

### CABLE LATERAL RAISE (`cable_lateral_raise`, tier B, variant)
view front, tracked wri, rep starts bottom, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Raise to shoulder height | wrist_above_shoulder_cm | mid | 1.5 | full marks -8 to 8, zero at <=-20 or >=22 |
| Arms nearly straight | elbow_min_deg | end | 1 | good >= 150, bad <= 115 |
| Shoulders stay down | shoulder_rise_cm | mid | 1 | good <= 2, bad >= 6 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### STANDING CALF RAISE (`calf_raise`, tier B, structural)
view side, tracked ank, rep starts bottom, min range 3 cm, min gap 1 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Heel rise | rom_cm | mid | 2 | good >= 6, bad <= 2 |
| Pause at the peak | top_hold_s | mid | 0.5 | good >= 0.3, bad <= 0 |
| Controlled lowering | lower_s | end | 1 | good >= 1, bad <= 0.4 |
| No body swing | lean_change_max_deg | end | 1 | good <= 4, bad >= 10 |

### CRUNCH (`crunch`, tier B, structural)
view side, tracked sho, rep starts bottom, min range 6 cm, min gap 1 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Curl-up height | rom_cm | mid | 1.5 | good >= 12, bad <= 5 |
| Pause at the peak | top_hold_s | mid | 0.5 | good >= 0.3, bad <= 0.05 |
| Controlled lowering | lower_s | end | 1 | good >= 1.2, bad <= 0.5 |

### BENCH PRESS (DUMBBELL) (`db_bench_press`, tier B, structural)
view side, tracked wri, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | start | 1.5 | good >= 165, bad <= 145 |
| Depth | elbow_min_deg | mid | 2 | good <= 85, bad >= 120 |
| Controlled lowering | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |
| Press time | lift_s | end | 0.5 | full marks 0.6 to 2.5, zero at <=0.3 or >=4 |

### DUMBBELL SHOULDER PRESS (`db_press`, tier B, structural)
view side, tracked wri, rep starts bottom, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | mid | 2 | good >= 165, bad <= 145 |
| Starting position | elbow_min_deg | start | 1 | good <= 85, bad >= 115 |
| No leaning back | lean_change_max_deg | end | 1.5 | good <= 5, bad >= 15 |
| Press time | lift_s | mid | 0.5 | full marks 0.7 to 2.5, zero at <=0.3 or >=4 |

### PARALLEL-BAR DIPS (`dips`, tier B, structural)
view side, tracked sho, rep starts top, min range 8 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Depth | elbow_min_deg | mid | 2 | good <= 90, bad >= 120 |
| Full lockout | elbow_max_deg | start | 1.5 | good >= 165, bad <= 145 |
| No kipping | hip_move_cm | end | 1 | good <= 10, bad >= 25 |
| Controlled descent | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |

### FACE PULL (`face_pull`, tier B, synthetic)
view side, tracked wri, rep starts top, min range 15 cm, min gap 1.5 s, signal=wrist_reach

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Elbows high | elbow_above_shoulder_cm | mid | 2 | good >= -3, bad <= -15 |
| No leaning back | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Pause at the peak | bottom_hold_s | mid | 0.5 | good >= 0.3, bad <= 0.05 |
| Controlled return | lift_s | end | 1 | good >= 1, bad <= 0.4 |

### FRONT SQUAT (`front_squat`, tier B, variant)
view side, tracked sho, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Depth | hip_below_knee_cm | mid | 2 | good >= 0, bad <= -10 |
| Torso angle | lean_max_deg | mid | 2 | good <= 35, bad >= 60 |
| Controlled descent | lower_s | mid | 1 | good >= 1.5, bad <= 0.6 |

### GOBLET SQUAT (`goblet_squat`, tier B, variant)
view side, tracked sho, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Depth | hip_below_knee_cm | mid | 2 | good >= 0, bad <= -10 |
| Torso angle | lean_max_deg | mid | 1.5 | good <= 40, bad >= 65 |
| Controlled descent | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |

### GOOD MORNING (`good_morning`, tier B, structural)
view side, tracked sho, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Hinge depth | hip_angle_min_deg | mid | 2 | good <= 105, bad >= 140 |
| Knees stay soft | knee_min_deg | mid | 1 | good >= 140, bad <= 115 |
| Hips fully open | hip_angle_max_deg | end | 1.5 | good >= 168, bad <= 150 |
| Controlled lowering | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |

### HANGING LEG RAISE (`hanging_leg_raise`, tier B, synthetic)
view side, tracked ank, rep starts bottom, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Raise height | ankle_above_hip_cm | mid | 2 | good >= -5, bad <= -35 |
| No swinging | hip_move_cm | end | 1.5 | good <= 10, bad >= 25 |
| Controlled lowering | lower_s | end | 1 | good >= 1.2, bad <= 0.5 |

### HIP THRUST / GLUTE BRIDGE (`hip_bridge`, tier B, structural)
view side, tracked hip, rep starts bottom, min range 8 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Hips fully open | hip_angle_max_deg | mid | 2 | good >= 165, bad <= 145 |
| Pause at the peak | top_hold_s | mid | 0.5 | good >= 0.5, bad <= 0.1 |
| Controlled lowering | lower_s | end | 1 | good >= 1.2, bad <= 0.5 |
| Lift time | lift_s | mid | 0.5 | full marks 0.6 to 2.5, zero at <=0.3 or >=4 |

### HYPEREXTENSION (`hyperextension`, tier B, structural)
view side, tracked sho, rep starts auto, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Hips fully open | hip_angle_max_deg | mid | 1.5 | good >= 165, bad <= 145 |
| Lowering depth | rom_cm | mid | 1 | good >= 20, bad <= 8 |
| Controlled lowering | lower_s | end | 1 | good >= 1.2, bad <= 0.5 |
| Raise time | lift_s | end | 0.5 | full marks 0.6 to 2.5, zero at <=0.3 or >=4 |

### INCLINE DUMBBELL CURL (`incline_curl`, tier B, structural)
view side, tracked wri, rep starts bottom, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full stretch at bottom | elbow_max_deg | start | 1 | good >= 150, bad <= 125 |
| Full curl at top | elbow_min_deg | mid | 1 | good <= 55, bad >= 85 |
| Elbows stay put | elbow_travel_cm | end | 1.5 | good <= 6, bad >= 16 |
| Lowering time | lower_s | end | 1 | good >= 2, bad <= 1 |

### LAT PULLDOWN (`lat_pulldown`, tier B, structural)
view side, tracked wri, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full stretch | elbow_max_deg | start | 1 | good >= 160, bad <= 135 |
| Pull to the chest | elbow_min_deg | mid | 2 | good <= 85, bad >= 115 |
| No body swing | lean_change_max_deg | end | 1 | good <= 10, bad >= 22 |
| Controlled return | lift_s | end | 1 | good >= 1.2, bad <= 0.5 |

### OVERHEAD CABLE EXTENSION (`overhead_extension`, tier B, structural)
view side, tracked wri, rep starts bottom, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | mid | 2 | good >= 165, bad <= 140 |
| Elbows stay put | elbow_travel_cm | end | 1.5 | good <= 8, bad >= 20 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Controlled lowering | lower_s | end | 1 | good >= 1.2, bad <= 0.5 |

### PLANK (`plank`, tier B, synthetic)
view side, tracked sho, rep starts top, min range 0 cm, min gap 1.5 s, kind=hold

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Hold time | bottom_hold_s | end | 1 | good >= 30, bad <= 10 |
| Straight body line (average) | body_line_mean_deg | end | 1.5 | good >= 168, bad <= 150 |
| Straight body line (worst moment) | body_line_min_deg | end | 1 | good >= 160, bad <= 140 |

### REAR-DELT FLY (`rear_delt_fly`, tier B, structural)
view front, tracked wri, rep starts bottom, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Arms nearly straight | elbow_min_deg | mid | 1 | good >= 150, bad <= 115 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 5, bad >= 12 |
| Raise time | lift_s | mid | 0.5 | full marks 0.7 to 2.5, zero at <=0.3 or >=4 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### DUMBBELL SHRUG (`shrug`, tier B, structural)
view side, tracked sho, rep starts bottom, min range 2.5 cm, min gap 1 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Shrug height | rom_cm | mid | 2 | good >= 4, bad <= 1.5 |
| Pause at the peak | top_hold_s | mid | 0.5 | good >= 0.3, bad <= 0 |
| Arms stay straight | elbow_min_deg | end | 1 | good >= 160, bad <= 135 |
| No body swing | lean_change_max_deg | end | 1 | good <= 4, bad >= 10 |

### SINGLE-ARM DUMBBELL ROW (`single_arm_row`, tier B, variant)
view side, tracked wri, rep starts bottom, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full stretch | elbow_max_deg | start | 1 | good >= 160, bad <= 135 |
| Elbow pulled back | elbow_min_deg | mid | 1.5 | good <= 90, bad >= 125 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### SKULL CRUSHER (`skull_crusher`, tier B, structural)
view side, tracked wri, rep starts top, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | start | 1.5 | good >= 165, bad <= 140 |
| Lowering depth | elbow_min_deg | mid | 1.5 | good <= 80, bad >= 110 |
| Elbows stay put | elbow_travel_cm | end | 1.5 | good <= 8, bad >= 20 |
| Controlled lowering | lower_s | mid | 1 | good >= 1.2, bad <= 0.5 |

### STRAIGHT-ARM PULLDOWN (`straight_arm_pulldown`, tier B, structural)
view side, tracked wri, rep starts top, min range 20 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Arms stay straight | elbow_min_deg | end | 1 | good >= 150, bad <= 120 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Controlled return | lift_s | end | 1 | good >= 1.2, bad <= 0.5 |

### T-BAR ROW (`tbar_row`, tier B, variant)
view side, tracked wri, rep starts auto, min range 10 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Hinge angle held | lean_med_deg | start | 1 | full marks 35 to 75, zero at <=20 or >=85 |
| Elbow pulled back | elbow_min_deg | mid | 1.5 | good <= 95, bad >= 130 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### TRAP-BAR DEADLIFT (`trap_bar_deadlift`, tier B, variant)
view side, tracked wri, rep starts auto, min range 30 cm, min gap 2 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | hip_angle_max_deg | mid | 1.5 | good >= 170, bad <= 150 |
| Hips and chest rise together | hip_rise_lead_s | mid | 1.5 | good <= 0.2, bad >= 0.6 |
| Arms stay straight | elbow_min_deg | end | 1 | good >= 165, bad <= 140 |
| Controlled lowering | lower_s | end | 1 | good >= 1.5, bad <= 0.7 |

### TRICEPS PUSHDOWN (`triceps_pushdown`, tier B, structural)
view side, tracked wri, rep starts top, min range 15 cm, min gap 1.5 s

| item | metric | judged at | weight | thresholds |
|---|---|---|---|---|
| Full lockout | elbow_max_deg | mid | 2 | good >= 165, bad <= 140 |
| Elbows stay put | elbow_travel_cm | end | 1.5 | good <= 6, bad >= 15 |
| No body swing | lean_change_max_deg | end | 1.5 | good <= 6, bad >= 15 |
| Controlled return | lift_s | end | 1 | good >= 1, bad <= 0.4 |
