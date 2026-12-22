'''Generate the reference files from the code itself, so they never drift:
    python -m engine.trainer.reference reference/
writes catalog.json (all 60 entries), presets.json (every preset with thresholds) and exercise_reference.md.
'''
import json
import os
import sys

from .catalog import CATALOG, VALIDATION
from .exercises import PRESETS


def _thr(it):
    if it['kind'] == 'range':
        r = it['range']
        return 'full marks %g to %g, zero at <=%g or >=%g' % (r[1], r[2], r[0], r[3])
    if it['kind'] == 'ge':
        return 'good >= %g, bad <= %g' % (it['good'], it['bad'])
    return 'good <= %g, bad >= %g' % (it['good'], it['bad'])


def markdown():
    out = ['# Exercise reference (generated)', '',
           'Tier A = full checklist scoring. Tier B = rep counting + 2-4 basic checks (starter configs). '
           'Tier C = log only. Every threshold is a placeholder for a coach to review.', '',
           '## Catalog', '', '| # | Exercise | Tier | Preset | Film from | Validation |', '|---|---|---|---|---|---|']
    for e in CATALOG:
        out.append('| %d | %s | %s | %s | %s | %s |' % (e['number'], e['name'], e['form_tier'], e['preset_key'] or '-',
                                                       e['camera_view'] or '-', e['validation']))
    out += ['', '## Presets', '']
    for key in sorted(PRESETS, key=lambda k: (PRESETS[k]['tier'], k)):
        p = PRESETS[key]
        extra = ''.join(', %s=%s' % (k, p[k]) for k in ('signal', 'kind') if k in p)
        out += ['### %s (`%s`, tier %s, %s)' % (p['label'], key, p['tier'], VALIDATION.get(key, 'structural')),
                'view %s, tracked %s, rep starts %s, min range %g cm, min gap %g s%s' % (
                    p['view'], p['joint'], p['start'], p['min_range_cm'], p['min_gap_s'], extra), '',
                '| item | metric | judged at | weight | thresholds |', '|---|---|---|---|---|']
        for it in p['items']:
            out.append('| %s | %s | %s | %g | %s |' % (it['label'], it['metric'], it['at'], it['weight'], _thr(it)))
        out.append('')
    return '\n'.join(out)


def write_all(folder):
    os.makedirs(folder, exist_ok=True)
    json.dump(CATALOG, open(os.path.join(folder, 'catalog.json'), 'w', encoding='utf-8'), indent=2, ensure_ascii=False)
    json.dump(PRESETS, open(os.path.join(folder, 'presets.json'), 'w', encoding='utf-8'), indent=2)
    open(os.path.join(folder, 'exercise_reference.md'), 'w', encoding='utf-8').write(markdown())


if __name__ == '__main__':
    write_all(sys.argv[1] if len(sys.argv) > 1 else 'reference')
    print('written')
