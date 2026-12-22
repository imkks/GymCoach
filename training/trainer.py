"""Statistical multi-rep / multi-clip exercise standard trainer.

Extracts canonical 50-point joint angle curves, per-phase std/p10/p90 bands,
auto-weighted joints, tempo standards, and data-driven tolerance_deg from
one or more real-human video pose tracks per exercise.
"""
from __future__ import annotations

from collections import Counter
from dataclasses import dataclass, field
from datetime import datetime, timezone
import math
from typing import Any, Optional
import numpy as np

from .pose_extract import (
    KP,
    PoseTrack3D,
    calibrate_track,
    clean_track,
    estimate_camera_yaw_deg,
    extract_features,
    find_reps,
    pick_side,
    point_height_cm,
    view_check,
)
from .top200_exercises import ExerciseSpec

CURVE_LEN = 50
FEATURE_NAMES = ["elbow_deg", "shoulder_deg", "hip_deg", "knee_deg", "trunk_lean_deg"]
CANDIDATE_PRIMARY_JOINTS = ["wri", "sho", "hip", "knee", "ank"]
ALL_CHECK_JOINTS = ["sho", "elb", "wri", "hip", "knee", "ank"]


def sanitize_json(obj: Any) -> Any:
    """Recursively convert NaN/Inf and NumPy scalars/arrays to strict RFC-8259 JSON values."""
    if obj is None or isinstance(obj, (bool, str, int)):
        return obj
    if isinstance(obj, np.bool_):
        return bool(obj)
    if isinstance(obj, np.integer):
        return int(obj)
    if isinstance(obj, (float, np.floating)):
        v = float(obj)
        return round(v, 4) if math.isfinite(v) else None
    if isinstance(obj, np.ndarray):
        return sanitize_json(obj.tolist())
    if isinstance(obj, dict):
        return {str(k): sanitize_json(v) for k, v in obj.items()}
    if isinstance(obj, (list, tuple)):
        return [sanitize_json(x) for x in obj]
    return obj


def resample_curve(features: np.ndarray, t0: int, t1: int, m: int = CURVE_LEN) -> np.ndarray:
    """Linearly resample features[t0..t1] onto m evenly spaced phase points (0..100%)."""
    n_t, n_f = features.shape
    lo = int(np.clip(t0, 0, n_t - 1))
    hi = int(np.clip(t1, lo, n_t - 1))
    out = np.full((m, n_f), np.nan, dtype=float)
    span = float(hi - lo)
    for k in range(m):
        pos = lo + span * (k / (m - 1)) if m > 1 else float(lo)
        i0 = int(np.clip(int(pos), lo, hi))
        i1 = int(np.clip(i0 + 1, lo, hi))
        frac = pos - i0
        for f in range(n_f):
            a = features[i0, f]
            b = features[i1, f]
            if np.isfinite(a) and np.isfinite(b):
                out[k, f] = a + frac * (b - a)
            elif np.isfinite(a):
                out[k, f] = a
            elif np.isfinite(b):
                out[k, f] = b
    return out


@dataclass
class ClipExtractionResult:
    exercise_id: str
    accepted: bool
    reason: str = ""
    source: str = "unknown"
    license: str = "unknown"
    source_name: str = ""
    rep_curves: np.ndarray = field(default_factory=lambda: np.zeros((0, CURVE_LEN, len(FEATURE_NAMES))))
    lift_times_s: list[float] = field(default_factory=list)
    lower_times_s: list[float] = field(default_factory=list)
    rep_times_s: list[float] = field(default_factory=list)
    turning_point_idxs: list[float] = field(default_factory=list)
    primary_joint: str = ""
    start: str = ""
    camera_view: str = "side"
    min_range_cm: float = 0.0
    max_rom_cm: float = 0.0
    required_joints: list[str] = field(default_factory=list)
    mean_visibility: float = 0.0
    yaw_error_deg: float = float("nan")
    calib_method: str = ""
    angle_mode: str = "2D"

    def to_dict(self) -> dict:
        """Serialize ClipExtractionResult to strict RFC-8259 JSON dict."""
        return sanitize_json({
            "exercise_id": self.exercise_id,
            "accepted": self.accepted,
            "reason": self.reason,
            "source": self.source,
            "license": self.license,
            "source_name": self.source_name,
            "rep_curves": self.rep_curves,
            "lift_times_s": self.lift_times_s,
            "lower_times_s": self.lower_times_s,
            "rep_times_s": self.rep_times_s,
            "turning_point_idxs": self.turning_point_idxs,
            "primary_joint": self.primary_joint,
            "start": self.start,
            "camera_view": self.camera_view,
            "min_range_cm": self.min_range_cm,
            "max_rom_cm": self.max_rom_cm,
            "required_joints": self.required_joints,
            "mean_visibility": self.mean_visibility,
            "yaw_error_deg": self.yaw_error_deg,
            "calib_method": self.calib_method,
            "angle_mode": self.angle_mode,
        })

    @classmethod
    def from_dict(cls, d: dict) -> "ClipExtractionResult":
        """Reconstruct ClipExtractionResult from a JSON dict."""
        raw_curves = d.get("rep_curves") or []
        if not raw_curves:
            curves = np.zeros((0, CURVE_LEN, len(FEATURE_NAMES)), dtype=float)
        else:
            parsed = np.full((len(raw_curves), CURVE_LEN, len(FEATURE_NAMES)), np.nan, dtype=float)
            for i, rep in enumerate(raw_curves):
                for j, row in enumerate(rep):
                    if j >= CURVE_LEN:
                        break
                    for k, val in enumerate(row):
                        if k >= len(FEATURE_NAMES):
                            break
                        if val is not None:
                            parsed[i, j, k] = float(val)
            curves = parsed
        raw_yaw = d.get("yaw_error_deg")
        yaw_val = float(raw_yaw) if raw_yaw is not None else float("nan")
        return cls(
            exercise_id=str(d["exercise_id"]),
            accepted=bool(d.get("accepted", False)),
            reason=str(d.get("reason", "")),
            source=str(d.get("source", "unknown")),
            license=str(d.get("license", "unknown")),
            source_name=str(d.get("source_name", "")),
            rep_curves=curves,
            lift_times_s=[float(x) for x in (d.get("lift_times_s") or [])],
            lower_times_s=[float(x) for x in (d.get("lower_times_s") or [])],
            rep_times_s=[float(x) for x in (d.get("rep_times_s") or [])],
            turning_point_idxs=[float(x) for x in (d.get("turning_point_idxs") or [])],
            primary_joint=str(d.get("primary_joint", "")),
            start=str(d.get("start", "")),
            camera_view=str(d.get("camera_view", "side")),
            min_range_cm=float(d.get("min_range_cm", 0.0)),
            max_rom_cm=float(d.get("max_rom_cm", 0.0)),
            required_joints=[str(x) for x in (d.get("required_joints") or [])],
            mean_visibility=float(d.get("mean_visibility", 0.0)),
            yaw_error_deg=yaw_val,
            calib_method=str(d.get("calib_method", "")),
            angle_mode=str(d.get("angle_mode", "2D")),
        )


