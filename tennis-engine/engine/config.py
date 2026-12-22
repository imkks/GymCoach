from dataclasses import dataclass


@dataclass
class Config:
    handedness: str = 'right'      # 'right' or 'left' (left is mirrored)
    camera: str = 'behind'         # 'behind' or 'front'
    min_conf: float = 0.3          # keypoint confidence gate (check score scale first)
    smooth_window: int = 9         # Savitzky-Golay window, odd, in frames
    smooth_poly: int = 2
    min_peak_speed: float = 6.0    # wrist speed peak, torso lengths per second
    edge_frac: float = 0.15        # swing edges are where speed < edge_frac * peak
    min_gap_s: float = 1.0         # minimum time between contacts
    min_swing_s: float = 0.15
    max_swing_s: float = 1.2
    min_stroke_quality: float = 0.5
    min_strokes_for_score: int = 5
