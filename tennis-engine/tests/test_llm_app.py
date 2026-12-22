import json
from types import SimpleNamespace
import synth
import synth_fk as F
from engine.trainer.run import analyze_workout, to_json
from engine.trainer.llm import coach_report, validate


class FakeClient:
    def __init__(self, text=None, error=None):
        self.messages, self._text, self._error = self, text, error

    def create(self, **kw):
        if self._error:
            raise self._error
        return SimpleNamespace(content=[SimpleNamespace(type='text', text=self._text)])


def _report():
    return to_json(analyze_workout('x', 175, raw=F.row_track()))


def test_llm_accepts_numbers_from_the_report():
    rep = _report()
    ev = rep['reps'][2]['metrics']['lean_change_max_deg']
    out = dict(summary='ok', fixes=[dict(title='Stop heaving', why='w', cue='c', drill='d',
                                         evidence=[dict(metric='lean_change_max_deg', value=round(ev, 1))])],
               good_news='g', safety_note='Stop if anything hurts.')
    res, problems = coach_report(rep, client=FakeClient(json.dumps(out)))
    assert problems == [] and res['fixes'][0]['title'] == 'Stop heaving'


def test_llm_rejects_invented_numbers_and_missing_safety_note():
    rep = _report()
    bad = dict(summary='x', fixes=[dict(title='t', why='', cue='', drill='',
                                        evidence=[dict(metric='lean_change_max_deg', value=77.7)])])
    assert any('not in the report' in p for p in validate(bad, rep))
    assert any('safety_note' in p for p in validate(bad, rep))
    too_many = dict(summary='x', safety_note='s', fixes=[dict(title=str(i), evidence=[]) for i in range(4)])
    assert any('three' in p for p in validate(too_many, rep))


def test_llm_falls_back_when_the_call_fails():
    rep = _report()
    res, problems = coach_report(rep, client=FakeClient(error=RuntimeError('no key')))
    assert problems and 'unavailable' in problems[0] and res['safety_note']
    res, problems = coach_report(rep, client=FakeClient('not json'))
    assert problems and res['fixes']


def test_app_process(tmp_path):
    import app
    quick = [(0.8, 0.2, 0.9, 0.3, 140, 0), (0.8, 0.2, 0.9, 0.3, 140, 0)]
    video = synth.write_video(str(tmp_path / 'v.mp4'), quick)
    path, rows, md, js = app.process(video, 175, 'auto', backend=synth.SynthPose(quick))
    assert path and rows and len(rows) == 2 and rows[0][0] == 1
    assert 'Set score' in md and json.loads(js)['exercise'] == 'curl'
    assert app.process(None, 175)[2] == 'Upload a video first.'
    bad = app.process(video, 175, 'nope', backend=synth.SynthPose(quick), render=False)
    assert 'Could not analyze' in bad[2]
