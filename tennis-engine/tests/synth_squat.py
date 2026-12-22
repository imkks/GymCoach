'''Synthetic side-view bodyweight squat built with two-link leg kinematics.'''
import numpy as np
from engine.schema import KP, PoseTrack, VideoMeta

FPS, WPX, HPX, PX_PER_CM, HEIGHT_CM, FLOOR_Y, CX = 30, 720, 1280, 4.0, 175.0, 1150.0, 360.0
THIGH = SHANK = 172.0
ANK = np.array([CX, FLOOR_Y - 0.039 * HEIGHT_CM * PX_PER_CM])


def mj(x):
    x = np.clip(x, 0, 1)
    return 10 * x**3 - 15 * x**4 + 6 * x**5


# (descent_s, hold_s, ascent_s, rest_s, depth 0..1)
REPS = [(1.8, 0.3, 1.2, 0.8, 1.0), (1.8, 0.3, 1.2, 0.8, 1.0), (0.5, 0.0, 0.6, 0.8, 0.5)]


def depth_at(t, reps=REPS, lead=1.0):
    u = t - lead
    for de, ho, asc, rest, dmax in reps:
        if u < 0:
            return 0.0
        if u < de + ho + asc + rest:
            if u < de:
                return dmax * mj(u / de)
            if u < de + ho:
                return dmax
            if u < de + ho + asc:
                return dmax * (1 - mj((u - de - ho) / asc))
            return 0.0
        u -= de + ho + asc + rest
    return 0.0


def pose_at(t, reps=REPS):
    d = depth_at(t, reps)
    stand_hip = np.array([CX, FLOOR_Y - 0.53 * HEIGHT_CM * PX_PER_CM])
    deep_hip = np.array([CX - 80.0, ANK[1] - 110.0])
    hip = stand_hip + d * (deep_hip - stand_hip)
    v = hip - ANK
    dist = np.linalg.norm(v)
    mid = ANK + v / 2
    off = np.sqrt(max(THIGH**2 - (dist / 2) ** 2, 0.0))
    perp = np.array([-v[1], v[0]]) / dist
    if perp[0] < 0:
        perp = -perp                                  # knee goes forward (+x)
    knee = mid + off * perp
    lean = np.radians(35.0 * d)
    up = np.array([np.sin(lean), -np.cos(lean)])
    sho = hip + 200.0 * up
    nose = sho + 78.0 * up
    elb = sho + np.array([0.0, 130.0])
    wri = elb + np.array([0.0, 102.0])
    pts = np.zeros((17, 2))
    pts[KP['nose']] = nose
    for k in ('eye', 'ear'):
        pts[KP['l_' + k]] = pts[KP['r_' + k]] = nose
    for name, p in (('sho', sho), ('elb', elb), ('wri', wri), ('hip', hip), ('knee', knee), ('ank', ANK)):
        pts[KP['l_' + name]] = p + np.array([6.0, 0.0])
        pts[KP['r_' + name]] = p - np.array([6.0, 0.0])
    return pts


def make_track(reps=REPS):
    T = int(FPS * (1.0 + sum(sum(r[:4]) for r in reps) + 1.0))
    xy = np.stack([pose_at(i / FPS, reps) for i in range(T)])
    conf = np.full((T, 17), 0.95)
    return PoseTrack(VideoMeta('synthetic_squat', FPS, WPX, HPX, T), xy, conf, np.ones(T, dtype=bool))