@dataclass
class ExerciseStandard:
    # --- Android ReferenceTemplate-compatible fields ---
    id: str
    name: str
    camera_view: str
    primary_joint: str
    start: str
    min_range_cm: float
    min_gap_s: float
    avg_lift_s: float
    avg_lower_s: float
    feature_names: list[str]
    feature_weights: list[float]
    canonical_curve: list[list[Optional[float]]]
    required_joints: list[str]
    tolerance_deg: float
    ref_rep_count: int
    turning_point_idx: int

    # --- Extended trained statistical comparison parameters ---
    rank: int
    category: str
    primary_muscle: str
    equipment: str
    canonical_std: list[list[Optional[float]]]
    canonical_p10: list[list[Optional[float]]]
    canonical_p90: list[list[Optional[float]]]
    joint_stats: dict[str, dict[str, Optional[float]]]
    tempo_stats: dict[str, Optional[float]]
    quality_score: float
    source_video_count: int
    accepted_video_count: int
    rejected_video_count: int
    outliers_removed: int
    sources: list[str]
    licenses: list[str]
    trained_at: str
    truth_tier: str = "silver_single_video"  # gold_multi_video | silver_single_video | bronze_photo_pair
    canonical_mean: list[list[Optional[float]]] = field(default_factory=list)
    canonical_within_std: list[list[Optional[float]]] = field(default_factory=list)
    ref_clip_count: int = 0
    clip_outliers_removed: int = 0

    def to_android_template_dict(self) -> dict:
        """Emit strict RFC-8259 dict compatible with Android ReferenceTemplate.fromJson(),
        including optional statistical spread fields for z-score comparisons."""
        return sanitize_json({
            "id": self.id,
            "name": self.name,
            "camera_view": self.camera_view,
            "primary_joint": self.primary_joint,
            "start": self.start,
            "min_range_cm": self.min_range_cm,
            "min_gap_s": self.min_gap_s,
            "avg_lift_s": self.avg_lift_s,
            "avg_lower_s": self.avg_lower_s,
            "tolerance_deg": self.tolerance_deg,
            "ref_rep_count": self.ref_rep_count,
            "turning_point_idx": self.turning_point_idx,
            "feature_names": self.feature_names,
            "feature_weights": self.feature_weights,
            "required_joints": self.required_joints,
            "canonical_curve": self.canonical_curve,
            "truth_tier": self.truth_tier,
            "quality_score": self.quality_score,
            "ref_clip_count": self.ref_clip_count or self.accepted_video_count,
            "canonical_std": self.canonical_std,
            "canonical_within_std": self.canonical_within_std if self.canonical_within_std else self.canonical_std,
            "canonical_p10": self.canonical_p10,
            "canonical_p90": self.canonical_p90,
            "tempo_stats": self.tempo_stats,
            "joint_stats": self.joint_stats,
        })

    def to_source_of_truth_row(self) -> dict:
        """Emit a compact, flat average-value benchmark row for JSON/CSV/SQLite."""
        row: dict = {
            "rank": self.rank,
            "id": self.id,
            "name": self.name,
            "category": self.category,
            "primary_muscle": self.primary_muscle,
            "equipment": self.equipment,
            "truth_tier": self.truth_tier,
            "camera_view": self.camera_view,
            "primary_joint": self.primary_joint,
            "start": self.start,
            "n_datasets": len(self.sources),
            "n_videos": self.accepted_video_count,
            "n_reps": self.ref_rep_count,
            "quality_score": self.quality_score,
            "tolerance_deg": self.tolerance_deg,
            "avg_lift_s": self.avg_lift_s,
            "avg_lower_s": self.avg_lower_s,
            "avg_rep_s": self.tempo_stats.get("avg_rep_s"),
        }
        for j_full in FEATURE_NAMES:
            short = j_full.removesuffix("_deg")
            js = self.joint_stats.get(j_full) or {}
            row[f"avg_{short}_start_deg"] = js.get("start_deg")
            row[f"avg_{short}_peak_deg"] = js.get("turning_point_deg")
            row[f"avg_{short}_lockout_deg"] = js.get("lockout_deg")
            row[f"avg_{short}_min_deg"] = js.get("min_deg")
            row[f"avg_{short}_max_deg"] = js.get("max_deg")
            row[f"avg_{short}_rom_deg"] = js.get("rom_deg")
            row[f"avg_{short}_std_deg"] = js.get("mean_std_deg")
        row["sources"] = ",".join(self.sources)
        row["licenses"] = ",".join(self.licenses)
        return sanitize_json(row)

    def to_dict(self) -> dict:
        d = self.to_android_template_dict()
        d.update(sanitize_json({
            "rank": self.rank,
            "category": self.category,
            "primary_muscle": self.primary_muscle,
            "equipment": self.equipment,
            "truth_tier": self.truth_tier,
            "canonical_mean": self.canonical_mean if self.canonical_mean else self.canonical_curve,
            "canonical_std": self.canonical_std,
            "canonical_within_std": self.canonical_within_std if self.canonical_within_std else self.canonical_std,
            "canonical_p10": self.canonical_p10,
            "canonical_p90": self.canonical_p90,
            "joint_stats": self.joint_stats,
            "tempo_stats": self.tempo_stats,
            "quality_score": self.quality_score,
            "source_video_count": self.source_video_count,
            "accepted_video_count": self.accepted_video_count,
            "rejected_video_count": self.rejected_video_count,
            "outliers_removed": self.outliers_removed,
            "clip_outliers_removed": self.clip_outliers_removed,
            "ref_clip_count": self.ref_clip_count or self.accepted_video_count,
            "sources": self.sources,
            "licenses": self.licenses,
            "trained_at": self.trained_at,
        }))
        return d

    @classmethod
    def from_dict(cls, d: dict) -> "ExerciseStandard":
        return cls(
            id=str(d["id"]),
            name=str(d["name"]),
            camera_view=str(d["camera_view"]),
            primary_joint=str(d["primary_joint"]),
            start=str(d["start"]),
            min_range_cm=float(d["min_range_cm"]),
            min_gap_s=float(d["min_gap_s"]),
            avg_lift_s=float(d["avg_lift_s"]),
            avg_lower_s=float(d["avg_lower_s"]),
            feature_names=list(d["feature_names"]),
            feature_weights=[float(x) for x in d["feature_weights"]],
            canonical_curve=d["canonical_curve"],
            required_joints=list(d["required_joints"]),
            tolerance_deg=float(d.get("tolerance_deg", 14.0)),
            ref_rep_count=int(d.get("ref_rep_count", 0)),
            turning_point_idx=int(d.get("turning_point_idx", 25)),
            rank=int(d.get("rank", 999)),
            category=str(d.get("category", "")),
            primary_muscle=str(d.get("primary_muscle", "")),
            equipment=str(d.get("equipment", "")),
            canonical_std=d.get("canonical_std") or [[None] * len(FEATURE_NAMES) for _ in range(CURVE_LEN)],
            canonical_p10=d.get("canonical_p10") or [[None] * len(FEATURE_NAMES) for _ in range(CURVE_LEN)],
            canonical_p90=d.get("canonical_p90") or [[None] * len(FEATURE_NAMES) for _ in range(CURVE_LEN)],
            joint_stats=dict(d.get("joint_stats") or {}),
            tempo_stats=dict(d.get("tempo_stats") or {}),
            quality_score=float(d.get("quality_score", 0.0)),
            source_video_count=int(d.get("source_video_count", 0)),
            accepted_video_count=int(d.get("accepted_video_count", 0)),
            rejected_video_count=int(d.get("rejected_video_count", 0)),
            outliers_removed=int(d.get("outliers_removed", 0)),
            sources=list(d.get("sources") or []),
            licenses=list(d.get("licenses") or []),
            trained_at=str(d.get("trained_at", "")),
            truth_tier=str(d.get("truth_tier", "silver_single_video")),
            canonical_mean=d.get("canonical_mean") or d["canonical_curve"],
            canonical_within_std=d.get("canonical_within_std") or d.get("canonical_std") or [[None] * len(FEATURE_NAMES) for _ in range(CURVE_LEN)],
            ref_clip_count=int(d.get("ref_clip_count", d.get("accepted_video_count", 0))),
            clip_outliers_removed=int(d.get("clip_outliers_removed", 0)),
        )


