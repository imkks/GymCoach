import numpy as np
from .schema import KP, PoseTrack, VideoMeta
from .video import probe, iter_frames


def extract_pose_track(path, backend, max_frames=None):
    '''Run pose on every frame and keep one person: the largest at first,
    then the one whose hip center is nearest to the previous frame.
    POC assumption: one main person in the clip. Replace with ByteTrack later.'''
    meta = probe(path)
    xy, conf, valid = [], [], []
    prev = None
    for t, frame in iter_frames(path):
        if max_frames and t >= max_frames:
            break
        k, s = backend(frame)
        if len(k) == 0:
            xy.append(np.full((17, 2), np.nan))
            conf.append(np.zeros(17))
            valid.append(False)
            continue
        centers = k[:, [KP['l_hip'], KP['r_hip']]].mean(axis=1)
        if prev is None:
            areas = [np.ptp(p[:, 0]) * np.ptp(p[:, 1]) for p in k]
            i = int(np.argmax(areas))
        else:
            i = int(np.argmin(np.linalg.norm(centers - prev, axis=1)))
        prev = centers[i]
        xy.append(k[i])
        conf.append(s[i])
        valid.append(True)
    meta.n_frames = len(xy)
    return PoseTrack(meta, np.array(xy), np.array(conf), np.array(valid))


def save_track(tr, path):
    m = tr.meta
    np.savez_compressed(path, xy=tr.xy, conf=tr.conf, valid=tr.valid,
                        meta=np.array([m.path, m.fps, m.width, m.height, m.n_frames], dtype=object))


def load_track(path):
    z = np.load(path, allow_pickle=True)
    p, fps, w, h, n = z['meta']
    meta = VideoMeta(str(p), float(fps), int(w), int(h), int(n))
    return PoseTrack(meta, z['xy'], z['conf'], z['valid'])
