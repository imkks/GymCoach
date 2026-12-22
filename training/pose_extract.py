"""Pose extraction & biomechanical signal processing (COCO-17 parity with GymCoach Android).

Uses scipy.signal when installed; otherwise falls back cleanly to pure-NumPy
Savitzky-Golay smoothing and topographic-prominence peak detection so math,
training, comparison, and tests run with only numpy + stdlib.
"""
from __future__ import annotations

from dataclasses import dataclass
import json
from pathlib import Path
from typing import Optional
import numpy as np

# COCO-17 layout matching engine/schema.py and Android KP object
KP: dict[str, int] = dict(
    nose=0, l_eye=1, r_eye=2, l_ear=3, r_ear=4,
    l_sho=5, r_sho=6, l_elb=7, r_elb=8, l_wri=9, r_wri=10,
    l_hip=11, r_hip=12, l_knee=13, r_knee=14, l_ank=15, r_ank=16,
)

# MediaPipe 33-landmark -> COCO-17 mapping (identical to engine/pose.py)
MEDIAPIPE_TO_COCO17 = [0, 2, 5, 7, 8, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28]

# OpenPose 18-joint (MM-Fit pose_2d/pose_3d) -> COCO-17 mapping
OPENPOSE18_TO_COCO17 = [0, 15, 14, 17, 16, 5, 2, 6, 3, 7, 4, 11, 8, 12, 9, 13, 10]

# Body proportion fractions (relative to total standing height H)
CHAIN_FRAC = 0.891
NOSE_TO_ANKLE_FRAC = 0.89
ANKLE_HEIGHT_FRAC = 0.04
SHO_TO_KNEE_FRAC = 0.56
SHO_TO_HIP_FRAC = 0.30
KNEE_HEIGHT_FRAC = 0.28
HIP_HEIGHT_FRAC = 0.52

try:
    from scipy.signal import find_peaks as _scipy_find_peaks
    from scipy.signal import savgol_filter as _scipy_savgol
except Exception:  # pragma: no cover - fallback exercised when scipy missing
    _scipy_find_peaks = None
    _scipy_savgol = None


@dataclass
class PoseTrack3D:
    fps: float
    width: int
    height: int
    xy: np.ndarray              # (T, 17, 2) pixels, y down
    conf: np.ndarray            # (T, 17)
    world_xyz: Optional[np.ndarray] = None  # (T, 17, 3) meters, optional

    @property
    def n_frames(self) -> int:
        return int(self.xy.shape[0])

    @property
    def has_3d(self) -> bool:
        return self.world_xyz is not None and self.world_xyz.shape == (self.n_frames, 17, 3)


@dataclass
class Calibration:
    cm_per_px: float
    floor_y: float
    height_px: float
    height_cm: float
    n_frames: int
    method: str  # "full_chain", "nose_ankle", "sho_knee", or "sho_hip"


@dataclass
class Rep:
    t0: int
    t_mid: int
    t1: int
    start: str  # "bottom" or "top"
    e0: int = 0
    e1: int = 0


# ---------------------------------------------------------------------------
# Pure-NumPy signal processing fallbacks (used automatically if scipy absent)
# ---------------------------------------------------------------------------

def _savgol_coeffs(window: int, poly: int) -> np.ndarray:
    half = window // 2
    x = np.arange(-half, half + 1, dtype=float)
    v = np.vander(x, poly + 1, increasing=True)
    pinv = np.linalg.pinv(v)
    return pinv[0]  # row 0 = smoothed value at center


def savgol_smooth(y: np.ndarray, window: int = 7, poly: int = 2) -> np.ndarray:
    y = np.asarray(y, dtype=float)
    n = len(y)
    w = int(window)
    if w % 2 == 0:
        w += 1
    if w < poly + 2:
        w = poly + 2 if (poly + 2) % 2 == 1 else poly + 3
    if n < w:
        return y.copy()
    if _scipy_savgol is not None:
        return _scipy_savgol(y, w, poly)
    coeffs = _savgol_coeffs(w, poly)
    half = w // 2
    # Reflect padding matching scipy default
    pad_l = y[half:0:-1]
    pad_r = y[-2:-half - 2:-1]
    yp = np.concatenate([pad_l, y, pad_r])
    return np.convolve(yp, coeffs[::-1], mode="valid")


def _peak_prominence(y: np.ndarray, idx: int) -> float:
    val = y[idx]
    # Scan left until higher value or boundary
    left_min = val
    for i in range(idx - 1, -1, -1):
        if y[i] > val:
            break
        if y[i] < left_min:
            left_min = y[i]
    # Scan right until higher value or boundary
    right_min = val
    for i in range(idx + 1, len(y)):
        if y[i] > val:
            break
        if y[i] < right_min:
            right_min = y[i]
    return float(val - max(left_min, right_min))


def find_peaks_prom(y: np.ndarray, prominence: float, distance: int) -> np.ndarray:
    y = np.asarray(y, dtype=float)
    if _scipy_find_peaks is not None:
        pks, _ = _scipy_find_peaks(y, prominence=prominence, distance=max(1, int(distance)))
        return pks.astype(int)
    n = len(y)
    if n < 3:
        return np.zeros(0, dtype=int)
    raw: list[tuple[float, int]] = []
    for i in range(1, n - 1):
        if y[i] >= y[i - 1] and y[i] >= y[i + 1] and (y[i] > y[i - 1] or y[i] > y[i + 1]):
            prom = _peak_prominence(y, i)
            if prom >= prominence:
                raw.append((float(y[i]), i))
    # Greedy non-max suppression by height with min distance
    raw.sort(reverse=True)
    kept: list[int] = []
    min_dist = max(1, int(distance))
    for _, idx in raw:
        if all(abs(idx - k) >= min_dist for k in kept):
            kept.append(idx)
    kept.sort()
    return np.asarray(kept, dtype=int)