def _compute_feature_weights(canonical: np.ndarray) -> np.ndarray:
    raw = np.zeros(len(FEATURE_NAMES), dtype=float)
    for f in range(len(FEATURE_NAMES)):
        col = canonical[:, f]
        finite = np.isfinite(col)
        if finite.mean() < 0.5:
            raw[f] = 0.0
        else:
            p95 = float(np.nanpercentile(col, 95))
            p5 = float(np.nanpercentile(col, 5))
            rom = max(0.0, p95 - p5)
            raw[f] = 0.15 + float(np.clip(rom / 60.0, 0.0, 1.5))
    total = float(raw.sum())
    if total > 1e-9:
        return raw / total
    return np.full(len(FEATURE_NAMES), 1.0 / len(FEATURE_NAMES), dtype=float)


def _curve_weighted_mad(curve: np.ndarray, ref: np.ndarray, weights: np.ndarray) -> float:
    num = 0.0
    den = 0.0
    for f, w in enumerate(weights):
        if w <= 0.0:
            continue
        ok = np.isfinite(curve[:, f]) & np.isfinite(ref[:, f])
        if not ok.any():
            continue
        num += w * float(np.mean(np.abs(curve[ok, f] - ref[ok, f])))
        den += w
    return num / den if den > 0.0 else float("inf")


