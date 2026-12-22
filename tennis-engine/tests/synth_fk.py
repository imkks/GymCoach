'''Scripted skeletons (forward / inverse kinematics) for deadlift, row, pull-up, push-up,
lunge, front-view squat and lateral raise. Used to test every exercise preset without video.'''
import numpy as np
from engine.schema import KP, PoseTrack, VideoMeta

FPS, WPX, HPX, PX, HCM, FLOOR, CX = 30, 720, 1280, 4.0, 175.0, 1150.0, 360.0
SHANK = THIGH = 172.0
TORSO, NECK, UARM, FARM = 202.0, 78.0, 130.0, 102.0
ANK_Y = FLOOR - 0.039 * HCM * PX


def mj(x):
    x = np.clip(x, 0, 1)
    return 10 * x**3 - 15 * x**4 + 6 * x**5


def progress(t, reps, lead=1.0):
    '''(p, rep, tau, phase): p 0 at the rest pose and 1 at the working pose. phase 1 = going to
    the working pose, 2 = pause there, 3 = coming back, 0 = rest. tau = fraction through the phase.'''
    u = t - lead
    if u < 0:
        return 0.0, reps[0], 0.0, 0
    for r in reps:
        d1, hold, d2, rest = r['d']
        tot = d1 + hold + d2 + rest
        if u < tot:
            if u < d1:
                return float(mj(u / d1)), r, u / d1, 1
            if u < d1 + hold:
                return 1.0, r, 1.0, 2
            if u < d1 + hold + d2:
                return float(1 - mj((u - d1 - hold) / d2)), r, (u - d1 - hold) / d2, 3
            return 0.0, r, 0.0, 0
        u -= tot
    return 0.0, reps[-1], 0.0, 0


def total_s(reps, lead=1.0, tail=1.0):
    return lead + sum(sum(r['d']) for r in reps) + tail


def up(a):
    a = np.radians(a)
    return np.array([np.sin(a), -np.cos(a)])


def dn(a):
    a = np.radians(a)
    return np.array([np.sin(a), np.cos(a)])


def ik2(p0, p1, l0, l1, bend=1):
    '''Middle joint of a two-link chain from p0 to p1; bend=+1 puts it on the +x side of the line.'''
    v = p1 - p0
    dist = np.linalg.norm(v)
    d = min(dist, l0 + l1 - 1e-6)
    a = (l0**2 - l1**2 + d**2) / (2 * d)
    hh = np.sqrt(max(l0**2 - a**2, 0.0))
    u = v / dist
    perp = np.array([-u[1], u[0]])
    if perp[0] * bend < 0:
        perp = -perp
    return p0 + a * u + hh * perp


def side_pts(near, far=None):
    pts = np.zeros((17, 2))
    far = far or {}
    pts[KP['nose']] = near['nose']
    for k in ('eye', 'ear'):
        pts[KP['l_' + k]] = pts[KP['r_' + k]] = near['nose']
    for n in ('sho', 'elb', 'wri', 'hip', 'knee', 'ank'):
        pts[KP['l_' + n]] = near[n] + np.array([6.0, 0.0])
        pts[KP['r_' + n]] = far.get(n, near[n]) - np.array([6.0, 0.0])
    return pts


def make_track(pose_fn, reps, name, side_view=True):
    T = int(total_s(reps) * FPS)
    xy = np.stack([pose_fn(i / FPS) for i in range(T)])
    conf = np.full((T, 17), 0.95)
    if side_view:                                  # far side less visible, so the near side is chosen
        conf[:, [KP['r_' + n] for n in ('sho', 'elb', 'wri', 'hip', 'knee', 'ank')]] = 0.6
    return PoseTrack(VideoMeta(name, FPS, WPX, HPX, T), xy, conf, np.ones(T, dtype=bool))