# ---------------------------------------------------------------------------
# GPU device detection & cached pose model registry
# ---------------------------------------------------------------------------

_RTMLIB_CACHE: dict[tuple[str, str], object] = {}


def detect_compute_device(requested: str = "auto") -> str:
    """Resolve 'auto', 'cuda', or 'cpu' for ONNXRuntime / rtmlib inference."""
    req = (requested or "auto").strip().lower()
    if req in ("cuda", "cpu"):
        return req
    try:
        import onnxruntime as ort
        if "CUDAExecutionProvider" in ort.get_available_providers():
            return "cuda"
    except Exception:
        pass
    return "cpu"


def get_rtmlib_model(mode: str = "balanced", device: str = "auto"):
    """Load and cache rtmlib Wholebody ONNX model once per (mode, device)."""
    resolved = detect_compute_device(device)
    key = (mode, resolved)
    if key not in _RTMLIB_CACHE:
        try:
            from rtmlib import Wholebody
        except ImportError as exc:
            raise ImportError(
                "rtmlib is not installed. Use --backend mediapipe or install rtmlib + onnxruntime-gpu."
            ) from exc
        _RTMLIB_CACHE[key] = Wholebody(
            to_openpose=False,
            mode=mode,
            backend="onnxruntime",
            device=resolved,
        )
    return _RTMLIB_CACHE[key]


def clear_model_cache() -> None:
    """Release cached pose models (useful in tests or memory cleanup)."""
    _RTMLIB_CACHE.clear()


# ---------------------------------------------------------------------------
# Video & JSON/NPZ pose I/O
# ---------------------------------------------------------------------------

def extract_pose_from_video(
    video_path: Path | str,
    backend: str = "mediapipe",
    complexity: int = 2,
    sample_max_fps: float = 30.0,
    max_frames: int = 3600,
    device: str = "auto",
    rtmlib_mode: str = "balanced",
    start_frame: int = 0,
    end_frame: Optional[int] = None,
) -> PoseTrack3D:
    """Extract COCO-17 2D (+ 3D world when MediaPipe) pose track from a video file or frame slice."""
    try:
        import cv2
    except ImportError as exc:
        raise ImportError(
            "opencv-python-headless is required for video pose extraction. "
            "Install dependencies with: pip install -r training/requirements.txt"
        ) from exc

    path = Path(video_path)
    cap = cv2.VideoCapture(str(path))
    if not cap.isOpened():
        raise RuntimeError(f"Could not open video file: {path}")

    raw_fps = float(cap.get(cv2.CAP_PROP_FPS) or 30.0)
    if not np.isfinite(raw_fps) or raw_fps <= 1.0:
        raw_fps = 30.0
    width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH) or 0)
    height = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT) or 0)
    stride = max(1, int(round(raw_fps / max(1.0, sample_max_fps))))
    eff_fps = raw_fps / stride
    if start_frame and start_frame > 0:
        cap.set(cv2.CAP_PROP_POS_FRAMES, int(start_frame))

    if backend == "rtmlib":
        model = get_rtmlib_model(mode=rtmlib_mode, device=device)
        mode = "rtmlib"
    else:
        try:
            import mediapipe as mp
        except ImportError as exc:
            raise ImportError(
                "mediapipe is required for video pose extraction. "
                "Install dependencies with: pip install -r training/requirements.txt"
            ) from exc
        if hasattr(mp, "solutions") and hasattr(mp.solutions, "pose"):
            mode = "mp_solutions"
            model = mp.solutions.pose.Pose(
                static_image_mode=False,
                model_complexity=complexity,
                min_detection_confidence=0.5,
                min_tracking_confidence=0.5,
            )
        else:
            import urllib.request
            from mediapipe.tasks import python as mp_python
            from mediapipe.tasks.python import vision

            model_urls = {
                0: "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task",
                1: "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task",
                2: "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task",
            }
            url = model_urls.get(complexity, model_urls[2])
            cache_dir = Path.home() / ".cache" / "mediapipe"
            cache_dir.mkdir(parents=True, exist_ok=True)
            model_path = cache_dir / Path(url).name
            if not model_path.exists():
                urllib.request.urlretrieve(url, str(model_path))
            opts = vision.PoseLandmarkerOptions(
                base_options=mp_python.BaseOptions(model_asset_path=str(model_path)),
                running_mode=vision.RunningMode.VIDEO,
                num_poses=1,
                min_pose_detection_confidence=0.5,
                min_pose_presence_confidence=0.5,
                min_tracking_confidence=0.5,
            )
            mode = "mp_tasks"
            model = vision.PoseLandmarker.create_from_options(opts)
            mp_mod = mp

    xys: list[np.ndarray] = []
    confs: list[np.ndarray] = []
    worlds: list[np.ndarray] = []
    has_any_world = False
    frame_idx = 0
    ts_ms = 0

    try:
        cur_src_frame = max(0, int(start_frame))
        while len(xys) < max_frames:
            if end_frame is not None and cur_src_frame > int(end_frame):
                break
            ok, frame = cap.read()
            if not ok:
                break
            cur_src_frame += 1
            if frame_idx % stride != 0:
                frame_idx += 1
                continue
            frame_idx += 1
            if height == 0 or width == 0:
                height, width = frame.shape[:2]

            xy = np.full((17, 2), np.nan, dtype=float)
            cf = np.zeros(17, dtype=float)
            wz = np.full((17, 3), np.nan, dtype=float)

            if mode == "rtmlib":
                kpts, scores = model(frame)
                if kpts is not None and len(kpts) > 0:
                    # Pick highest average confidence person
                    best_p = int(np.argmax(np.mean(np.asarray(scores)[:, :17], axis=1)))
                    xy = np.asarray(kpts[best_p, :17, :2], dtype=float)
                    cf = np.asarray(scores[best_p, :17], dtype=float)
            elif mode == "mp_solutions":
                rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                res = model.process(rgb)
                if res.pose_landmarks:
                    lm = res.pose_landmarks.landmark
                    xy = np.array([[lm[i].x * width, lm[i].y * height] for i in MEDIAPIPE_TO_COCO17], dtype=float)
                    cf = np.array([float(getattr(lm[i], "visibility", 1.0) or 0.0) for i in MEDIAPIPE_TO_COCO17], dtype=float)
                if res.pose_world_landmarks:
                    wlm = res.pose_world_landmarks.landmark
                    wz = np.array([[wlm[i].x, wlm[i].y, wlm[i].z] for i in MEDIAPIPE_TO_COCO17], dtype=float)
                    has_any_world = True
            else:
                rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                ts_ms += max(1, int(round(1000.0 / eff_fps)))
                mp_img = mp_mod.Image(image_format=mp_mod.ImageFormat.SRGB, data=rgb)
                res = model.detect_for_video(mp_img, ts_ms)
                if res.pose_landmarks:
                    lm = res.pose_landmarks[0]
                    xy = np.array([[lm[i].x * width, lm[i].y * height] for i in MEDIAPIPE_TO_COCO17], dtype=float)
                    cf = np.array([float(getattr(lm[i], "visibility", 1.0) or 0.0) for i in MEDIAPIPE_TO_COCO17], dtype=float)
                if getattr(res, "pose_world_landmarks", None):
                    wlm = res.pose_world_landmarks[0]
                    wz = np.array([[wlm[i].x, wlm[i].y, wlm[i].z] for i in MEDIAPIPE_TO_COCO17], dtype=float)
                    has_any_world = True

            xys.append(xy)
            confs.append(cf)
            worlds.append(wz)
    finally:
        cap.release()
        if mode in ("mp_solutions", "mp_tasks") and hasattr(model, "close"):
            try:
                model.close()
            except Exception:
                pass

    if not xys:
        raise RuntimeError(f"Video contained zero readable frames: {path}")

    return PoseTrack3D(
        fps=eff_fps,
        width=width,
        height=height,
        xy=np.stack(xys, axis=0),
        conf=np.stack(confs, axis=0),
        world_xyz=np.stack(worlds, axis=0) if has_any_world else None,
    )