def extract_clip_reps(
    track: PoseTrack3D,
    spec: ExerciseSpec,
    height_cm: float = 175.0,
    min_conf: float = 0.3,
    source: str = "unknown",
    license_label: str = "unknown",
    source_name: str = "",
) -> ClipExtractionResult:
    """Quality-gate a single clip's pose track and extract resampled rep curves."""
    if track.n_frames < 15:
        return ClipExtractionResult(
            exercise_id=spec.id, accepted=False, reason=f"too_few_frames ({track.n_frames})",
            source=source, license=license_label, source_name=source_name,
        )

    tr = clean_track(track, min_conf=min_conf)
    side = pick_side(tr)

    # Check overall body visibility on the tracked side
    side_idxs = [KP[f"{side}_{j}"] for j in ("sho", "elb", "wri", "hip", "knee", "ank")]
    vis_fracs = [(tr.conf[:, idx] >= min_conf).mean() for idx in side_idxs]
    mean_vis = float(np.mean(vis_fracs))
    usable_joints = sum(1 for vf in vis_fracs if vf >= 0.5)
    if usable_joints < 3:
        return ClipExtractionResult(
            exercise_id=spec.id, accepted=False,
            reason=f"low_visibility ({usable_joints}/6 joints >= 50% frames)",
            source=source, license=license_label, source_name=source_name,
            mean_visibility=mean_vis,
        )

    try:
        calib = calibrate_track(tr, height_cm=height_cm, min_conf=min_conf)
    except ValueError as exc:
        return ClipExtractionResult(
            exercise_id=spec.id, accepted=False, reason=f"calibration_failed: {exc}",
            source=source, license=license_label, source_name=source_name,
            mean_visibility=mean_vis,
        )

    detected_view, _ = view_check(tr)
    yaw_err = estimate_camera_yaw_deg(tr, spec.expected_view)
    use_3d = bool(tr.has_3d and np.isfinite(yaw_err) and yaw_err > 20.0)

    # Pick joint with largest clean vertical ROM
    best_joint = ""
    best_rom = -1.0
    best_h = np.zeros(0, dtype=float)
    for j_name in CANDIDATE_PRIMARY_JOINTS:
        j_idx = KP[f"{side}_{j_name}"]
        vis = float(np.mean((tr.conf[:, j_idx] >= min_conf) & np.isfinite(tr.xy[:, j_idx, 1])))
        if vis < 0.6:
            continue
        h_cm = point_height_cm(tr, calib, j_name, side)
        finite = h_cm[np.isfinite(h_cm)]
        if len(finite) < 10:
            continue
        rom = float(np.percentile(finite, 95) - np.percentile(finite, 5))
        if rom > best_rom:
            best_rom = rom
            best_joint = j_name
            best_h = h_cm

    if not best_joint or best_rom < 8.0:
        return ClipExtractionResult(
            exercise_id=spec.id, accepted=False,
            reason=f"insufficient_rom ({max(0.0, best_rom):.1f} cm)",
            source=source, license=license_label, source_name=source_name,
            mean_visibility=mean_vis, calib_method=calib.method,
        )

    min_range_cm = float(np.clip(0.45 * best_rom, 8.0, 35.0))
    reps = find_reps(
        best_h,
        fps=tr.fps,
        start="auto",
        min_range_cm=min_range_cm,
        min_gap_s=0.75,
        preferred_start=spec.expected_start,
    )
    if not reps:
        return ClipExtractionResult(
            exercise_id=spec.id, accepted=False, reason="no_complete_reps_detected",
            source=source, license=license_label, source_name=source_name,
            primary_joint=best_joint, max_rom_cm=best_rom, mean_visibility=mean_vis,
            calib_method=calib.method,
        )

    features = extract_features(tr, side, use_3d=use_3d)
    curves = np.stack([resample_curve(features, r.t0, r.t1, CURVE_LEN) for r in reps], axis=0)

    lift_times: list[float] = []
    lower_times: list[float] = []
    rep_times: list[float] = []
    turn_idxs: list[float] = []
    for r in reps:
        if r.start == "bottom":
            l0, l1 = r.t0, r.t_mid
            d0, d1 = r.t_mid, r.t1
        else:
            l0, l1 = r.t_mid, r.t1
            d0, d1 = r.t0, r.t_mid
        lift_times.append(max(0.2, (l1 - l0) / tr.fps))
        lower_times.append(max(0.2, (d1 - d0) / tr.fps))
        rep_times.append(max(0.5, (r.t1 - r.t0) / tr.fps))
        span = max(1.0, float(r.t1 - r.t0))
        turn_idxs.append(((r.t_mid - r.t0) / span) * (CURVE_LEN - 1))

    req_joints = [
        j_name for j_name in ALL_CHECK_JOINTS
        if float(np.mean((tr.conf[:, KP[f"{side}_{j_name}"]] >= min_conf) & np.isfinite(tr.xy[:, KP[f"{side}_{j_name}"], 0]))) >= 0.7
    ]

    return ClipExtractionResult(
        exercise_id=spec.id,
        accepted=True,
        reason="ok",
        source=source,
        license=license_label,
        source_name=source_name,
        rep_curves=curves,
        lift_times_s=lift_times,
        lower_times_s=lower_times,
        rep_times_s=rep_times,
        turning_point_idxs=turn_idxs,
        primary_joint=best_joint,
        start=reps[0].start,
        camera_view=detected_view,
        min_range_cm=min_range_cm,
        max_rom_cm=best_rom,
        required_joints=req_joints,
        mean_visibility=mean_vis,
        yaw_error_deg=float(yaw_err),
        calib_method=calib.method,
        angle_mode="3D" if use_3d else "2D",
    )


