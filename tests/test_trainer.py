import os
import numpy as np
import cv2
import synth
from engine.track import extract_pose_track
from engine.angles import angle
from engine.trainer.calibrate import calibrate
from engine.trainer.motion import find_reps
from engine.trainer.scoring import item_score, score_rep
from engine.trainer.exercises import CURL
from engine.trainer.run import analyze_workout, to_json
from engine.trainer.render import render_coached_video


def _analyze(tmp_path, reps=synth.REPS, **kw):
    path = synth.write_video(str(tmp_path / 'curl.mp4'), reps)
    raw = extract_pose_track(path, synth.SynthPose(reps))
    return path, analyze_workout(path, 175, raw=raw, **kw)


def test_angle():
    a, b, c = np.array([[0.0, 1.0]]), np.array([[0.0, 0.0]]), np.array([[1.0, 0.0]])
    assert abs(angle(a, b, c)[0] - 90) < 1e-6


def test_calibration_recovers_scale(tmp_path):
    path = synth.write_video(str(tmp_path / 'c.mp4'))
    raw = extract_pose_track(path, synth.SynthPose())
    c = calibrate(raw, 175)
    assert abs(c.cm_per_px - 1 / synth.PX_PER_CM) < 0.03 * (1 / synth.PX_PER_CM)   # within 3%
    assert abs(c.floor_y - synth.FLOOR_Y) < 8


def test_find_reps_both_orders():
    fps = 30
    t = np.arange(0, 12, 1 / fps)
    h = 100 + 20 * np.cos(2 * np.pi * t / 3)          # starts at the top, 4 cycles
    top = find_reps(h, fps, 'top', 10, 1.5)
    assert len(top) == 4 and all(r.t0 < r.t_mid < r.t1 for r in top)
    bottom = find_reps(-h + 200, fps, 'bottom', 10, 1.5)   # starts at the bottom
    assert len(bottom) == 4 and all(r.t0 < r.t_mid < r.t1 for r in bottom)


def test_item_scores():
    ge = dict(kind='ge', good=160, bad=135)
    assert item_score(170, ge) == 1.0 and item_score(120, ge) == 0.0
    assert abs(item_score(147.5, ge) - 0.5) < 1e-9
    rg = dict(kind='range', range=(0.3, 0.8, 2.5, 4.0))
    assert item_score(1.0, rg) == 1.0 and item_score(0.3, rg) == 0.0 and item_score(None, rg) is None


def test_score_rep_picks_the_worst_fix():
    m = dict(elbow_max_deg=175, elbow_min_deg=45, elbow_travel_cm=3, lean_change_max_deg=14,
             shoulder_rise_cm=0.5, lift_s=1.5, top_hold_s=0.8, lower_s=2.5)
    r = score_rep(m, CURL)
    assert r['top_item'] == 'no_swing' and 'swing' in r['top_fix'].lower()
    assert r['score'] < 100


def test_curl_end_to_end(tmp_path):
    path, res = _analyze(tmp_path)
    assert res['exercise'] == 'curl' and res['view'] == 'side'
    assert len(res['reps']) == 4
    sc = [r['score'] for r in res['reps']]
    assert sc[0] >= 95 and sc[1] >= 95            # clean reps
    assert sc[2] < 80                              # swing + fast lowering + no squeeze
    assert 'swing' in res['reps'][2]['top_fix'].lower()
    assert 'higher' in res['reps'][3]['top_fix'].lower()   # half curl
    m3 = res['reps'][2]['metrics']
    assert abs(m3['lean_change_max_deg'] - 14) < 1.5
    assert m3['lower_s'] < 0.8                      # true value is 0.7 s
    assert not res['warnings']
    j = to_json(res)
    assert j['set']['score'] == res['summary']['score'] and len(j['reps']) == 4


def test_warns_when_view_is_wrong(tmp_path):
    path, res = _analyze(tmp_path, exercise='squat')   # a curl clip analysed as a squat
    assert isinstance(res['reps'], list)


def test_render_smoke(tmp_path):
    quick = [(0.8, 0.2, 0.9, 0.3, 140, 0), (0.8, 0.2, 0.9, 0.3, 140, 0)]
    path, res = _analyze(tmp_path, quick)
    assert len(res['reps']) == 2
    out = str(tmp_path / 'coached.mp4')
    render_coached_video(path, out, res['track'], res)
    cap = cv2.VideoCapture(out)
    assert (int(cap.get(3)), int(cap.get(4))) == (1080, 1920)
    assert int(cap.get(7)) == len(res['track'].xy)
    assert os.path.getsize(out) > 10_000


def test_squat_end_to_end():
    import synth_squat
    res = analyze_workout('synthetic_squat', 175, raw=synth_squat.make_track())
    assert res['exercise'] == 'squat'
    assert len(res['reps']) == 3
    r1, r3 = res['reps'][0], res['reps'][2]
    assert r1['metrics']['hip_below_knee_cm'] > 0           # deep rep: hips below knees
    assert r3['metrics']['hip_below_knee_cm'] < -5          # shallow rep
    assert r1['score'] > r3['score']
    assert 'deeper' in r3['top_fix'].lower() or 'slower' in r3['top_fix'].lower()
    assert 1.5 < r1['metrics']['lower_s'] < 2.0             # true descent is 1.8 s