def extract_pose_from_image(
    image_path: Path | str,
    backend: str = "mediapipe",
    complexity: int = 2,
    device: str = "auto",
    rtmlib_mode: str = "balanced",
) -> tuple[np.ndarray, np.ndarray, Optional[np.ndarray], int, int]:
    """Extract COCO-17 2D (+ optional 3D world) pose from a single static image."""
    try:
        import cv2
    except ImportError as exc:
        raise ImportError(
            "opencv-python-headless is required for image pose extraction. "
            "Install dependencies with: pip install -r training/requirements.txt"
        ) from exc

    img = cv2.imread(str(image_path))
    if img is None:
        raise RuntimeError(f"Could not read image file: {image_path}")
    height, width = img.shape[:2]

    xy = np.full((17, 2), np.nan, dtype=float)
    cf = np.zeros(17, dtype=float)
    wz: Optional[np.ndarray] = None

    if backend == "rtmlib":
        model = get_rtmlib_model(mode=rtmlib_mode, device=device)
        kpts, scores = model(img)
        if kpts is not None and len(kpts) > 0:
            best_p = int(np.argmax(np.mean(np.asarray(scores)[:, :17], axis=1)))
            xy = np.asarray(kpts[best_p, :17, :2], dtype=float)
            cf = np.asarray(scores[best_p, :17], dtype=float)
        return xy, cf, wz, width, height

    try:
        import mediapipe as mp
    except ImportError as exc:
        raise ImportError(
            "mediapipe is required for image pose extraction. "
            "Install dependencies with: pip install -r training/requirements.txt"
        ) from exc

    rgb = cv2.cvtColor(img, cv2.COLOR_BGR2RGB)
    if hasattr(mp, "solutions") and hasattr(mp.solutions, "pose"):
        with mp.solutions.pose.Pose(
            static_image_mode=True,
            model_complexity=complexity,
            min_detection_confidence=0.4,
        ) as pose:
            res = pose.process(rgb)
            if res.pose_landmarks:
                lm = res.pose_landmarks.landmark
                xy = np.array([[lm[i].x * width, lm[i].y * height] for i in MEDIAPIPE_TO_COCO17], dtype=float)
                cf = np.array([float(getattr(lm[i], "visibility", 1.0) or 0.0) for i in MEDIAPIPE_TO_COCO17], dtype=float)
            if res.pose_world_landmarks:
                wlm = res.pose_world_landmarks.landmark
                wz = np.array([[wlm[i].x, wlm[i].y, wlm[i].z] for i in MEDIAPIPE_TO_COCO17], dtype=float)
    else:
        import urllib.request
        from mediapipe.tasks import python as mp_python
        from mediapipe.tasks.python import vision

        model_urls = {
            0: "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task",
            1: "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task",
            2: "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task",
        }
        url = model_urls.get(complexity, model_urls[2])
        cache_dir = Path.home() / ".cache" / "mediapipe"
        cache_dir.mkdir(parents=True, exist_ok=True)
        model_path = cache_dir / Path(url).name
        if not model_path.exists():
            urllib.request.urlretrieve(url, str(model_path))
        opts = vision.PoseLandmarkerOptions(
            base_options=mp_python.BaseOptions(model_asset_path=str(model_path)),
            running_mode=vision.RunningMode.IMAGE,
            num_poses=1,
            min_pose_detection_confidence=0.4,
            min_pose_presence_confidence=0.4,
        )
        with vision.PoseLandmarker.create_from_options(opts) as detector:
            mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
            res = detector.detect(mp_img)
            if res.pose_landmarks:
                lm = res.pose_landmarks[0]
                xy = np.array([[lm[i].x * width, lm[i].y * height] for i in MEDIAPIPE_TO_COCO17], dtype=float)
                cf = np.array([float(getattr(lm[i], "visibility", 1.0) or 0.0) for i in MEDIAPIPE_TO_COCO17], dtype=float)
            if getattr(res, "pose_world_landmarks", None):
                wlm = res.pose_world_landmarks[0]
                wz = np.array([[wlm[i].x, wlm[i].y, wlm[i].z] for i in MEDIAPIPE_TO_COCO17], dtype=float)
    return xy, cf, wz, width, height


