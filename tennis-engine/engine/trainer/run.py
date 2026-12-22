'''End to end: video + height -> reps, scores, fixes, JSON and a coached video.

    python -m engine.trainer.run clip.mp4 --height 178 --exercise curl --out coached.mp4
'''
import argparse
import json
from pathlib import Path
import numpy as np
from ..config import Config
from ..track import extract_pose_track, save_track, load_track
from ..clean import clean
from ..angles import pick_side
from ..preflight import view_check
from .calibrate import calibrate
from .exercises import PRESETS, with_overrides, load_overrides
from .identify import identify_exercise
from .metrics import build_series, rep_metrics
from .motion import find_reps, Rep
from .quality import quality_report
from .scoring import score_rep, summarize_set


def analyze_workout(video, height_cm, backend=None, exercise=None, cache_dir=None,
                    cfg=None, cm_per_px=None, raw=None, overrides=None):
    '''raw: optional PoseTrack (skips pose extraction, useful for tests and caching).
    overrides: dict (or path to a JSON file) with your own parameters per exercise, see
    exercises.with_overrides.'''
    cfg = cfg or Config(min_conf=0.3)
    if raw is None:
        cache = None
        if cache_dir:
            cache = Path(cache_dir) / ('__'.join(Path(video).with_suffix('').parts[-3:]) + '.npz')
        if cache is not None and cache.exists():
            raw = load_track(cache)
        else:
            raw = extract_pose_track(video, backend)
            if cache is not None:
                cache.parent.mkdir(parents=True, exist_ok=True)
                save_track(raw, cache)
    tr = clean(raw, cfg)
    side = pick_side(tr.conf)
    ident = identify_exercise(tr)
    if isinstance(overrides, (str, Path)):
        overrides = load_overrides(overrides)
    presets = with_overrides(overrides)
    name = exercise or ident['name']
    if name not in presets:
        raise ValueError('Could not identify the exercise (%s). Pass exercise= one of %s.'
                         % (ident['reason'], sorted(presets)))
    preset = presets[name]
    calib = calibrate(tr, height_cm, cfg.min_conf, cm_per_px)
    fps = tr.meta.fps
    signal = preset.get('signal', 'height')
    S = build_series(tr, calib, side, preset['joint'], signal=signal)
    if preset.get('kind') == 'hold':
        reps = _hold_reps(S, fps, preset.get('hold_body_line_min', 140))
    else:
        reps = find_reps(S['h'], fps, preset['start'], preset['min_range_cm'], preset['min_gap_s'])
    scored = []
    for rep in reps:
        m = rep_metrics(S, rep, fps)
        sc = score_rep(m, preset['items'])
        scored.append(dict(t0=rep.t0, t_mid=rep.t_mid, t1=rep.t1, start=rep.start, hold=rep.hold,
                           metrics=m, **sc))
    view, _ = view_check(tr)
    q = quality_report(tr, cfg, side, view, preset, len(reps))
    return dict(exercise=name, label=preset['label'], tier=preset.get('tier', 'A'),
                signal_label=preset.get('signal_label', 'WEIGHT HEIGHT'),
                signal_row={'wrist_sep': 'SPACING', 'wrist_reach': 'REACH'}.get(signal, 'HEIGHT'), identified=ident, view=view, side=side,
                calibration=calib, series=S, reps=scored, summary=summarize_set(scored),
                reliable=q['reliable'], warnings=q['warnings'], track=tr, fps=fps)


def _hold_reps(S, fps, min_body_line):
    '''Timed holds (plank): the longest stretch where the body line stays straight is one long rep.'''
    ok = np.nan_to_num(S['body_line'], nan=0.0) >= min_body_line
    best, i, n = (0, -1), 0, len(ok)
    while i < n:
        if ok[i]:
            j = i
            while j + 1 < n and ok[j + 1]:
                j += 1
            if j - i > best[1] - best[0]:
                best = (i, j)
            i = j + 1
        else:
            i += 1
    t0, t1 = best
    if t1 - t0 < int(1.0 * fps):
        return []
    return [Rep(t0, (t0 + t1) // 2, t1, 'top', (t0, t1), t0, t1)]


def to_json(result):
    '''Plain, serializable summary (no arrays or video).'''
    def clean_num(v):
        if isinstance(v, (np.floating, float)):
            return None if not np.isfinite(v) else round(float(v), 3)
        return v
    reps = [dict(rep=i + 1, start_s=round(r['t0'] / result['fps'], 2), end_s=round(r['t1'] / result['fps'], 2),
                 score=r['score'], top_fix=r['top_fix'],
                 metrics={k: clean_num(v) for k, v in r['metrics'].items()},
                 checklist=[{k: clean_num(v) for k, v in it.items() if k != 'weight'} for it in r['items']])
            for i, r in enumerate(result['reps'])]
    c = result['calibration']
    return dict(exercise=result['exercise'], tier=result.get('tier', 'A'), camera_view=result['view'],
                calibration=dict(cm_per_px=round(c.cm_per_px, 4), method=c.method, height_cm=round(c.height_cm, 1)),
                set=result['summary'], reps=reps, warnings=result['warnings'])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('video')
    ap.add_argument('--height', type=float, required=True, help='your height in cm')
    ap.add_argument('--exercise', choices=sorted(PRESETS))
    ap.add_argument('--out', default='coached.mp4')
    ap.add_argument('--json', default='report.json')
    ap.add_argument('--backend', choices=['rtmlib', 'mediapipe'], default='mediapipe')
    ap.add_argument('--device', default='cuda')
    ap.add_argument('--cache', default=None)
    ap.add_argument('--overrides', default=None, help='JSON file with your own parameters per exercise')
    ap.add_argument('--coach', action='store_true', help='also write a Claude coaching report (needs ANTHROPIC_API_KEY)')
    a = ap.parse_args()
    from ..pose import RTMLibPose, MediaPipePose
    backend = RTMLibPose(device=a.device) if a.backend == 'rtmlib' else MediaPipePose()
    res = analyze_workout(a.video, a.height, backend, a.exercise, a.cache, overrides=a.overrides)
    from .render import render_coached_video
    render_coached_video(a.video, a.out, res['track'], res)
    json.dump(to_json(res), open(a.json, 'w'), indent=2)
    print('exercise:', res['exercise'], '| reps:', len(res['reps']), '| set score:', res['summary']['score'])
    print('fix first:', res['summary'].get('fix_first'))
    for w in res['warnings']:
        print('WARNING:', w)
    if a.coach:
        from .llm import coach_report
        rep, problems = coach_report(to_json(res))
        print(json.dumps(rep, indent=2))
        if problems:
            print('VALIDATOR PROBLEMS:', problems)


if __name__ == '__main__':
    main()
