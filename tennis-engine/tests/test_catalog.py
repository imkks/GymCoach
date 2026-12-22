import json
import numpy as np
import pytest
import synth
import synth_fk as F
import synth_squat
from engine.schema import PoseTrack, VideoMeta
from engine.trainer.catalog import CATALOG, BY_ID, by_tier, to_json
from engine.trainer.exercises import PRESETS
from engine.trainer.run import analyze_workout
from engine.trainer.scoring import _fix_text, item_score

METRIC_KEYS = None


def metric_keys():
    global METRIC_KEYS
    if METRIC_KEYS is None:
        res = analyze_workout('x', 175, raw=F.row_track(), exercise='row')
        METRIC_KEYS = set(res['reps'][0]['metrics'])
    return METRIC_KEYS


def run(track, ex):
    return analyze_workout('x', 175, raw=track, exercise=ex)


def passed(rep, item_id):
    return next(i for i in rep['items'] if i['id'] == item_id)['passed']


def curl_track():
    T = int(synth.total_s() * synth.FPS)
    xy = np.stack([synth.pose_at(i / synth.FPS) for i in range(T)])
    return PoseTrack(VideoMeta('curl', synth.FPS, synth.WPX, synth.HPX, T), xy, synth.SynthPose().__call__(None)[1].repeat(T, 0), np.ones(T, bool))


# ------------------------------------------------------------------ catalog consistency
def test_catalog_shape():
    assert len(CATALOG) == 60
    assert [e['number'] for e in CATALOG] == list(range(1, 61))
    assert len(BY_ID) == 60
    assert {t: len(by_tier(t)) for t in 'ABC'} == {'A': 10, 'B': 36, 'C': 14}
    json.loads(to_json())


def test_catalog_entries_are_complete_and_linked():
    for e in CATALOG:
        for k in ('aliases', 'primary_muscles', 'equipment', 'cues', 'common_mistakes', 'alternatives'):
            assert e[k], (e['id'], k)
        assert e['logging_type'] in ('weight_reps', 'reps', 'time', 'weight_distance')
        assert e['difficulty'] in ('beginner', 'intermediate', 'advanced')
        assert e['default_rest_s'] > 0
        for a in e['alternatives']:
            assert a in BY_ID, (e['id'], a)
        if e['form_tier'] == 'C':
            assert e['preset_key'] is None and e['custom_template'] and e['validation'] == 'log_only'
        else:
            assert e['preset_key'] in PRESETS, e['id']
            assert PRESETS[e['preset_key']]['tier'] == e['form_tier'], e['id']
            assert e['camera_view'] == PRESETS[e['preset_key']]['view']
        for k in e['alt_preset_keys']:
            assert k in PRESETS


# ------------------------------------------------------------------ every preset is well formed
@pytest.mark.parametrize('key', sorted(PRESETS))
def test_preset_is_well_formed(key):
    p = PRESETS[key]
    assert p['tier'] in ('A', 'B')
    assert p['joint'] in ('wri', 'sho', 'hip', 'knee', 'ank')
    assert p['start'] in ('top', 'bottom', 'auto') and p['view'] in ('side', 'front')
    assert p['min_range_cm'] >= 0 and p['min_gap_s'] > 0
    assert p.get('signal', 'height') in ('height', 'wrist_sep', 'wrist_reach')
    n = len(p['items'])
    assert (2 <= n <= 4) if p['tier'] == 'B' else (4 <= n <= 8), (key, n)
    assert len({i['id'] for i in p['items']}) == n
    for it in p['items']:
        assert it['metric'] in metric_keys(), (key, it['id'], it['metric'])
        assert it['at'] in ('start', 'mid', 'end') and it['weight'] > 0
        if it['kind'] == 'range':
            r = it['range']
            assert r[0] < r[1] <= r[2] < r[3]
            vals = [r[0] - 1, r[3] + 1]
            assert it['fix_lo'] and it['fix_hi']
        else:
            assert it['kind'] in ('ge', 'le') and it['good'] != it['bad']
            assert (it['good'] > it['bad']) == (it['kind'] == 'ge'), (key, it['id'])
            vals = [it['good'], it['bad']]
        for v in vals:                                     # fix text formats and scoring runs
            assert _fix_text(it, float(v))
            assert item_score(float(v), it) is not None


# ------------------------------------------------------------------ Tier B variants of tested movements
def test_squat_variants():
    for ex in ('goblet_squat', 'front_squat'):
        res = run(synth_squat.make_track(), ex)
        assert len(res['reps']) == 3 and res['tier'] == 'B'
        assert res['reps'][0]['score'] >= 90 and res['reps'][2]['score'] < 70, ex
        assert passed(res['reps'][2], 'depth') is False


def test_bulgarian_split_squat():
    res = run(F.lunge_track(), 'bulgarian_split_squat')
    assert len(res['reps']) == 3 and res['reps'][0]['score'] >= 90
    assert 'slower' in res['reps'][2]['top_fix'].lower()


def test_trap_bar_deadlift():
    res = run(F.deadlift_track(), 'trap_bar_deadlift')
    assert len(res['reps']) == 3 and res['reps'][0]['score'] >= 90
    assert passed(res['reps'][2], 'hips_shoot') is False


def test_row_variants():
    for ex in ('single_arm_row', 'tbar_row'):
        res = run(F.row_track(), ex)
        assert len(res['reps']) == 4 and res['reps'][0]['score'] >= 85, ex
        assert passed(res['reps'][2], 'no_swing') is False, ex


def test_cable_lateral_raise_variant():
    res = run(F.lateral_raise_track(), 'cable_lateral_raise')
    assert len(res['reps']) == 3 and res['reps'][0]['score'] >= 90
    assert 'higher' in res['reps'][2]['top_fix'].lower()


def test_curl_variants():
    for ex in ('arm_curl_basic', 'incline_curl'):
        res = run(curl_track(), ex)
        assert len(res['reps']) == 4 and res['reps'][0]['score'] >= 90, ex
        assert res['reps'][2]['score'] < res['reps'][0]['score']


# ------------------------------------------------------------------ new capabilities
def test_cable_fly_uses_wrist_spacing():
    res = run(F.cable_fly_track(), 'cable_fly')
    assert res['view'] == 'front' and len(res['reps']) == 3 and res['signal_row'] == 'SPACING'
    assert res['reps'][0]['score'] >= 90
    assert res['reps'][2]['score'] < 70                       # swing, shrug, no pause
    assert passed(res['reps'][2], 'no_shrug') is False


def test_face_pull_uses_reach_and_elbow_height():
    res = run(F.face_pull_track(), 'face_pull')
    assert len(res['reps']) == 3 and res['signal_row'] == 'REACH'
    assert res['reps'][0]['score'] >= 90
    assert passed(res['reps'][2], 'elbows_high') is False and passed(res['reps'][2], 'no_lean_back') is False


def test_plank_hold():
    res = run(F.plank_track(), 'plank')
    assert len(res['reps']) == 1 and not any('Fewer' in w for w in res['warnings'])
    m = res['reps'][0]['metrics']
    assert m['bottom_hold_s'] > 20
    assert passed(res['reps'][0], 'worst_moment') is False      # hips sagged late in the hold
    assert 'sagged' in res['reps'][0]['top_fix'].lower() or 'line' in res['reps'][0]['top_fix'].lower()


def test_hanging_leg_raise():
    res = run(F.hanging_leg_raise_track(), 'hanging_leg_raise')
    assert len(res['reps']) == 3 and res['reps'][0]['score'] >= 90
    assert passed(res['reps'][2], 'raise') is False and passed(res['reps'][2], 'no_swing') is False