def build_track_from_photo_pair(
    start_xy: np.ndarray,
    start_conf: np.ndarray,
    peak_xy: np.ndarray,
    peak_conf: np.ndarray,
    width: int,
    height: int,
    start_world: Optional[np.ndarray] = None,
    peak_world: Optional[np.ndarray] = None,
    n_reps: int = 3,
    fps: float = 30.0,
    rep_s: float = 3.0,
    min_conf: float = 0.3,
) -> PoseTrack3D:
    """Interpolate a start/peak real-human photo pair into a smooth multi-rep PoseTrack3D."""
    s_xy = np.asarray(start_xy, dtype=float)
    p_xy = np.asarray(peak_xy, dtype=float)
    s_cf = np.asarray(start_conf, dtype=float)
    p_cf = np.asarray(peak_conf, dtype=float)

    usable_s = int(np.sum((s_cf >= min_conf) & np.isfinite(s_xy[:, 0]) & np.isfinite(s_xy[:, 1])))
    usable_p = int(np.sum((p_cf >= min_conf) & np.isfinite(p_xy[:, 0]) & np.isfinite(p_xy[:, 1])))
    if usable_s < 6 or usable_p < 6:
        raise ValueError(
            f"Photo pair has insufficient visible landmarks (start={usable_s}/17, peak={usable_p}/17)."
        )

    pad_frames = int(round(0.3 * fps))
    rep_frames = int(round(n_reps * rep_s * fps))
    t_len = rep_frames + 2 * pad_frames
    xy = np.full((t_len, 17, 2), np.nan, dtype=float)
    conf = np.zeros((t_len, 17), dtype=float)

    use_world = start_world is not None and peak_world is not None
    world = np.full((t_len, 17, 3), np.nan, dtype=float) if use_world else None
    s_w = np.asarray(start_world, dtype=float) if use_world else None
    p_w = np.asarray(peak_world, dtype=float) if use_world else None

    min_cf = np.minimum(s_cf, p_cf)
    for t in range(t_len):
        sec = (t - pad_frames) / fps
        if sec <= 0.0 or sec >= n_reps * rep_s:
            phase = 0.0
        else:
            phase = float(0.5 * (1.0 - np.cos(2.0 * np.pi * sec / rep_s)))
        for j in range(17):
            s_ok = np.isfinite(s_xy[j]).all() and s_cf[j] >= min_conf
            p_ok = np.isfinite(p_xy[j]).all() and p_cf[j] >= min_conf
            if s_ok and p_ok:
                xy[t, j] = (1.0 - phase) * s_xy[j] + phase * p_xy[j]
                conf[t, j] = min_cf[j]
            elif s_ok:
                xy[t, j] = s_xy[j]
                conf[t, j] = s_cf[j]
            elif p_ok:
                xy[t, j] = p_xy[j]
                conf[t, j] = p_cf[j]
            if world is not None and s_w is not None and p_w is not None:
                if np.isfinite(s_w[j]).all() and np.isfinite(p_w[j]).all():
                    world[t, j] = (1.0 - phase) * s_w[j] + phase * p_w[j]

    return PoseTrack3D(fps=fps, width=int(width), height=int(height), xy=xy, conf=conf, world_xyz=world)


def _normalize_openpose18_array(arr: np.ndarray, is_3d: bool = False) -> np.ndarray:
    """Normalize common MM-Fit / OpenPose .npy layouts to (N, 18, 3)."""
    a = np.asarray(arr, dtype=float)
    if a.ndim == 2 and a.shape[1] == 54:
        a = a.reshape(a.shape[0], 18, 3)
    elif a.ndim == 3:
        if a.shape[0] in (2, 3) and a.shape[2] == 18:
            # Official MM-Fit channels-first format: (C, N, 18) -> (N, 18, C)
            a = np.transpose(a, (1, 2, 0))
        elif a.shape[1] == 18 and a.shape[2] in (2, 3):
            pass
        elif a.shape[1] >= 18 and a.shape[2] in (2, 3):
            a = a[:, :18, :]
        else:
            raise ValueError(f"Unsupported OpenPose pose array shape: {arr.shape}")
    else:
        raise ValueError(f"Unsupported OpenPose pose array shape: {arr.shape}")

    if a.shape[2] == 2:
        if is_3d:
            z = np.zeros((a.shape[0], 18, 1), dtype=float)
            a = np.concatenate([a, z], axis=2)
        else:
            nonzero = (np.abs(a[..., 0]) > 1e-6) | (np.abs(a[..., 1]) > 1e-6)
            conf = np.where(nonzero, 0.9, 0.0)[..., None]
            a = np.concatenate([a, conf], axis=2)
    return a


