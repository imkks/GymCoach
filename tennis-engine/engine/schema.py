from dataclasses import dataclass
import numpy as np

KP = dict(nose=0, l_eye=1, r_eye=2, l_ear=3, r_ear=4, l_sho=5, r_sho=6,
          l_elb=7, r_elb=8, l_wri=9, r_wri=10, l_hip=11, r_hip=12,
          l_knee=13, r_knee=14, l_ank=15, r_ank=16)
FLIP = [0, 2, 1, 4, 3, 6, 5, 8, 7, 10, 9, 12, 11, 14, 13, 16, 15]  # left <-> right


@dataclass
class VideoMeta:
    path: str
    fps: float
    width: int
    height: int
    n_frames: int


@dataclass
class PoseTrack:
    meta: VideoMeta
    xy: np.ndarray      # (T, 17, 2) pixels, y down
    conf: np.ndarray    # (T, 17)
    valid: np.ndarray   # (T,) bool, target player found in the frame


@dataclass
class Stroke:
    stroke_type: str    # 'forehand' or 'backhand'
    t_turn: int
    t_contact: int
    t_finish: int
    peak_speed: float
    quality: float
