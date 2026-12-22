"""DTW & statistical-envelope comparison against stored exercise standards.

Exact Python parity with Android's DtwAligner.kt:
  - Sakoe-Chiba banded DTW (band_frac=0.32)
  - Tighter trunk_lean_deg tolerance: max(6.0, tolerance_deg * 0.7)
  - Excess-error scoring: round(100 * (1 - clamp(mean_excess / 30.0, 0, 1)))
  - Key-phase diffs at start (2), turning_point (turning_point_idx), lockout (47)
  - Extra optional p10/p90 envelope & z-score checks from trained canonical_std
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
from typing import Optional
import numpy as np

from .pose_extract import (
    PoseTrack3D,
    calibrate_track,
    clean_track,
    estimate_camera_yaw_deg,
    extract_features,
    extract_pose_from_video,
    find_reps,
    load_pose_track,
    pick_side,
    point_height_cm,
    view_check,
)
from .store import load_standard_from_path
from .trainer import ExerciseStandard, resample_curve, sanitize_json

MIN_Z_STD_DEG = 3.0
MIN_Z_STD_TEMPO_S = 0.25


def _joint_tolerance(feature_name: str, base_tol: float) -> float:
    if feature_name == "trunk_lean_deg":
        return max(6.0, base_tol * 0.7)
    return base_tol


def _to_curve_array(nested: list[list[Optional[float]]]) -> np.ndarray:
    arr = np.full((len(nested), len(nested[0]) if nested else 5), np.nan, dtype=float)
    for i, row in enumerate(nested):
        for j, val in enumerate(row):
            if val is not None:
                arr[i, j] = float(val)
    return arr


def _frame_cost(u: np.ndarray, r: np.ndarray, weights: np.ndarray) -> float:
    num = 0.0
    den = 0.0
    for f in range(len(weights)):
        w = weights[f]
        if w <= 0.0 or not math.isfinite(u[f]) or not math.isfinite(r[f]):
            continue
        num += w * abs(u[f] - r[f])
        den += w
    return num / den if den > 0.0 else 0.0


def align_dtw(
    user_curve: np.ndarray,
    ref_curve: np.ndarray,
    weights: np.ndarray,
    band_frac: float = 0.32,
) -> tuple[float, list[tuple[int, int]]]:
    """Sakoe-Chiba banded DTW aligning user_curve [N, F] to ref_curve [M, F]."""
    n = int(user_curve.shape[0])
    m = int(ref_curve.shape[0])
    band = max(5, int(band_frac * max(n, m)))
    inf = 1e12
    dp = np.full((n + 1, m + 1), inf, dtype=float)
    prev_i = np.zeros((n + 1, m + 1), dtype=int)
    prev_j = np.zeros((n + 1, m + 1), dtype=int)
    dp[0, 0] = 0.0

    for i in range(1, n + 1):
        j_lo = max(1, i - band)
        j_hi = min(m, i + band)
        u_row = user_curve[i - 1]
        for j in range(j_lo, j_hi + 1):
            cost = _frame_cost(u_row, ref_curve[j - 1], weights)
            best = dp[i - 1, j - 1]
            bi, bj = i - 1, j - 1
            if dp[i - 1, j] < best:
                best = dp[i - 1, j]
                bi, bj = i - 1, j
            if dp[i, j - 1] < best:
                best = dp[i, j - 1]
                bi, bj = i, j - 1
            dp[i, j] = best + cost
            prev_i[i, j] = bi
            prev_j[i, j] = bj

    path: list[tuple[int, int]] = []
    ci, cj = n, m
    while ci > 0 and cj > 0:
        path.append((ci - 1, cj - 1))
        pi, pj = int(prev_i[ci, cj]), int(prev_j[ci, cj])
        if pi == ci and pj == cj:
            break
        ci, cj = pi, pj
    path.reverse()
    mean_cost = float(dp[n, m] / len(path)) if (path and dp[n, m] < inf / 2.0) else 0.0
    return mean_cost, path


def compare_track_to_standard(
    raw_track: PoseTrack3D,
    standard: ExerciseStandard,
    height_cm: float = 175.0,
    min_conf: float = 0.3,
) -> dict:
    """Compare a user pose track against a stored ExerciseStandard."""
    tr = clean_track(raw_track, min_conf=min_conf)
    side = pick_side(tr)
    calib = calibrate_track(tr, height_cm=height_cm, min_conf=min_conf)
    view, _ = view_check(tr)
    yaw_err = estimate_camera_yaw_deg(tr, standard.camera_view)

    warnings: list[str] = []
    if math.isfinite(yaw_err) and yaw_err > 25.0:
        warnings.append(
            f"Camera is ~{round(yaw_err)}° off reference {standard.camera_view} view (limit ~25°). Re-film to match the demo angle."
        )
    elif not math.isfinite(yaw_err) and view != standard.camera_view:
        warnings.append(f"Camera looks {view}, but reference was filmed from {standard.camera_view} view.")

    use_3d = bool(tr.has_3d and math.isfinite(yaw_err) and yaw_err > 20.0)
    features = extract_features(tr, side, use_3d=use_3d)

    ref_curve = _to_curve_array(standard.canonical_curve)
    ref_std = _to_curve_array(standard.canonical_std)
    ref_within_std = (
        _to_curve_array(standard.canonical_within_std)
        if standard.canonical_within_std
        else np.full_like(ref_curve, np.nan)
    )
    if ref_within_std.shape != ref_curve.shape:
        ref_within_std = ref_std
    ref_p10 = _to_curve_array(standard.canonical_p10)
    ref_p90 = _to_curve_array(standard.canonical_p90)
    active_weights = np.asarray(standard.feature_weights, dtype=float).copy()
    not_measured: list[dict] = []

    for f, base_w in enumerate(standard.feature_weights):
        if base_w <= 0.0:
            continue
        frac = float(np.mean(np.isfinite(features[:, f]))) if tr.n_frames > 0 else 0.0
        if frac < 0.5:
            active_weights[f] = 0.0
            name = standard.feature_names[f]
            not_measured.append({
                "id": name,
                "label": name,
                "reason": f"Not visible in user clip ({round(frac * 100)}% frames)",
            })
    w_sum = float(active_weights.sum())
    if w_sum > 1e-9:
        active_weights /= w_sum

    h_cm = point_height_cm(tr, calib, standard.primary_joint, side)
    reps = find_reps(
        h_cm,
        fps=tr.fps,
        start=standard.start,
        min_range_cm=standard.min_range_cm,
        min_gap_s=standard.min_gap_s,
    )
    if len(reps) < 2:
        warnings.append("Fewer than 2 reps detected. Make sure the clip shows the full set.")

    max_idx = ref_curve.shape[0] - 1
    turn_idx = int(np.clip(standard.turning_point_idx, 5, max(5, max_idx - 5)))
    key_phases = [(2, "start"), (turn_idx, "turning_point"), (min(47, max_idx), "lockout")]
    tol = float(standard.tolerance_deg)

    scored_reps: list[dict] = []
    for idx, rep in enumerate(reps):
        user_curve = resample_curve(features, rep.t0, rep.t1, ref_curve.shape[0])
        mean_err, path = align_dtw(user_curve, ref_curve, active_weights)

        excess_sum = 0.0
        excess_count = 0
        for ui, ri in path:
            num = 0.0
            den = 0.0
            for f, w in enumerate(active_weights):
                u = user_curve[ui, f]
                r = ref_curve[ri, f]
                if w <= 0.0 or not math.isfinite(u) or not math.isfinite(r):
                    continue
                j_tol = _joint_tolerance(standard.feature_names[f], tol)
                excess = max(0.0, abs(u - r) - j_tol)
                num += w * excess
                den += w
            if den > 0.0:
                excess_sum += num / den
                excess_count += 1
        mean_excess = excess_sum / excess_count if excess_count > 0 else 0.0
        score = int(round(100.0 * (1.0 - min(1.0, max(0.0, mean_excess / 30.0)))))

        if rep.start == "bottom":
            lift_s = (rep.t_mid - rep.t0) / tr.fps
            lower_s = (rep.t1 - rep.t_mid) / tr.fps
        else:
            lower_s = (rep.t_mid - rep.t0) / tr.fps
            lift_s = (rep.t1 - rep.t_mid) / tr.fps

        key_diffs: list[dict] = []
        metrics: dict = {
            "lift_s": round(lift_s, 2),
            "lower_s": round(lower_s, 2),
            "tempo_lift_ratio": round(lift_s / standard.avg_lift_s, 2) if standard.avg_lift_s > 0.05 else 1.0,
            "tempo_lower_ratio": round(lower_s / standard.avg_lower_s, 2) if standard.avg_lower_s > 0.05 else 1.0,
            "dtw_mean_error_deg": round(mean_err, 2),
        }
        checklist: list[dict] = []

        for target_ri, phase_name in key_phases:
            if not path:
                continue
            ui, ri = min(path, key=lambda pair: abs(pair[1] - target_ri))
            for f, w in enumerate(active_weights):
                if w <= 0.0:
                    continue
                u = float(user_curve[ui, f])
                r = float(ref_curve[ri, f])
                if not math.isfinite(u) or not math.isfinite(r):
                    continue
                diff = u - r
                j_name = standard.feature_names[f]
                j_tol = _joint_tolerance(j_name, tol)
                outside = abs(diff) > j_tol

                p10 = ref_p10[ri, f] if ref_p10.shape == ref_curve.shape else float("nan")
                p90 = ref_p90[ri, f] if ref_p90.shape == ref_curve.shape else float("nan")
                w_val = ref_within_std[ri, f] if ref_within_std.shape == ref_curve.shape else float("nan")
                p_val = ref_std[ri, f] if ref_std.shape == ref_curve.shape else float("nan")
                s_val = w_val if (math.isfinite(w_val) and w_val >= 0.0) else (p_val if (math.isfinite(p_val) and p_val >= 0.0) else float("nan"))
                outside_env = bool(math.isfinite(p10) and math.isfinite(p90) and (u < p10 or u > p90))
                z_score = float(diff / max(s_val, MIN_Z_STD_DEG)) if math.isfinite(s_val) else None

                metrics[f"{j_name}_{phase_name}"] = round(u, 2)
                checklist.append({
                    "label": f"{j_name} at {phase_name}",
                    "value": round(u, 2),
                    "passed": not outside,
                })
                key_diffs.append({
                    "joint": j_name,
                    "phase": phase_name,
                    "user_deg": round(u, 2),
                    "ref_deg": round(r, 2),
                    "diff_deg": round(diff, 2),
                    "ref_p10": round(float(p10), 2) if math.isfinite(p10) else None,
                    "ref_p90": round(float(p90), 2) if math.isfinite(p90) else None,
                    "ref_std": round(float(s_val), 2) if math.isfinite(s_val) else None,
                    "weight": round(float(w), 4),
                    "outside_tolerance": outside,
                    "outside_p10_p90": outside_env,
                    "z_score": round(z_score, 2) if z_score is not None else None,
                })

        outside_items = [kd for kd in key_diffs if kd["outside_tolerance"]]
        top_fix = None
        if outside_items:
            worst = max(
                outside_items,
                key=lambda kd: kd["weight"] * (abs(kd["diff_deg"]) - _joint_tolerance(kd["joint"], tol)),
            )
            sign = "+" if worst["diff_deg"] >= 0 else ""
            top_fix = (
                f"At {worst['phase'].replace('_', ' ')}: {worst['joint']} "
                f"{worst['user_deg']:.0f}° vs ref {worst['ref_deg']:.0f}° ({sign}{worst['diff_deg']:.0f}°)"
            )

        scored_reps.append({
            "rep": idx + 1,
            "start_s": round(rep.t0 / tr.fps, 2),
            "end_s": round(rep.t1 / tr.fps, 2),
            "score": score,
            "top_fix": top_fix,
            "metrics": metrics,
            "checklist": checklist,
            "key_diffs": key_diffs,
        })

    set_score = int(round(sum(r["score"] for r in scored_reps) / len(scored_reps))) if scored_reps else None

    # Set-level trait comparisons (tennis #methods style: user set median vs ref median / within-lifter std)
    grouped_kd: dict[tuple[str, str], list[dict]] = {}
    for r in scored_reps:
        for kd in r["key_diffs"]:
            grouped_kd.setdefault((kd["joint"], kd["phase"]), []).append(kd)

    trait_comparisons: list[dict] = []
    for (j_name, phase_name), items in grouped_kd.items():
        user_med = float(np.median([it["user_deg"] for it in items]))
        ref_med = float(np.median([it["ref_deg"] for it in items]))
        diff = user_med - ref_med
        p10_vals = [it["ref_p10"] for it in items if it.get("ref_p10") is not None]
        p90_vals = [it["ref_p90"] for it in items if it.get("ref_p90") is not None]
        std_vals = [it["ref_std"] for it in items if it.get("ref_std") is not None]
        p10_med = float(np.median(p10_vals)) if p10_vals else None
        p90_med = float(np.median(p90_vals)) if p90_vals else None
        std_med = float(np.median(std_vals)) if std_vals else None
        w_val = float(np.median([it["weight"] for it in items]))
        z_val = float(diff / max(std_med, MIN_Z_STD_DEG)) if std_med is not None else None
        outside_tol = abs(diff) > _joint_tolerance(j_name, tol)
        outside_env = bool(p10_med is not None and p90_med is not None and (user_med < p10_med or user_med > p90_med))
        trait_comparisons.append({
            "trait": f"{j_name}@{phase_name}",
            "joint": j_name,
            "phase": phase_name,
            "unit": "deg",
            "user_median": round(user_med, 2),
            "ref_median": round(ref_med, 2),
            "diff": round(diff, 2),
            "ref_p10": round(p10_med, 2) if p10_med is not None else None,
            "ref_p90": round(p90_med, 2) if p90_med is not None else None,
            "ref_std": round(std_med, 2) if std_med is not None else None,
            "z_score": round(z_val, 2) if z_val is not None else None,
            "weight": round(w_val, 4),
            "outside_tolerance": outside_tol,
            "outside_p10_p90": outside_env,
        })

    if scored_reps:
        lift_vals = [r["metrics"]["lift_s"] for r in scored_reps]
        lower_vals = [r["metrics"]["lower_s"] for r in scored_reps]
        t_stats = standard.tempo_stats or {}
        for t_joint, t_phase, u_vals, ref_val, std_key in [
            ("lift_s", "concentric", lift_vals, float(standard.avg_lift_s), "lift_std_s"),
            ("lower_s", "eccentric", lower_vals, float(standard.avg_lower_s), "lower_std_s"),
        ]:
            if ref_val <= 0.05:
                continue
            u_med = float(np.median(u_vals))
            diff = u_med - ref_val
            raw_std = t_stats.get(std_key)
            s_val = float(raw_std) if isinstance(raw_std, (int, float)) and math.isfinite(raw_std) else None
            z_val = float(diff / max(s_val, MIN_Z_STD_TEMPO_S)) if s_val is not None else None
            outside_env = bool(s_val is not None and abs(diff) > max(s_val * 1.5, MIN_Z_STD_TEMPO_S))
            trait_comparisons.append({
                "trait": f"{t_joint}@{t_phase}",
                "joint": t_joint,
                "phase": t_phase,
                "unit": "s",
                "user_median": round(u_med, 2),
                "ref_median": round(ref_val, 2),
                "diff": round(diff, 2),
                "ref_p10": None,
                "ref_p90": None,
                "ref_std": round(s_val, 2) if s_val is not None else None,
                "z_score": round(z_val, 2) if z_val is not None else None,
                "weight": 0.1,
                "outside_tolerance": bool(z_val is not None and abs(z_val) >= 2.0),
                "outside_p10_p90": outside_env,
            })

    trait_comparisons.sort(
        key=lambda tc: (tc["weight"] * abs(tc["z_score"])) if tc["z_score"] is not None else (tc["weight"] * abs(tc["diff"])),
        reverse=True,
    )

    angle_z = [tc["z_score"] for tc in trait_comparisons if tc["unit"] == "deg" and tc["z_score"] is not None]
    rms_z_score = round(float(math.sqrt(sum(z * z for z in angle_z) / len(angle_z))), 2) if angle_z else None

    failing_angle_traits = [tc for tc in trait_comparisons if tc["unit"] == "deg" and tc["outside_tolerance"]]
    top_repeated_fix: Optional[str] = None
    if failing_angle_traits:
        worst_tc = max(
            failing_angle_traits,
            key=lambda tc: (tc["weight"] * abs(tc["z_score"])) if tc["z_score"] is not None else (tc["weight"] * (abs(tc["diff"]) - _joint_tolerance(tc["joint"], tol))),
        )
        sign = "+" if worst_tc["diff"] >= 0 else ""
        z_part = f", z={worst_tc['z_score']:+.1f}" if worst_tc["z_score"] is not None else ""
        top_repeated_fix = (
            f"At {worst_tc['phase'].replace('_', ' ')}: {worst_tc['joint']} median "
            f"{worst_tc['user_median']:.0f}° vs ref {worst_tc['ref_median']:.0f}° "
            f"({sign}{worst_tc['diff']:.0f}°{z_part})"
        )
    else:
        top_repeated_fix = next((r["top_fix"] for r in scored_reps if r["top_fix"]), None)

    return sanitize_json({
        "exercise": standard.name,
        "exercise_id": standard.id,
        "mode": "reference_dtw",
        "camera_view": view,
        "angle_mode": "3D (yaw-compensated)" if use_3d else "2D",
        "camera_yaw_error_deg": yaw_err if math.isfinite(yaw_err) else None,
        "tolerance_deg": standard.tolerance_deg,
        "set": {
            "score": set_score,
            "rms_z_score": rms_z_score,
            "n_reps": len(scored_reps),
            "fix_first": top_repeated_fix,
            "ref_lift_s": standard.avg_lift_s,
            "ref_lower_s": standard.avg_lower_s,
            "ref_truth_tier": standard.truth_tier,
            "ref_clip_count": standard.ref_clip_count or standard.accepted_video_count,
            "ref_rep_count": standard.ref_rep_count,
        },
        "trait_comparisons": trait_comparisons,
        "reps": scored_reps,
        "not_measured": not_measured,
        "warnings": warnings,
    })


def compare_video_to_standard(
    video_path: Path | str,
    exercise_id_or_name: str,
    store_or_file: Path | str,
    height_cm: float = 175.0,
    backend: str = "mediapipe",
    device: str = "auto",
    rtmlib_mode: str = "balanced",
) -> dict:
    std = load_standard_from_path(store_or_file, exercise_id_or_name)
    track = extract_pose_from_video(video_path, backend=backend, device=device, rtmlib_mode=rtmlib_mode)
    return compare_track_to_standard(track, std, height_cm=height_cm)


def main() -> None:
    parser = argparse.ArgumentParser(description="Compare a user exercise video or pose JSON against stored standards")
    parser.add_argument("--standard-db", required=True, help="Path to standards.sqlite, standards.json, or output dir")
    parser.add_argument("--exercise", required=True, help="Exercise ID or name (e.g. bb_back_squat)")
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--video", type=Path, help="Path to user exercise video (.mp4, .mov, ...)")
    group.add_argument("--pose-json", type=Path, help="Path to pre-extracted pose track (.json or .npz)")
    parser.add_argument("--height-cm", type=float, default=175.0, help="User height in cm for pixel calibration")
    parser.add_argument("--backend", default="mediapipe", choices=["mediapipe", "rtmlib"])
    parser.add_argument("--device", default="auto", choices=["auto", "cuda", "cpu"], help="Compute device for rtmlib")
    parser.add_argument("--rtmlib-mode", default="balanced", choices=["lightweight", "balanced", "performance"], help="rtmlib model size")
    parser.add_argument("--out", type=Path, help="Optional path to write comparison JSON")
    args = parser.parse_args()

    std = load_standard_from_path(args.standard_db, args.exercise)
    if args.video:
        track = extract_pose_from_video(
            args.video, backend=args.backend, device=args.device, rtmlib_mode=args.rtmlib_mode
        )
    else:
        track = load_pose_track(args.pose_json)

    result = compare_track_to_standard(track, std, height_cm=args.height_cm)
    text = json.dumps(result, indent=2, allow_nan=False)
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(text, encoding="utf-8")
        print(f"Wrote comparison report to {args.out}")
    else:
        print(text)


if __name__ == "__main__":
    main()