def load_mmfit_pose_segment(
    pose_2d_path: Path | str,
    start_frame: int = 0,
    end_frame: Optional[int] = None,
    pose_3d_path: Optional[Path | str] = None,
    fps: float = 30.0,
    width: int = 1280,
    height: int = 720,
) -> PoseTrack3D:
    """Load an MM-Fit OpenPose-18 .npy segment and remap to COCO-17 PoseTrack3D."""
    raw_2d = np.load(str(pose_2d_path), allow_pickle=False)
    arr_2d = _normalize_openpose18_array(raw_2d, is_3d=False)
    n_total = int(arr_2d.shape[0])
    lo = max(0, int(start_frame))
    hi = min(n_total, int(end_frame)) if end_frame is not None else n_total
    if hi <= lo:
        raise ValueError(f"Empty MM-Fit segment [{lo}:{hi}] for total frames={n_total}")

    seg_2d = arr_2d[lo:hi, OPENPOSE18_TO_COCO17, :]  # (T, 17, 3)
    xy = seg_2d[..., :2].astype(float)
    conf = np.nan_to_num(seg_2d[..., 2].astype(float), nan=0.0)
    # Mark zero-zero missing OpenPose keypoints as NaN / 0 conf
    zero_mask = (np.abs(xy[..., 0]) < 1e-6) & (np.abs(xy[..., 1]) < 1e-6)
    xy[zero_mask] = np.nan
    conf[zero_mask] = 0.0
    if float(np.nanmax(conf)) <= 0.0:
        conf = np.where(np.isfinite(xy[..., 0]), 0.9, 0.0)

    world_xyz: Optional[np.ndarray] = None
    if pose_3d_path and Path(pose_3d_path).exists():
        try:
            raw_3d = np.load(str(pose_3d_path), allow_pickle=False)
            arr_3d = _normalize_openpose18_array(raw_3d, is_3d=True)
            if arr_3d.shape[0] >= hi:
                world_xyz = arr_3d[lo:hi, OPENPOSE18_TO_COCO17, :3].astype(float)
                world_xyz[zero_mask] = np.nan
        except Exception:
            world_xyz = None

    return PoseTrack3D(
        fps=float(fps),
        width=int(width),
        height=int(height),
        xy=xy,
        conf=conf,
        world_xyz=world_xyz,
    )


def save_pose_track_json(track: PoseTrack3D, path: Path | str) -> None:
    def _clean(arr: np.ndarray):
        return [
            None if not np.isfinite(v) else round(float(v), 4)
            for v in arr.reshape(-1)
        ]

    payload: dict = {
        "fps": float(track.fps),
        "width": int(track.width),
        "height": int(track.height),
        "n_frames": track.n_frames,
        "xy": np.where(np.isfinite(track.xy), np.round(track.xy, 3), None).tolist(),
        "conf": np.where(np.isfinite(track.conf), np.round(track.conf, 4), 0.0).tolist(),
    }
    if track.has_3d and track.world_xyz is not None:
        payload["world_xyz"] = np.where(
            np.isfinite(track.world_xyz), np.round(track.world_xyz, 5), None
        ).tolist()
    p = Path(path)
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(payload, allow_nan=False), encoding="utf-8")


def _to_float_array(nested, shape_tail: tuple[int, ...]) -> np.ndarray:
    arr = np.asarray(nested, dtype=object)
    out = np.full(arr.shape, np.nan, dtype=float)
    flat_in = arr.reshape(-1)
    flat_out = out.reshape(-1)
    for i, val in enumerate(flat_in):
        if val is not None:
            flat_out[i] = float(val)
    return out.reshape((-1,) + shape_tail)


def load_pose_track(path: Path | str) -> PoseTrack3D:
    """Load a pre-extracted PoseTrack3D from JSON or NPZ (supports MM-Fit style arrays)."""
    p = Path(path)
    if p.suffix.lower() == ".npz":
        data = np.load(str(p), allow_pickle=False)
        xy = np.asarray(data["xy"], dtype=float)[:, :17, :2]
        conf = np.asarray(data["conf"], dtype=float)[:, :17] if "conf" in data else np.ones((len(xy), 17))
        fps = float(data["fps"]) if "fps" in data else 30.0
        w = int(data["width"]) if "width" in data else 1280
        h = int(data["height"]) if "height" in data else 720
        world = np.asarray(data["world_xyz"], dtype=float)[:, :17, :3] if "world_xyz" in data else None
        return PoseTrack3D(fps=fps, width=w, height=h, xy=xy, conf=conf, world_xyz=world)

    raw = json.loads(p.read_text(encoding="utf-8"))
    xy = _to_float_array(raw["xy"], (17, 2))
    conf = _to_float_array(raw["conf"], (17,))
    conf = np.nan_to_num(conf, nan=0.0)
    world = _to_float_array(raw["world_xyz"], (17, 3)) if raw.get("world_xyz") is not None else None
    return PoseTrack3D(
        fps=float(raw.get("fps", 30.0)),
        width=int(raw.get("width", 1280)),
        height=int(raw.get("height", 720)),
        xy=xy,
        conf=conf,
        world_xyz=world,
    )


# ---------------------------------------------------------------------------
# Biomechanical cleaning, calibration, view detection & angle features
# ---------------------------------------------------------------------------

