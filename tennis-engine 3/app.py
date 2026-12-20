'''Upload page: drop in a gym video, get the rep count, stats, fixes and the coached video.

Colab:   !pip -q install gradio mediapipe
         import sys; sys.path.insert(0, '/content/tennis-engine')
         from app import build_ui; build_ui().launch(share=True, debug=True)
Local:   python app.py
'''
import json
import os
import tempfile

from engine.trainer.exercises import PRESETS

_BACKENDS = {}
TABLE_HEADER = ['Rep', 'Score', 'Lift s', 'Lower s', 'Peak m/s', 'Avg m/s', 'Range cm', 'Fix']


def get_backend(name):
    if name not in _BACKENDS:
        from engine.pose import MediaPipePose, RTMLibPose
        _BACKENDS[name] = RTMLibPose(device='cuda') if name == 'rtmlib (GPU)' else MediaPipePose()
    return _BACKENDS[name]


def process(video, height_cm, exercise='auto', backend_name='mediapipe', overrides_json='',
            use_claude=False, backend=None, render=True):
    '''Returns (coached_video_path, table_rows, summary_markdown, report_json_text).'''
    from engine.trainer.run import analyze_workout, to_json
    if not video:
        return None, [], 'Upload a video first.', ''
    try:
        ov = json.loads(overrides_json) if overrides_json and overrides_json.strip() else None
        res = analyze_workout(video, float(height_cm), backend or get_backend(backend_name),
                              None if exercise in (None, '', 'auto') else exercise, overrides=ov)
    except Exception as e:                       # show the reason instead of a stack trace
        return None, [], '**Could not analyze this video:** %s' % e, ''
    rep = to_json(res)
    rows = [[r['rep'], r['score'], r['metrics']['lift_s'], r['metrics']['lower_s'], r['metrics']['peak_speed_ms'],
             r['metrics']['avg_speed_ms'], r['metrics']['rom_cm'], r['top_fix'] or 'Good rep']
            for r in rep['reps']]
    rows = [[round(v, 2) if isinstance(v, float) else v for v in row] for row in rows]
    s = rep['set']
    md = ['### %s  |  %s view' % (res['label'], rep['camera_view']),
          '**Set score: %s / 100** over %s reps' % (s['score'], s['n_reps'])]
    if s.get('repeated'):
        md.append('**Repeated mistake:** %s (%d of %d reps)' % (s['repeated']['label'], s['repeated']['count'], s['repeated']['n_reps']))
    if s.get('fix_first'):
        md.append('**Fix first:** %s' % s['fix_first'])
    for w in rep['warnings']:
        md.append('> Warning: %s' % w)
    if use_claude:
        from engine.trainer.llm import coach_report
        out, problems = coach_report(rep)
        md.append('---\n**Coach says:** %s' % out.get('summary', ''))
        for fx in out.get('fixes', []):
            md.append('- **%s**: %s Cue: %s. Drill: %s' % (fx.get('title'), fx.get('why'), fx.get('cue'), fx.get('drill')))
        if out.get('good_news'):
            md.append(out['good_news'])
        md.append('_%s_' % out.get('safety_note', ''))
        if problems:
            md.append('_(coach text check: %s)_' % '; '.join(problems))
    path = None
    if render and res['reps']:
        from engine.trainer.render import render_coached_video
        path = os.path.join(tempfile.mkdtemp(), 'coached.mp4')
        render_coached_video(video, path, res['track'], res)
    return path, rows, '\n\n'.join(md), json.dumps(rep, indent=2)


def build_ui():
    import gradio as gr
    with gr.Blocks(title='Gym form coach') as demo:
        gr.Markdown('# Gym form coach\nFilm one set (side view for most lifts, front view for lateral raises and '
                    'front-view squats), whole body in frame, phone propped up. Upload it, enter your height.')
        with gr.Row():
            with gr.Column():
                video = gr.Video(label='Your set')
                height = gr.Number(value=175, label='Your height (cm)')
                exercise = gr.Dropdown(['auto'] + sorted(PRESETS), value='auto', label='Exercise')
                backend = gr.Dropdown(['mediapipe', 'rtmlib (GPU)'], value='mediapipe', label='Pose model')
                with gr.Accordion('Advanced', open=False):
                    overrides = gr.Textbox(lines=6, label='Your own parameters (JSON)',
                                           placeholder='{"curl": {"items": {"no_swing": {"good": 3, "bad": 10}}}}')
                    claude = gr.Checkbox(label='Also write a coaching report with Claude (needs ANTHROPIC_API_KEY)')
                go = gr.Button('Analyze', variant='primary')
            with gr.Column():
                out_video = gr.Video(label='Coached video')
                summary = gr.Markdown()
        table = gr.Dataframe(headers=TABLE_HEADER, label='Per rep', wrap=True)
        with gr.Accordion('Full report (JSON)', open=False):
            raw = gr.Code(language='json')
        go.click(process, [video, height, exercise, backend, overrides, claude], [out_video, table, summary, raw])
    return demo


if __name__ == '__main__':
    build_ui().launch(share=True)
