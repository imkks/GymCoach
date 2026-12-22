import json
import pytest
import synth_fk as F
from engine.trainer.run import analyze_workout, to_json
from engine.trainer.exercises import PRESETS, with_overrides


def run(track, **kw):
    return analyze_workout('x', 175, raw=track, **kw)


def passed(rep, item_id):
    return next(i for i in rep['items'] if i['id'] == item_id)['passed']


def test_deadlift():
    res = run(F.deadlift_track())
    assert res['identified']['name'] == 'deadlift' and len(res['reps']) == 3
    assert res['reps'][0]['score'] >= 95 and res['reps'][1]['score'] >= 95
    r3 = res['reps'][2]
    assert passed(r3, 'hips_shoot') is False and r3['score'] < 80       # hips rose before the chest
    assert passed(res['reps'][0], 'hips_shoot') is True
    assert not res['warnings']


def test_row():
    res = run(F.row_track())
    assert res['identified']['name'] == 'row' and len(res['reps']) == 4
    assert res['reps'][0]['score'] >= 90 and res['reps'][1]['score'] >= 90   # rep 2 is not hurt by rep 3's heave
    assert 'heav' in res['reps'][2]['top_fix'].lower()
    assert 'elbow' in res['reps'][3]['top_fix'].lower()
    assert not res['warnings']


def test_pullup():
    res = run(F.pullup_track())
    assert res['identified']['name'] == 'pullup' and len(res['reps']) == 4
    assert [r['score'] for r in res['reps']][0] == 100 and res['reps'][3]['score'] == 100
    assert 'higher' in res['reps'][2]['top_fix'].lower()
    assert passed(res['reps'][2], 'no_kip') is False


def test_pushup():
    res = run(F.pushup_track())
    assert res['identified']['name'] == 'pushup' and len(res['reps']) == 4
    assert res['reps'][0]['score'] >= 95
    assert 'lower' in res['reps'][2]['top_fix'].lower()
    assert 'line' in res['reps'][3]['top_fix'].lower()
    assert not res['warnings']


def test_lunge_and_overrides():
    res = run(F.lunge_track())
    assert res['identified']['name'] == 'lunge' and len(res['reps']) == 3
    assert res['reps'][0]['score'] >= 95
    assert 'slower' in res['reps'][2]['top_fix'].lower()
    assert passed(res['reps'][2], 'depth') is True
    strict = run(F.lunge_track(), overrides={'lunge': {'items': {'depth': {'good': 90, 'bad': 105}}}})
    assert passed(strict['reps'][2], 'depth') is False                # same footage, stricter parameters
    assert passed(strict['reps'][0], 'depth') is True


def test_squat_front():
    res = run(F.squat_front_track())
    assert res['identified']['name'] == 'squat_front' and res['view'] == 'front' and len(res['reps']) == 3
    assert res['reps'][0]['score'] >= 95
    assert 'knees out' in res['reps'][1]['top_fix'].lower()
    assert 'deeper' in res['reps'][2]['top_fix'].lower()


def test_lateral_raise():
    res = run(F.lateral_raise_track())
    assert res['identified']['name'] == 'lateral_raise' and res['view'] == 'front' and len(res['reps']) == 3
    assert res['reps'][0]['score'] >= 95
    assert 'higher' in res['reps'][2]['top_fix'].lower()


def test_wrong_exercise_gives_view_warning():
    res = run(F.lateral_raise_track(), exercise='curl')        # front-view clip analysed as a side-view lift
    assert any('camera' in w.lower() for w in res['warnings'])


def test_overrides_api(tmp_path):
    o = with_overrides({'curl': {'min_range_cm': 11, 'items': {'no_swing': {'good': 3.0}}}})
    assert o['curl']['min_range_cm'] == 11 and PRESETS['curl']['min_range_cm'] == 15      # original untouched
    assert next(i for i in o['curl']['items'] if i['id'] == 'no_swing')['good'] == 3.0
    with pytest.raises(KeyError):
        with_overrides({'nope': {}})
    with pytest.raises(KeyError):
        with_overrides({'curl': {'items': {'nope': {}}}})
    p = tmp_path / 'mine.json'
    p.write_text(json.dumps({'lunge': {'items': {'depth': {'good': 90, 'bad': 105}}}}))
    res = run(F.lunge_track(), overrides=str(p))                     # parameters from a JSON file
    assert passed(res['reps'][2], 'depth') is False


def test_json_is_serializable():
    res = run(F.row_track())
    json.dumps(to_json(res))