def _standing_chain(sh, th, to):
    ank = np.array([CX, ANK_Y])
    knee = ank + SHANK * up(sh)
    hip = knee + THIGH * up(th)
    sho = hip + TORSO * up(to)
    return ank, knee, hip, sho


# ---------------------------------------------------------------- deadlift
DEADLIFT_REPS = [dict(d=(1.6, 0.3, 2.0, 0.8)), dict(d=(1.5, 0.3, 2.0, 0.8)),
                 dict(d=(1.5, 0.2, 0.5, 0.8), shoot=True)]


def deadlift_track(reps=DEADLIFT_REPS):
    def pose(t):
        p, r, tau, ph = progress(t, reps)
        shoot = ph == 1 and r.get('shoot')
        pl = float(mj(min(1.0, tau / 0.5))) if shoot else p                  # legs straighten early
        pt = float(mj(np.clip((tau - 0.45) / 0.55, 0, 1))) if shoot else p   # chest follows late
        to = 66 * (1 - pt) + (14 * np.sin(np.pi * min(1.0, tau / 0.5)) if shoot else 0)
        ank, knee, hip, sho = _standing_chain(8 * (1 - pl), -76.2 * (1 - pl), to)
        near = dict(nose=sho + NECK * up(to), sho=sho, elb=sho + [0, UARM], wri=sho + [0, UARM + FARM],
                    hip=hip, knee=knee, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_deadlift')


# ---------------------------------------------------------------- bent-over row
ROW_REPS = [dict(d=(1.0, 0.5, 2.0, 0.6)), dict(d=(1.0, 0.5, 2.0, 0.6)),
            dict(d=(0.8, 0.0, 0.5, 0.6), swing=14), dict(d=(1.0, 0.4, 2.0, 0.6), k=0.75)]


def row_track(reps=ROW_REPS):
    def pose(t):
        p, r, tau, ph = progress(t, reps)
        k = r.get('k', 1.0)
        lean = 60 + (r.get('swing', 0) * np.sin(np.pi * p) if ph in (1, 3) else 0)
        ank, knee, hip, sho = _standing_chain(6, -14, lean)
        a_u, a_f = -75 * p * k, 10 * p * k
        elb = sho + UARM * dn(a_u)
        near = dict(nose=sho + NECK * up(lean), sho=sho, elb=elb, wri=elb + FARM * dn(a_f), hip=hip, knee=knee, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_row')


# ---------------------------------------------------------------- pull-up
PULLUP_REPS = [dict(d=(1.4, 0.3, 2.2, 0.8)), dict(d=(1.4, 0.3, 2.2, 0.8)),
               dict(d=(1.0, 0.0, 0.5, 0.8), rise=110, kip=90), dict(d=(1.4, 0.3, 2.2, 0.8))]
S0Y = 560.0


def pullup_track(reps=PULLUP_REPS):
    bar = np.array([CX, S0Y - UARM - FARM])

    def pose(t):
        p, r, tau, ph = progress(t, reps)
        sho = np.array([CX, S0Y - r.get('rise', 170.0) * p])
        kip = r.get('kip', 0.0) * np.sin(np.pi * p)
        hip = sho + [kip, TORSO]
        knee = hip + [kip * 0.6, THIGH]
        ank = knee + [kip * 0.3, SHANK]
        near = dict(nose=sho + [0, -NECK], sho=sho, elb=ik2(sho, bar, UARM, FARM, 1), wri=bar, hip=hip, knee=knee, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_pullup')


# ---------------------------------------------------------------- push-up
PUSHUP_REPS = [dict(d=(1.6, 0.3, 1.0, 0.6), h=158), dict(d=(1.6, 0.3, 1.0, 0.6), h=158),
               dict(d=(1.6, 0.3, 1.0, 0.6), h=190), dict(d=(1.6, 0.3, 1.0, 0.6), h=158, sag=60)]


def pushup_track(reps=PUSHUP_REPS):
    body = TORSO + THIGH + SHANK
    x_hands = 560.0                                  # shifted right so the whole plank fits in the frame
    ax = x_hands - np.sqrt(body**2 - 232.0**2)
    wrist = np.array([x_hands, ANK_Y])

    def pose(t):
        p, r, tau, ph = progress(t, reps)
        h = 232.0 + (r['h'] - 232.0) * p
        ank = np.array([ax, ANK_Y])
        sho = np.array([ax + np.sqrt(body**2 - h**2), ANK_Y - h])
        u = (sho - ank) / body
        perp = np.array([u[1], -u[0]])
        sag = r.get('sag', 0.0) * np.sin(np.pi * p)
        hip = ank + u * (SHANK + THIGH) + perp * 0 - np.array([0.0, -sag])
        knee = ank + u * SHANK
        near = dict(nose=sho + u * NECK, sho=sho, elb=ik2(sho, wrist, UARM, FARM, 1), wri=wrist, hip=hip, knee=knee, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_pushup')


# ---------------------------------------------------------------- stationary lunge
LUNGE_REPS = [dict(d=(1.8, 0.3, 1.2, 0.8), hy=170), dict(d=(1.8, 0.3, 1.2, 0.8), hy=170),
              dict(d=(0.5, 0.0, 0.6, 0.8), hy=255)]


def lunge_track(reps=LUNGE_REPS):
    front, rear = np.array([CX + 150, ANK_Y]), np.array([CX - 150, ANK_Y - 30])

    def pose(t):
        p, r, tau, ph = progress(t, reps)
        hy = 300.0 + (r['hy'] - 300.0) * p
        hip = np.array([CX, ANK_Y - hy])
        sho = hip + TORSO * up(8)
        near = dict(nose=sho + NECK * up(8), sho=sho, elb=sho + [0, UARM], wri=sho + [0, UARM + FARM], hip=hip,
                    knee=ik2(front, hip, SHANK, THIGH, 1), ank=front)
        far = dict(knee=ik2(rear, hip, SHANK, THIGH, 1), ank=rear)
        return side_pts(near, far)
    return make_track(pose, reps, 'synthetic_lunge')


# ---------------------------------------------------------------- front-view squat
SQF_REPS = [dict(d=(1.8, 0.3, 1.2, 0.8), depth=1.0), dict(d=(1.8, 0.3, 1.2, 0.8), depth=1.0, valg=30),
            dict(d=(0.6, 0.0, 0.6, 0.8), depth=0.5)]


def squat_front_track(reps=SQF_REPS):
    def pose(t):
        p, r, tau, ph = progress(t, reps)
        d = r['depth'] * p
        hy = FLOOR - 0.53 * HCM * PX + 230.0 * d
        pts = np.zeros((17, 2))
        sho_y = hy - TORSO
        pts[KP['nose']] = (CX, sho_y - NECK)
        for k in ('eye', 'ear'):
            pts[KP['l_' + k]] = pts[KP['r_' + k]] = pts[KP['nose']]
        valg = r.get('valg', 0.0) * np.sin(np.pi * p)
        for side, sg in (('l', 1), ('r', -1)):
            hip = np.array([CX + sg * 35, hy])
            ank = np.array([CX + sg * 90, ANK_Y])
            f = 0.5 - 0.45 * d
            knee = np.array([hip[0] + f * (ank[0] - hip[0]) - sg * valg, hy + (ANK_Y - hy) * f])
            sho = np.array([CX + sg * 90, sho_y])
            pts[KP[side + '_hip']], pts[KP[side + '_knee']], pts[KP[side + '_ank']] = hip, knee, ank
            pts[KP[side + '_sho']] = sho
            pts[KP[side + '_elb']] = sho + [0, UARM]
            pts[KP[side + '_wri']] = sho + [0, UARM + FARM]
        return pts
    return make_track(pose, reps, 'synthetic_squat_front', side_view=False)


# ---------------------------------------------------------------- lateral raise (front view)
LR_REPS = [dict(d=(1.2, 0.3, 2.2, 0.6)), dict(d=(1.2, 0.3, 2.2, 0.6)),
           dict(d=(1.0, 0.0, 0.6, 0.6), phi=60, shrug=22, swing=10)]


def lateral_raise_track(reps=LR_REPS):
    def pose(t):
        p, r, tau, ph = progress(t, reps)
        phi = r.get('phi', 90.0) * p
        th = r.get('swing', 0.0) * np.sin(np.pi * p)
        hip = np.array([CX, FLOOR - 0.53 * HCM * PX])
        c = hip + TORSO * up(th)
        pts = np.zeros((17, 2))
        pts[KP['nose']] = c + NECK * up(th)
        for k in ('eye', 'ear'):
            pts[KP['l_' + k]] = pts[KP['r_' + k]] = pts[KP['nose']]
        shrug = r.get('shrug', 0.0) * np.sin(np.pi * p)
        for side, sg in (('l', 1), ('r', -1)):
            sho = c + [sg * 90, -shrug]
            elb = sho + UARM * np.array([sg * np.sin(np.radians(phi)), np.cos(np.radians(phi))])
            wri = elb + FARM * np.array([sg * np.sin(np.radians(phi)), np.cos(np.radians(phi))])
            pts[KP[side + '_sho']], pts[KP[side + '_elb']], pts[KP[side + '_wri']] = sho, elb, wri
            pts[KP[side + '_hip']] = hip + [sg * 35, 0]
            pts[KP[side + '_knee']] = [CX + sg * 45, FLOOR - 0.285 * HCM * PX]
            pts[KP[side + '_ank']] = [CX + sg * 60, ANK_Y]
        return pts
    return make_track(pose, reps, 'synthetic_lateral_raise', side_view=False)


def write_video(track, path):
    '''Draw the scripted skeleton as a stick figure so the renderer has real frames to work on.'''
    import cv2
    bones = [(5, 7), (7, 9), (5, 11), (11, 13), (13, 15), (0, 5), (6, 8), (8, 10), (6, 12), (12, 14), (14, 16), (5, 6), (11, 12)]
    vw = cv2.VideoWriter(path, cv2.VideoWriter_fourcc(*'mp4v'), FPS, (WPX, HPX))
    for pts in track.xy:
        img = np.full((HPX, WPX, 3), (70, 66, 60), np.uint8)
        cv2.line(img, (0, int(FLOOR)), (WPX, int(FLOOR)), (110, 110, 110), 3)
        for a, b in bones:
            cv2.line(img, tuple(int(v) for v in pts[a]), tuple(int(v) for v in pts[b]), (200, 200, 200), 12)
        cv2.circle(img, tuple(int(v) for v in pts[0]), 36, (200, 200, 200), -1)
        vw.write(img)
    vw.release()
    return path


# ---------------------------------------------------------------- cable fly (front view, wrists open -> together)
FLY_REPS = [dict(d=(1.4, 0.5, 2.0, 0.6)), dict(d=(1.4, 0.5, 2.0, 0.6)),
            dict(d=(0.8, 0.0, 0.5, 0.6), shrug=22, swing=12)]


def cable_fly_track(reps=FLY_REPS):
    def pose(t):
        p, r, tau, ph = progress(t, reps)
        phi = 70.0 - 55.0 * p                         # arms open (70) -> together in front (15)
        th = r.get('swing', 0.0) * np.sin(np.pi * p)
        shrug = r.get('shrug', 0.0) * np.sin(np.pi * p)
        hip = np.array([CX, FLOOR - 0.53 * HCM * PX])
        c = hip + TORSO * up(th)
        pts = np.zeros((17, 2))
        pts[KP['nose']] = c + NECK * up(th)
        for k in ('eye', 'ear'):
            pts[KP['l_' + k]] = pts[KP['r_' + k]] = pts[KP['nose']]
        for side, sg in (('l', 1), ('r', -1)):
            sho = c + [sg * 90, -shrug]
            d = np.array([sg * np.sin(np.radians(phi)), np.cos(np.radians(phi))])
            elb = sho + UARM * d
            pts[KP[side + '_sho']], pts[KP[side + '_elb']], pts[KP[side + '_wri']] = sho, elb, elb + FARM * d
            pts[KP[side + '_hip']] = hip + [sg * 35, 0]
            pts[KP[side + '_knee']] = [CX + sg * 45, FLOOR - 0.285 * HCM * PX]
            pts[KP[side + '_ank']] = [CX + sg * 60, ANK_Y]
        return pts
    return make_track(pose, reps, 'synthetic_cable_fly', side_view=False)


# ---------------------------------------------------------------- face pull (side view)
FP_REPS = [dict(d=(1.2, 0.5, 1.8, 0.6)), dict(d=(1.2, 0.5, 1.8, 0.6)),
           dict(d=(1.0, 0.0, 0.4, 0.6), elb_drop=55, lean=12)]


def face_pull_track(reps=FP_REPS):
    def pose(t):
        p, r, tau, ph = progress(t, reps)
        lean = r.get('lean', 0.0) * np.sin(np.pi * p)
        ank, knee, hip, sho = _standing_chain(0, 0, lean)
        drop = r.get('elb_drop', 0.0)
        elb = sho + np.array([130.0, 0.0]) + (np.array([-10.0, drop]) - np.array([130.0, 0.0])) * p
        wri = sho + np.array([232.0, 0.0]) + (np.array([60.0, -40.0 + drop]) - np.array([232.0, 0.0])) * p
        near = dict(nose=sho + NECK * up(lean), sho=sho, elb=elb, wri=wri, hip=hip, knee=knee, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_face_pull')


# ---------------------------------------------------------------- plank (timed hold, hips sag late)
PLANK_REPS = [dict(d=(0, 0, 0, 24.0))]


def plank_track(reps=PLANK_REPS):
    body = TORSO + THIGH + SHANK
    x_hands = 560.0
    ax = x_hands - np.sqrt(body**2 - 232.0**2)
    wrist = np.array([x_hands, ANK_Y])

    def pose(t):
        sag = 70.0 * float(np.clip((t - 12.0) / 8.0, 0, 1))
        ank = np.array([ax, ANK_Y])
        sho = np.array([x_hands, ANK_Y - 232.0])
        u = (sho - ank) / body
        hip = ank + u * (SHANK + THIGH) + np.array([0.0, sag])
        near = dict(nose=sho + u * NECK, sho=sho, elb=ik2(sho, wrist, UARM, FARM, 1), wri=wrist, hip=hip,
                    knee=ank + u * SHANK, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_plank')


# ---------------------------------------------------------------- hanging leg raise
HLR_REPS = [dict(d=(1.4, 0.3, 2.0, 0.8)), dict(d=(1.4, 0.3, 2.0, 0.8)),
            dict(d=(0.8, 0.0, 0.4, 0.8), theta=45, sway=70)]


def hanging_leg_raise_track(reps=HLR_REPS):
    bar = np.array([CX, S0Y - UARM - FARM])
    sho0 = np.array([CX, S0Y])

    def pose(t):
        p, r, tau, ph = progress(t, reps)
        theta = r.get('theta', 90.0) * p
        sway = r.get('sway', 0.0) * np.sin(np.pi * p)
        hip = sho0 + [sway, TORSO]
        knee = hip + THIGH * dn(theta)
        ank = hip + (THIGH + SHANK) * dn(theta)
        near = dict(nose=sho0 + [0, -NECK], sho=sho0, elb=ik2(sho0, bar, UARM, FARM, 1), wri=bar, hip=hip, knee=knee, ank=ank)
        return side_pts(near)
    return make_track(pose, reps, 'synthetic_hanging_leg_raise')
