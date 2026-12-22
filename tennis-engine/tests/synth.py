'''Synthetic side-view bicep curl: a skeleton with known motion, plus a video of it.'''
import cv2
import numpy as np
from engine.schema import KP

FPS, WPX, HPX = 30, 720, 1280
PX_PER_CM, HEIGHT_CM, FLOOR_Y, CX = 4.0, 175.0, 1150.0, 360.0


def min_jerk(tau):
    tau = np.clip(tau, 0, 1)
    return 10 * tau**3 - 15 * tau**4 + 6 * tau**5


# (lift_s, hold_s, lower_s, rest_s, alpha_max_deg, lean_amp_deg)
REPS = [(1.4, 0.5, 2.4, 0.6, 140, 0), (1.3, 0.4, 2.2, 0.6, 140, 0),
        (1.0, 0.0, 0.7, 0.6, 140, 14), (1.4, 0.3, 2.3, 0.6, 95, 0)]
LEAD, TAIL = 1.0, 1.0


def timeline(t, reps=REPS):
    '''Returns forearm angle alpha (0 = hanging straight) and torso lean in degrees at time t.'''
    u = t - LEAD
    for lift, hold, lower, rest, amax, lean in reps:
        dur = lift + hold + lower + rest
        if u < dur:
            if u < 0:
                return 0.0, 0.0
            if u < lift:
                f = min_jerk(u / lift)
                return amax * f, lean * np.sin(np.pi * u / lift)
            if u < lift + hold:
                return float(amax), 0.0
            if u < lift + hold + lower:
                return amax * (1 - min_jerk((u - lift - hold) / lower)), 0.0
            return 0.0, 0.0
        u -= dur
    return 0.0, 0.0


def total_s(reps=REPS):
    return LEAD + sum(sum(r[:4]) for r in reps) + TAIL


def pose_at(t, reps=REPS):
    alpha, lean = timeline(t, reps)
    s = PX_PER_CM * HEIGHT_CM / 700.0 * 1.0           # = 1.0 at 4 px/cm and 175 cm
    y = lambda frac: FLOOR_Y - frac * HEIGHT_CM * PX_PER_CM
    hip = np.array([CX, y(0.53)])
    base = {'nose': np.array([CX, y(0.93)]), 'sho': np.array([CX, y(0.818)])}
    th = np.radians(lean)

    def rot(p):
        v = p - hip
        return hip + np.array([v[0] * np.cos(th) - v[1] * np.sin(th), v[0] * np.sin(th) + v[1] * np.cos(th)])

    sho, nose = rot(base['sho']), rot(base['nose'])
    elb = rot(base['sho'] + np.array([0.0, 130.0]))
    a = np.radians(alpha)
    wri = elb + 102.0 * np.array([np.sin(a), np.cos(a)])
    knee, ank = np.array([CX, y(0.285)]), np.array([CX, y(0.039)])
    pts = np.zeros((17, 2))
    pts[KP['nose']] = nose
    for k in ('eye', 'ear'):
        pts[KP['l_' + k]] = pts[KP['r_' + k]] = nose
    for name, p in (('sho', sho), ('elb', elb), ('wri', wri), ('hip', hip), ('knee', knee), ('ank', ank)):
        pts[KP['l_' + name]] = p + np.array([6.0, 0.0])
        pts[KP['r_' + name]] = p - np.array([6.0, 0.0])
    return pts


class SynthPose:
    '''Pose backend that ignores the image and returns the scripted skeleton frame by frame.'''
    def __init__(self, reps=REPS):
        self.i, self.reps = 0, reps

    def __call__(self, frame):
        pts = pose_at(self.i / FPS, self.reps)
        self.i += 1
        conf = np.full(17, 0.95)
        conf[[KP[n] for n in ('r_sho', 'r_elb', 'r_wri', 'r_hip', 'r_knee', 'r_ank')]] = 0.6
        return pts[None], conf[None]


def write_video(path, reps=REPS):
    vw = cv2.VideoWriter(path, cv2.VideoWriter_fourcc(*'mp4v'), FPS, (WPX, HPX))
    n = int(total_s(reps) * FPS)
    for i in range(n):
        img = np.full((HPX, WPX, 3), (70, 66, 60), np.uint8)
        cv2.line(img, (0, int(FLOOR_Y)), (WPX, int(FLOOR_Y)), (110, 110, 110), 3)
        p = pose_at(i / FPS, reps)
        for a, b in [(5, 7), (7, 9), (5, 11), (11, 13), (13, 15), (0, 5)]:
            cv2.line(img, tuple(map(int, p[a])), tuple(map(int, p[b])), (200, 200, 200), 14)
        cv2.circle(img, tuple(map(int, p[0])), 40, (200, 200, 200), -1)
        vw.write(img)
    vw.release()
    return path