def clean_track(tr: PoseTrack3D, min_conf: float = 0.3, smooth_window: int = 7) -> PoseTrack3D:
    xy = tr.xy.copy().astype(float)
    conf = tr.conf.copy().astype(float)
    xy[conf < min_conf] = np.nan
    t_len = xy.shape[0]
    idx = np.arange(t_len)
    win = max(5, int(smooth_window) | 1)
    if tr.fps > 1.0:
        win = max(5, int(round(0.22 * tr.fps)) | 1)
    win = min(win, 11)

    for j in range(17):
        for c in range(2):
            y = xy[:, j, c]
            ok = np.isfinite(y)
            if ok.sum() < 5:
                continue
            y = np.interp(idx, idx[ok], y[ok])
            if t_len > win:
                y = savgol_smooth(y, win, 2)
            xy[:, j, c] = y

    world = None
    if tr.has_3d and tr.world_xyz is not None:
        world = tr.world_xyz.copy().astype(float)
        world[conf < min_conf] = np.nan
        for j in range(17):
            for c in range(3):
                y = world[:, j, c]
                ok = np.isfinite(y)
                if ok.sum() < 5:
                    continue
                y = np.interp(idx, idx[ok], y[ok])
                if t_len > win:
                    y = savgol_smooth(y, win, 2)
                world[:, j, c] = y

    return PoseTrack3D(tr.fps, tr.width, tr.height, xy, conf, world)


def pick_side(tr: PoseTrack3D) -> str:
    l_score = float(np.nanmean(tr.conf[:, [KP["l_sho"], KP["l_hip"], KP["l_knee"], KP["l_ank"]]]))
    r_score = float(np.nanmean(tr.conf[:, [KP["r_sho"], KP["r_hip"], KP["r_knee"], KP["r_ank"]]]))
    return "l" if l_score >= r_score else "r"


def view_check(tr: PoseTrack3D) -> tuple[str, float]:
    """Estimate 'front' vs 'side' view from shoulder-width / torso-height ratio."""
    l_sho = tr.xy[:, KP["l_sho"]]
    r_sho = tr.xy[:, KP["r_sho"]]
    l_hip = tr.xy[:, KP["l_hip"]]
    r_hip = tr.xy[:, KP["r_hip"]]
    sho_mid = 0.5 * (l_sho + r_sho)
    hip_mid = 0.5 * (l_hip + r_hip)
    sho_w = np.abs(l_sho[:, 0] - r_sho[:, 0])
    torso_h = np.linalg.norm(sho_mid - hip_mid, axis=1)
    ok = np.isfinite(sho_w) & np.isfinite(torso_h) & (torso_h > 10.0)
    if ok.sum() < 3:
        return "side", 0.0
    ratio = float(np.nanmedian(sho_w[ok] / torso_h[ok]))
    return ("front" if ratio >= 0.45 else "side"), ratio


def estimate_camera_yaw_deg(tr: PoseTrack3D, expected_view: str) -> float:
    """Rough yaw deviation in degrees relative to expected 'side' (0°) or 'front' (90°)."""
    _, ratio = view_check(tr)
    if ratio <= 0.0:
        return float("nan")
    # Typical human shoulder_width / torso_height ~ 0.72 in pure front view
    sin_yaw = float(np.clip(ratio / 0.72, 0.0, 1.0))
    yaw_from_side = float(np.degrees(np.arcsin(sin_yaw)))
    if expected_view == "front":
        return abs(90.0 - yaw_from_side)
    return yaw_from_side


