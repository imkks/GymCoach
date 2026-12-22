'''Optional: turn the numeric report into a friendly coaching write-up with Claude.

Claude only sees numbers and the template fixes (never video). Every number it quotes is checked
against the report, and the template fixes remain the fallback if the call or the check fails.
'''
import json
import numpy as np

FENCE = chr(96) * 3

SYSTEM = '''You are a friendly, experienced strength coach reading a measured report of one set of an exercise.
You get the exercise, a set summary, and for each rep: a score out of 100, the metrics (cm, degrees, seconds, meters per second), the checklist results and a template fix.
Rules: use only the numbers provided and never invent measurements. Give at most three fixes, ordered by importance, each with one cue the person can say to themselves and one drill. Group related problems into one cause. If warnings say tracking or camera angle was poor, say how that limits what you can tell. Do not diagnose pain or injury and do not claim to prevent injury. Be encouraging and specific, in plain language.
Reply with one JSON object and nothing else. Keys: summary (string), fixes (list of objects with keys title, why, cue, drill, evidence), good_news (string), safety_note (string). evidence is a list of objects with keys metric and value, where value is a number copied from the report. safety_note must always remind the person to stop and get advice from a qualified professional if anything hurts.'''


def _numbers(report):
    pool = [report['set'].get('score'), report['set'].get('n_reps')]
    for r in report['reps']:
        pool.append(r.get('score'))
        pool.extend(r['metrics'].values())
        pool.extend(it.get('value') for it in r['checklist'])
    return [float(v) for v in pool if isinstance(v, (int, float)) and np.isfinite(v)]


def validate(out, report):
    '''Problems found in the model output (empty list = fine).'''
    problems, pool = [], _numbers(report)
    fixes = out.get('fixes', [])
    if len(fixes) > 3:
        problems.append('more than three fixes')
    if not out.get('safety_note'):
        problems.append('missing safety_note')
    for fx in fixes:
        for ev in fx.get('evidence', []):
            try:
                v = float(ev.get('value'))
            except (TypeError, ValueError):
                problems.append('non-numeric evidence for ' + str(ev.get('metric')))
                continue
            if not any(np.isclose(v, p, rtol=0.03, atol=0.05) for p in pool):
                problems.append('number not in the report: %s=%s' % (ev.get('metric'), ev.get('value')))
    return problems


def coach_report(report, model='claude-sonnet-5-5', client=None):
    '''report: the dict from run.to_json. Returns (coach_json, problems).
    If the model call fails, returns a template-only report and the error as a problem.'''
    slim = dict(exercise=report['exercise'], camera_view=report['camera_view'], set=report['set'],
                warnings=report['warnings'],
                reps=[dict(rep=r['rep'], score=r['score'], top_fix=r['top_fix'], metrics=r['metrics'],
                           checklist=[dict(label=i['label'], value=i['value'], passed=i['passed'])
                                      for i in r['checklist']]) for r in report['reps']])
    try:
        if client is None:
            import anthropic
            client = anthropic.Anthropic()
        msg = client.messages.create(model=model, max_tokens=1500, system=SYSTEM,
                                     messages=[{'role': 'user', 'content': json.dumps(slim)}])
        text = ''.join(b.text for b in msg.content if b.type == 'text').strip()
        text = text.replace(FENCE + 'json', '').replace(FENCE, '').strip()
        out = json.loads(text)
        problems = validate(out, report)
        if not problems:
            return out, []
        return out, problems
    except Exception as e:            # network, key, parse: fall back to the template fixes
        s = report['set']
        fallback = dict(summary='Set score %s/100 over %s reps.' % (s.get('score'), s.get('n_reps')),
                        fixes=[dict(title='Main fix', why='', cue=s.get('fix_first') or '', drill='', evidence=[])],
                        good_news='', safety_note='Stop and get advice from a qualified professional if anything hurts.')
        return fallback, ['llm unavailable: %s' % e]