def train_exercise_standard(
    spec: ExerciseSpec,
    clip_results: list[ClipExtractionResult],
    trained_at: Optional[str] = None,
) -> ExerciseStandard:
    """Aggregate extracted reps across clips, reject outliers via MAD, and compute learned parameters."""
    accepted = [c for c in clip_results if c.accepted and c.rep_curves.shape[0] > 0]
    if not accepted:
        raise ValueError(f"Cannot train standard for '{spec.id}': zero accepted clips with valid reps.")

    # Quality-weighted consensus for primary_joint, start, and camera_view
    pj_votes: Counter[str] = Counter()
    start_votes: Counter[str] = Counter()
    view_votes: Counter[str] = Counter()
    joint_votes: Counter[str] = Counter()
    all_curves_list: list[np.ndarray] = []
    all_clip_ids: list[int] = []
    all_lifts: list[float] = []
    all_lowers: list[float] = []
    all_reps_s: list[float] = []
    all_turns: list[float] = []
    all_min_ranges: list[float] = []

    for c_idx, c in enumerate(accepted):
        n_r = int(c.rep_curves.shape[0])
        weight = max(1, int(round(n_r * max(0.5, c.mean_visibility) * 10)))
        pj_votes[c.primary_joint] += weight
        start_votes[c.start] += weight
        view_votes[c.camera_view] += weight
        for j in c.required_joints:
            joint_votes[j] += 1
        all_curves_list.append(c.rep_curves)
        all_clip_ids.extend([c_idx] * n_r)
        all_lifts.extend(c.lift_times_s)
        all_lowers.extend(c.lower_times_s)
        all_reps_s.extend(c.rep_times_s)
        all_turns.extend(c.turning_point_idxs)
        all_min_ranges.append(c.min_range_cm)

    raw_curves = np.concatenate(all_curves_list, axis=0)  # (N_total, 50, 5)
    raw_clip_ids = np.asarray(all_clip_ids, dtype=int)
    n_total = int(raw_curves.shape[0])

    # Stage 1: Raw per-clip medians + clip-level weighted MAD outlier rejection (equal weight per clip)
    # Doing clip-level rejection BEFORE rep-level rejection prevents a single long rogue video
    # (e.g., 12 bad reps) from outvoting 3 clean 3-rep videos.
    raw_clip_entries: list[dict[str, Any]] = []
    for c_idx in range(len(accepted)):
        idx_in_clip = np.where(raw_clip_ids == c_idx)[0]
        if len(idx_in_clip) == 0:
            continue
        with np.errstate(all="ignore"):
            c_med = np.nanmedian(raw_curves[idx_in_clip], axis=0)
        raw_clip_entries.append({
            "clip_idx": c_idx,
            "rep_indices": idx_in_clip,
            "med": c_med,
        })

    outliers_removed = 0
    clip_outliers_removed = 0
    surviving_clip_indices = set(e["clip_idx"] for e in raw_clip_entries)
    if len(raw_clip_entries) >= 4:
        clip_meds_stack = np.stack([e["med"] for e in raw_clip_entries], axis=0)
        with np.errstate(all="ignore"):
            med_of_meds = np.nanmedian(clip_meds_stack, axis=0)
        mom_weights = _compute_feature_weights(med_of_meds)
        c_dists = np.array([_curve_weighted_mad(e["med"], med_of_meds, mom_weights) for e in raw_clip_entries])
        finite_cd = c_dists[np.isfinite(c_dists)]
        if len(finite_cd) >= 4:
            cd_med = float(np.median(finite_cd))
            cd_mad = float(np.median(np.abs(finite_cd - cd_med)))
            c_thr = max(cd_med + 2.5 * cd_mad, cd_med + 16.0)
            c_keep = np.isfinite(c_dists) & (c_dists <= c_thr)
            if int(c_keep.sum()) >= max(2, len(raw_clip_entries) // 2):
                surviving_clip_indices = set()
                for keep_flag, entry in zip(c_keep, raw_clip_entries):
                    if keep_flag:
                        surviving_clip_indices.add(entry["clip_idx"])
                    else:
                        clip_outliers_removed += 1
                        outliers_removed += int(len(entry["rep_indices"]))

    # Stage 2: Rep-level weighted MAD outlier rejection anchored on median of surviving clip medians
    clip_ok_mask = np.isin(raw_clip_ids, list(surviving_clip_indices))
    surviving_raw_meds = [e["med"] for e in raw_clip_entries if e["clip_idx"] in surviving_clip_indices]
    with np.errstate(all="ignore"):
        init_med = (
            np.nanmedian(np.stack(surviving_raw_meds, axis=0), axis=0)
            if len(surviving_raw_meds) >= 2
            else np.nanmedian(raw_curves[clip_ok_mask], axis=0)
        )
    init_weights = _compute_feature_weights(init_med)

    keep_mask = clip_ok_mask.copy()
    n_after_clip = int(clip_ok_mask.sum())
    if n_after_clip >= 4:
        clip_ok_idxs = np.where(clip_ok_mask)[0]
        dists = np.array([_curve_weighted_mad(raw_curves[i], init_med, init_weights) for i in clip_ok_idxs])
        finite_d = dists[np.isfinite(dists)]
        if len(finite_d) >= 4:
            d_med = float(np.median(finite_d))
            d_mad = float(np.median(np.abs(finite_d - d_med)))
            # Floor prevents dropping normal reps when clips are nearly identical
            threshold = max(d_med + 2.5 * d_mad, d_med + 12.0)
            cand_ok = np.isfinite(dists) & (dists <= threshold)
            if int(cand_ok.sum()) >= max(2, n_after_clip // 2):
                new_mask = np.zeros(n_total, dtype=bool)
                new_mask[clip_ok_idxs[cand_ok]] = True
                outliers_removed += int(n_after_clip - new_mask.sum())
                keep_mask = new_mask

    # Stage 3: Recompute clean per-clip median & within-clip rep-to-rep std (equal weight per lifter/clip)
    clip_entries: list[dict[str, Any]] = []
    for c_idx in sorted(surviving_clip_indices):
        idx_in_clip = np.where(keep_mask & (raw_clip_ids == c_idx))[0]
        if len(idx_in_clip) == 0:
            continue
        c_curves = raw_curves[idx_in_clip]
        c_lifts = [all_lifts[i] for i in idx_in_clip]
        c_lowers = [all_lowers[i] for i in idx_in_clip]
        c_reps_s = [all_reps_s[i] for i in idx_in_clip]
        c_turns = [all_turns[i] for i in idx_in_clip]
        with np.errstate(all="ignore"):
            c_med = np.nanmedian(c_curves, axis=0)
            c_wstd = np.nanstd(c_curves, axis=0, ddof=1) if len(idx_in_clip) >= 2 else None
        clip_entries.append({
            "clip_idx": c_idx,
            "rep_indices": idx_in_clip,
            "curves": c_curves,
            "med": c_med,
            "within_std": c_wstd,
            "lift_med": float(np.median(c_lifts)),
            "lower_med": float(np.median(c_lowers)),
            "rep_med": float(np.median(c_reps_s)),
            "turn_med": float(np.median(c_turns)),
            "lift_std": float(np.std(c_lifts, ddof=1)) if len(c_lifts) >= 2 else None,
            "lower_std": float(np.std(c_lowers, ddof=1)) if len(c_lowers) >= 2 else None,
        })

    # Safety fallback: if filtering wiped every clip, fall back to all raw reps
    if not clip_entries:
        keep_mask = np.ones(n_total, dtype=bool)
        outliers_removed = 0
        clip_outliers_removed = 0
        for c_idx in range(len(accepted)):
            idx_in_clip = np.where(raw_clip_ids == c_idx)[0]
            if len(idx_in_clip) == 0:
                continue
            c_curves = raw_curves[idx_in_clip]
            c_lifts = [all_lifts[i] for i in idx_in_clip]
            c_lowers = [all_lowers[i] for i in idx_in_clip]
            c_reps_s = [all_reps_s[i] for i in idx_in_clip]
            c_turns = [all_turns[i] for i in idx_in_clip]
            with np.errstate(all="ignore"):
                c_med = np.nanmedian(c_curves, axis=0)
                c_wstd = np.nanstd(c_curves, axis=0, ddof=1) if len(idx_in_clip) >= 2 else None
            clip_entries.append({
                "clip_idx": c_idx,
                "rep_indices": idx_in_clip,
                "curves": c_curves,
                "med": c_med,
                "within_std": c_wstd,
                "lift_med": float(np.median(c_lifts)),
                "lower_med": float(np.median(c_lowers)),
                "rep_med": float(np.median(c_reps_s)),
                "turn_med": float(np.median(c_turns)),
                "lift_std": float(np.std(c_lifts, ddof=1)) if len(c_lifts) >= 2 else None,
                "lower_std": float(np.std(c_lowers, ddof=1)) if len(c_lowers) >= 2 else None,
            })

    # Stage 4: Final hierarchical canonical stats (median-of-medians + mean within-clip std)
    surviving_rep_indices = np.concatenate([e["rep_indices"] for e in clip_entries])
    clean_curves = raw_curves[surviving_rep_indices]
    clean_lifts = [all_lifts[i] for i in surviving_rep_indices]
    clean_lowers = [all_lowers[i] for i in surviving_rep_indices]
    clean_reps_s = [all_reps_s[i] for i in surviving_rep_indices]
    clean_turns = [all_turns[i] for i in surviving_rep_indices]
    n_clean = int(clean_curves.shape[0])
    n_clean_clips = len(clip_entries)

    if n_clean_clips >= 2:
        clean_clip_meds = np.stack([e["med"] for e in clip_entries], axis=0)
        valid_within_stds = [e["within_std"] for e in clip_entries if e["within_std"] is not None]
        with np.errstate(all="ignore"):
            canonical_curve = np.nanmedian(clean_clip_meds, axis=0)
            canonical_mean = np.nanmean(clean_clip_meds, axis=0)
            canonical_std = np.nanstd(clean_curves, axis=0)
            canonical_within_std = (
                np.nanmean(np.stack(valid_within_stds, axis=0), axis=0)
                if valid_within_stds
                else canonical_std
            )
            env_source = clean_clip_meds if n_clean_clips >= 3 else clean_curves
            canonical_p10 = np.nanpercentile(env_source, 10, axis=0)
            canonical_p90 = np.nanpercentile(env_source, 90, axis=0)

        turn_idx = int(np.clip(round(float(np.median([e["turn_med"] for e in clip_entries]))), 5, CURVE_LEN - 6))
        avg_lift = max(0.2, float(np.median([e["lift_med"] for e in clip_entries])))
        avg_lower = max(0.2, float(np.median([e["lower_med"] for e in clip_entries])))
        avg_rep = max(0.8, float(np.median([e["rep_med"] for e in clip_entries])))
        valid_lift_stds = [e["lift_std"] for e in clip_entries if e["lift_std"] is not None]
        valid_lower_stds = [e["lower_std"] for e in clip_entries if e["lower_std"] is not None]
        lift_std_s = float(np.mean(valid_lift_stds)) if valid_lift_stds else float(np.std(clean_lifts))
        lower_std_s = float(np.mean(valid_lower_stds)) if valid_lower_stds else float(np.std(clean_lowers))
    else:
        with np.errstate(all="ignore"):
            canonical_curve = np.nanmedian(clean_curves, axis=0)
            canonical_mean = np.nanmean(clean_curves, axis=0)
            canonical_std = (
                np.nanstd(clean_curves, axis=0, ddof=1)
                if n_clean >= 2
                else np.zeros_like(canonical_curve)
            )
            canonical_within_std = canonical_std
            canonical_p10 = np.nanpercentile(clean_curves, 10, axis=0)
            canonical_p90 = np.nanpercentile(clean_curves, 90, axis=0)

        turn_idx = int(np.clip(round(float(np.median(clean_turns))), 5, CURVE_LEN - 6))
        avg_lift = max(0.2, float(np.median(clean_lifts)))
        avg_lower = max(0.2, float(np.median(clean_lowers)))
        avg_rep = max(0.8, float(np.median(clean_reps_s)))
        lift_std_s = float(np.std(clean_lifts, ddof=1)) if n_clean >= 2 else 0.0
        lower_std_s = float(np.std(clean_lowers, ddof=1)) if n_clean >= 2 else 0.0

    weights = _compute_feature_weights(canonical_curve)

    real_video_clips = [c for c in accepted if c.source != "free_exercise_db_photos"]
    is_photo_pair_only = len(real_video_clips) == 0

    if is_photo_pair_only:
        truth_tier = "bronze_photo_pair"
        tolerance_deg = 16.0
    elif len(real_video_clips) >= 2 and n_clean >= 5:
        truth_tier = "gold_multi_video"
        tolerance_deg = 14.0
    else:
        truth_tier = "silver_single_video"
        tolerance_deg = 14.0

    # Data-driven tolerance_deg from inter-rep variance for real videos when >= 3 clean reps exist
    if not is_photo_pair_only and n_clean >= 3:
        per_joint_std = []
        per_joint_w = []
        for f, w in enumerate(weights):
            if w <= 0.0:
                continue
            col = canonical_std[:, f]
            if np.isfinite(col).any():
                per_joint_std.append(float(np.nanmean(col)))
                per_joint_w.append(float(w))
        if per_joint_w and sum(per_joint_w) > 0:
            w_mean_std = float(np.average(per_joint_std, weights=per_joint_w))
            tolerance_deg = float(np.clip(1.8 * w_mean_std + 6.0, 8.0, 22.0))

    min_gap_s = float(np.clip(0.5 * avg_rep, 0.8, 2.5))
    min_range_cm = float(np.clip(np.median(all_min_ranges), 8.0, 35.0))

    # Per-joint human-readable summary stats
    joint_stats: dict[str, dict[str, Optional[float]]] = {}
    for f, j_name in enumerate(FEATURE_NAMES):
        col = canonical_curve[:, f]
        std_col = canonical_std[:, f]
        wstd_col = canonical_within_std[:, f]
        if np.isfinite(col).any():
            joint_stats[j_name] = sanitize_json({
                "weight": float(weights[f]),
                "start_deg": float(col[2]),
                "turning_point_deg": float(col[turn_idx]),
                "lockout_deg": float(col[47]),
                "min_deg": float(np.nanmin(col)),
                "max_deg": float(np.nanmax(col)),
                "rom_deg": float(np.nanmax(col) - np.nanmin(col)),
                "mean_std_deg": float(np.nanmean(std_col)) if np.isfinite(std_col).any() else 0.0,
                "within_std_deg": float(np.nanmean(wstd_col)) if np.isfinite(wstd_col).any() else 0.0,
            })
        else:
            joint_stats[j_name] = sanitize_json({
                "weight": 0.0,
                "start_deg": None, "turning_point_deg": None, "lockout_deg": None,
                "min_deg": None, "max_deg": None, "rom_deg": None,
                "mean_std_deg": None, "within_std_deg": None,
            })

    tempo_stats = sanitize_json({
        "avg_lift_s": avg_lift,
        "lift_std_s": lift_std_s,
        "avg_lower_s": avg_lower,
        "lower_std_s": lower_std_s,
        "avg_rep_s": avg_rep,
        "lower_to_lift_ratio": avg_lower / max(0.2, avg_lift),
    })

    # Required joints visible in >= 50% of accepted clips
    req_joints = [j for j in ALL_CHECK_JOINTS if joint_votes[j] >= max(1, len(accepted) / 2.0)]

    # Quality score [0..100]: rewards multiple clips, clean reps, high visibility, low variance
    rep_score = min(1.0, n_clean / 10.0) * 35.0
    clip_score = min(1.0, len(accepted) / 3.0) * 25.0
    vis_score = float(np.mean([c.mean_visibility for c in accepted])) * 20.0
    consistency_score = max(0.0, 1.0 - max(0.0, tolerance_deg - 8.0) / 20.0) * 20.0
    quality_score = round(min(100.0, rep_score + clip_score + vis_score + consistency_score), 1)
    if is_photo_pair_only:
        quality_score = min(quality_score, 65.0)

    now_iso = trained_at or datetime.now(timezone.utc).replace(microsecond=0).isoformat()
    sources = sorted({c.source for c in accepted if c.source})
    licenses = sorted({c.license for c in accepted if c.license})

    return ExerciseStandard(
        id=spec.id,
        name=spec.name,
        camera_view=view_votes.most_common(1)[0][0] if view_votes else spec.expected_view,
        primary_joint=pj_votes.most_common(1)[0][0],
        start=start_votes.most_common(1)[0][0],
        min_range_cm=round(min_range_cm, 3),
        min_gap_s=round(min_gap_s, 3),
        avg_lift_s=round(avg_lift, 3),
        avg_lower_s=round(avg_lower, 3),
        feature_names=list(FEATURE_NAMES),
        feature_weights=sanitize_json(weights),
        canonical_curve=sanitize_json(canonical_curve),
        required_joints=req_joints,
        tolerance_deg=round(tolerance_deg, 2),
        ref_rep_count=n_clean,
        turning_point_idx=turn_idx,
        rank=spec.rank,
        category=spec.category,
        primary_muscle=spec.primary_muscle,
        equipment=spec.equipment,
        canonical_std=sanitize_json(canonical_std),
        canonical_p10=sanitize_json(canonical_p10),
        canonical_p90=sanitize_json(canonical_p90),
        joint_stats=joint_stats,
        tempo_stats=tempo_stats,
        quality_score=quality_score,
        source_video_count=len(clip_results),
        accepted_video_count=len(accepted),
        rejected_video_count=len(clip_results) - len(accepted),
        outliers_removed=outliers_removed,
        sources=sources,
        licenses=licenses,
        trained_at=now_iso,
        truth_tier=truth_tier,
        canonical_mean=sanitize_json(canonical_mean),
        canonical_within_std=sanitize_json(canonical_within_std),
        ref_clip_count=n_clean_clips,
        clip_outliers_removed=clip_outliers_removed,
    )