def calibrate_track(
    tr: PoseTrack3D,
    height_cm: float = 175.0,
    min_conf: float = 0.3,
) -> Calibration:
    """Convert pixels to cm with automatic fallbacks for cropped/seated/bench gym clips."""
    xy, conf = tr.xy, tr.conf

    def _pair_dist(a: np.ndarray, b: np.ndarray, ok: np.ndarray, frac: float, floor_ref: np.ndarray, floor_frac: float, method: str) -> Optional[Calibration]:
        if ok.sum() < 5:
            return None
        ext = np.linalg.norm(b - a, axis=1)
        ext_ok = ext[ok]
        ext_ok = ext_ok[np.isfinite(ext_ok)]
        if len(ext_ok) < 5:
            return None
        top = np.percentile(ext_ok, 90)
        stand = ok & np.isfinite(ext) & (ext >= 0.90 * top)
        if stand.sum() < 3:
            stand = ok & np.isfinite(ext)
        seg_px = float(np.nanmedian(ext[stand]))
        if seg_px < 15.0:
            return None
        height_px = seg_px / frac
        floor_y = float(np.nanmedian(floor_ref[stand]) + floor_frac * height_px)
        return Calibration(
            cm_per_px=float(height_cm) / height_px,
            floor_y=floor_y,
            height_px=height_px,
            height_cm=float(height_cm),
            n_frames=int(stand.sum()),
            method=method,
        )

    # 0. Preferred: 4-segment body chain nose -> sho -> hip -> knee -> ank (posture-invariant)
    chain_names = ("nose", "l_sho", "r_sho", "l_hip", "r_hip", "l_knee", "r_knee", "l_ank", "r_ank")
    chain_sides = []
    for s_pfx in ("l", "r"):
        j_ids = [KP["nose"]] + [KP[f"{s_pfx}_{jn}"] for jn in ("sho", "hip", "knee", "ank")]
        s_ok = (conf[:, j_ids] >= min_conf).all(axis=1) & np.isfinite(xy[:, j_ids]).all(axis=(1, 2))
        s_len = sum(np.linalg.norm(xy[:, j_ids[k + 1]] - xy[:, j_ids[k]], axis=1) for k in range(4))
        s_len = np.where(s_ok & (s_len > 15.0), s_len, np.nan)
        chain_sides.append(s_len)
    with np.errstate(all="ignore"):
        chain_px = np.nanmean(np.stack(chain_sides, axis=0), axis=0)
    ok_chain = np.isfinite(chain_px) & (chain_px > 15.0)
    if ok_chain.sum() >= 5:
        chain_ok = chain_px[ok_chain]
        p90 = float(np.percentile(chain_ok, 90))
        use_chain = ok_chain & (chain_px >= 0.97 * p90)
        if use_chain.sum() < 3:
            use_chain = ok_chain
        seg_med = float(np.nanmedian(chain_px[use_chain]))
        if seg_med > 15.0:
            height_px = seg_med / CHAIN_FRAC
            ank_l_ok = (conf[:, KP["l_ank"]] >= min_conf) & np.isfinite(xy[:, KP["l_ank"], 1])
            ank_r_ok = (conf[:, KP["r_ank"]] >= min_conf) & np.isfinite(xy[:, KP["r_ank"], 1])
            ank_l_y = np.where(ank_l_ok, xy[:, KP["l_ank"], 1], np.nan)
            ank_r_y = np.where(ank_r_ok, xy[:, KP["r_ank"], 1], np.nan)
            with np.errstate(all="ignore"):
                ank_y = np.nanmean(np.stack([ank_l_y, ank_r_y], axis=0), axis=0)
            ank_y_ok = ank_y[ok_chain & np.isfinite(ank_y)]
            floor_y = (
                float(np.percentile(ank_y_ok, 75)) + ANKLE_HEIGHT_FRAC * height_px
                if len(ank_y_ok) >= 3
                else float(tr.height)
            )
            return Calibration(
                cm_per_px=float(height_cm) / height_px,
                floor_y=floor_y,
                height_px=height_px,
                height_cm=float(height_cm),
                n_frames=int(use_chain.sum()),
                method="full_chain",
            )

    # 1. Fallback: full body nose -> ankle
    nose = xy[:, KP["nose"]]
    ank = 0.5 * (xy[:, KP["l_ank"]] + xy[:, KP["r_ank"]])
    ok_full = (
        (conf[:, KP["nose"]] >= min_conf)
        & (np.minimum(conf[:, KP["l_ank"]], conf[:, KP["r_ank"]]) >= min_conf)
        & np.isfinite(nose).all(axis=1)
        & np.isfinite(ank).all(axis=1)
    )
    cal = _pair_dist(nose, ank, ok_full, NOSE_TO_ANKLE_FRAC, ank[:, 1], ANKLE_HEIGHT_FRAC, "nose_ankle")
    if cal is not None:
        return cal

    # 2. Fallback: shoulder -> knee (works when feet are cropped or behind plates)
    sho = 0.5 * (xy[:, KP["l_sho"]] + xy[:, KP["r_sho"]])
    knee = 0.5 * (xy[:, KP["l_knee"]] + xy[:, KP["r_knee"]])
    ok_sk = (
        (np.maximum(conf[:, KP["l_sho"]], conf[:, KP["r_sho"]]) >= min_conf)
        & (np.maximum(conf[:, KP["l_knee"]], conf[:, KP["r_knee"]]) >= min_conf)
        & np.isfinite(sho).all(axis=1)
        & np.isfinite(knee).all(axis=1)
    )
    cal = _pair_dist(sho, knee, ok_sk, SHO_TO_KNEE_FRAC, knee[:, 1], KNEE_HEIGHT_FRAC, "sho_knee")
    if cal is not None:
        return cal

    # 3. Fallback: shoulder -> hip (works for seated/bench/upper-body isolation videos)
    hip = 0.5 * (xy[:, KP["l_hip"]] + xy[:, KP["r_hip"]])
    ok_sh = (
        (np.maximum(conf[:, KP["l_sho"]], conf[:, KP["r_sho"]]) >= min_conf)
        & (np.maximum(conf[:, KP["l_hip"]], conf[:, KP["r_hip"]]) >= min_conf)
        & np.isfinite(sho).all(axis=1)
        & np.isfinite(hip).all(axis=1)
    )
    cal = _pair_dist(sho, hip, ok_sh, SHO_TO_HIP_FRAC, hip[:, 1], HIP_HEIGHT_FRAC, "sho_hip")
    if cal is not None:
        return cal

    raise ValueError(
        "Insufficient visible body landmarks to calibrate pixel-to-cm scale "
        "(need nose+ankles, shoulders+knees, or shoulders+hips visible)."
    )


def _joint_angle(a: np.ndarray, b: np.ndarray, c: np.ndarray) -> np.ndarray:
    ba = a - b
    bc = c - b
    na = np.linalg.norm(ba, axis=-1)
    nc = np.linalg.norm(bc, axis=-1)
    denom = na * nc
    with np.errstate(divide="ignore", invalid="ignore"):
        cos = np.sum(ba * bc, axis=-1) / np.where(denom > 1e-9, denom, np.nan)
    cos = np.clip(cos, -1.0, 1.0)
    return np.degrees(np.arccos(cos))


