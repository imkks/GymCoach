'''Checklist scoring, per-rep fix, and set summary.'''
import numpy as np

PASS = 0.7


def item_score(v, spec):
    if v is None or not np.isfinite(v):
        return None
    k = spec['kind']
    if k == 'ge':
        return float(np.clip((v - spec['bad']) / (spec['good'] - spec['bad']), 0, 1))
    if k == 'le':
        return float(np.clip((spec['bad'] - v) / (spec['bad'] - spec['good']), 0, 1))
    bl, gl, gh, bh = spec['range']
    if v < gl:
        return float(np.clip((v - bl) / (gl - bl), 0, 1))
    if v > gh:
        return float(np.clip((bh - v) / (bh - gh), 0, 1))
    return 1.0


def _fix_text(spec, v):
    fmt = dict(v=v, d=abs(180.0 - v), good=spec.get('good'), bad=spec.get('bad'))
    if spec['kind'] == 'range':
        fmt['lo'], fmt['hi'] = spec['range'][1], spec['range'][2]
        return (spec['fix_lo'] if v < fmt['lo'] else spec['fix_hi']).format(**fmt)
    return spec['fix'].format(**fmt)


def score_rep(metrics, items):
    '''Score one rep out of 100 on the checklist. Returns items with value, score and pass flag,
    plus the single most important fix.'''
    rows, num, den = [], 0.0, 0.0
    for spec in items:
        v = metrics.get(spec['metric'])
        s = item_score(v, spec)
        if s is None:
            rows.append(dict(id=spec['id'], label=spec['label'], at=spec['at'], value=None,
                             score=None, passed=None, fix=None))
            continue
        passed = s >= PASS
        rows.append(dict(id=spec['id'], label=spec['label'], at=spec['at'], value=float(v),
                         score=s, passed=passed, weight=spec['weight'],
                         fix=None if passed else _fix_text(spec, v)))
        num += spec['weight'] * s
        den += spec['weight']
    score = int(round(100 * num / den)) if den else None
    failing = [r for r in rows if r['passed'] is False]
    top = max(failing, key=lambda r: r['weight'] * (1 - r['score'])) if failing else None
    return dict(items=rows, score=score,
                top_fix=top['fix'] if top else None, top_item=top['id'] if top else None)


def summarize_set(scored):
    '''Set score and the mistake that repeats most across reps.'''
    if not scored:
        return dict(score=None, repeated=None, n_reps=0)
    scores = [r['score'] for r in scored if r['score'] is not None]
    counts, labels, fixes = {}, {}, {}
    for r in scored:
        for it in r['items']:
            if it['passed'] is False:
                counts[it['id']] = counts.get(it['id'], 0) + 1
                labels[it['id']] = it['label']
                fixes.setdefault(it['id'], []).append(it['fix'])
    repeated = None
    if counts:
        k = max(counts, key=counts.get)
        if counts[k] >= max(2, int(np.ceil(0.5 * len(scored)))):
            repeated = dict(id=k, label=labels[k], count=counts[k], n_reps=len(scored),
                            example_fix=fixes[k][0])
    best = int(np.argmax(scores)) + 1 if scores else None
    worst = int(np.argmin(scores)) + 1 if scores else None
    return dict(score=int(round(float(np.mean(scores)))) if scores else None,
                repeated=repeated, n_reps=len(scored), best_rep=best, worst_rep=worst,
                fix_first=repeated['example_fix'] if repeated else
                (next((r['top_fix'] for r in scored if r['top_fix']), None)))