def extract_features(tr: PoseTrack3D, side: str, use_3d: bool = False) -> np.ndarray:
    """Return [T, 5] array matching Android TemplateExtractor.FEATURE_NAMES:
    [elbow_deg, shoulder_deg, hip_deg, knee_deg, trunk_lean_deg].
    """
    pts = tr.world_xyz if (use_3d and tr.has_3d and tr.world_xyz is not None) else tr.xy
    sho = pts[:, KP[f"{side}_sho"]]
    elb = pts[:, KP[f"{side}_elb"]]
    wri = pts[:, KP[f"{side}_wri"]]
    hip = pts[:, KP[f"{side}_hip"]]
    knee = pts[:, KP[f"{side}_knee"]]
    ank = pts[:, KP[f"{side}_ank"]]

    elbow_deg = _joint_angle(sho, elb, wri)
    shoulder_deg = _joint_angle(hip, sho, elb)
    hip_deg = _joint_angle(sho, hip, knee)
    knee_deg = _joint_angle(hip, knee, ank)

    sho_mid = 0.5 * (pts[:, KP["l_sho"]] + pts[:, KP["r_sho"]])
    hip_mid = 0.5 * (pts[:, KP["l_hip"]] + pts[:, KP["r_hip"]])
    d = sho_mid - hip_mid
    # In both image coords (y down) and MediaPipe world coords (y down), vertical-up is -y
    dx = np.abs(d[:, 0])
    dy = -d[:, 1]
    if d.shape[1] == 3:
        horiz = np.sqrt(d[:, 0] ** 2 + d[:, 2] ** 2)
        trunk_lean_deg = np.degrees(np.arctan2(horiz, dy))
    else:
        trunk_lean_deg = np.degrees(np.arctan2(dx, dy))

    return np.stack([elbow_deg, shoulder_deg, hip_deg, knee_deg, trunk_lean_deg], axis=1)


def point_height_cm(tr: PoseTrack3D, calib: Calibration, joint_name: str, side: str) -> np.ndarray:
    if joint_name == "nose":
        y = tr.xy[:, KP["nose"], 1]
    else:
        y = tr.xy[:, KP[f"{side}_{joint_name}"], 1]
    return (calib.floor_y - y) * calib.cm_per_px


def _extrema(h: np.ndarray, fps: float, min_range: float, min_gap_s: float) -> list[tuple[int, str]]:
    dist = max(1, int(min_gap_s * fps / 2.0))
    pk = find_peaks_prom(h, min_range, dist)
    vl = find_peaks_prom(-h, min_range, dist)
    ev = sorted([(int(i), "p") for i in pk] + [(int(i), "v") for i in vl])
    out: list[tuple[int, str]] = []
    for i, k in ev:
        if out and out[-1][1] == k:
            j = out[-1][0]
            if (k == "p" and h[i] > h[j]) or (k == "v" and h[i] < h[j]):
                out[-1] = (i, k)
        else:
            out.append((i, k))
    if not out:
        return out
    i, k = out[0]
    if k == "p":
        j = int(np.argmin(h[: i + 1]))
        if h[i] - h[j] >= min_range:
            out.insert(0, (j, "v"))
    else:
        j = int(np.argmax(h[: i + 1]))
        if h[j] - h[i] >= min_range:
            out.insert(0, (j, "p"))
    i, k = out[-1]
    if k == "p":
        j = i + int(np.argmin(h[i:]))
        if h[i] - h[j] >= min_range:
            out.append((j, "v"))
    else:
        j = i + int(np.argmax(h[i:]))
        if h[j] - h[i] >= min_range:
            out.append((j, "p"))
    return out


def _refine_edges(h: np.ndarray, a: int, m: int, b: int, frac: float = 0.08) -> tuple[int, int]:
    """Walk outward from the peak speed in the inner half of each phase until speed < frac * v_peak."""
    n = len(h)
    if n < 2:
        return a, b
    v = np.abs(np.gradient(h))
    a2 = min(m, max(a, a + int(0.4 * (m - a))))
    ka = a2 + int(np.argmax(v[a2:m + 1]))
    ia = ka
    if v[ka] > 1e-6:
        while ia > a and v[ia] >= frac * v[ka]:
            ia -= 1
    b2 = max(m, min(b, m + int(0.6 * (b - m))))
    kb = m + int(np.argmax(v[m:b2 + 1]))
    ib = kb
    if v[kb] > 1e-6:
        while ib < b and v[ib] >= frac * v[kb]:
            ib += 1
    return ia, ib


def find_reps(
    h: np.ndarray,
    fps: float,
    start: str = "auto",
    min_range_cm: float = 10.0,
    min_gap_s: float = 0.8,
    preferred_start: str = "bottom",
) -> list[Rep]:
    h_arr = np.asarray(h, dtype=float)
    finite = np.isfinite(h_arr)
    if not finite.any():
        return []
    med = float(np.median(h_arr[finite]))
    h_clean = np.where(finite, h_arr, med)
    ev = _extrema(h_clean, fps, min_range_cm, min_gap_s)
    if len(ev) < 3:
        return []

    def _collect(mode: str) -> list[Rep]:
        want = ("v", "p", "v") if mode == "bottom" else ("p", "v", "p")
        reps: list[Rep] = []
        for k in range(len(ev) - 2):
            if (ev[k][1], ev[k + 1][1], ev[k + 2][1]) == want:
                a, m, b = ev[k][0], ev[k + 1][0], ev[k + 2][0]
                ra, rb = _refine_edges(h_clean, a, m, b)
                if rb - ra >= max(4, int(0.35 * fps)):
                    reps.append(Rep(t0=ra, t_mid=m, t1=rb, start=mode, e0=a, e1=b))
        return reps

    if start in ("bottom", "top"):
        return _collect(start)

    bot_reps = _collect("bottom")
    top_reps = _collect("top")
    if len(bot_reps) > len(top_reps):
        return bot_reps
    if len(top_reps) > len(bot_reps):
        return top_reps
    return bot_reps if preferred_start == "bottom" else top_reps
