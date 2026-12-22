"""CLI runner: fetch public exercise videos once, extract pose standards, discard videos.

Examples:
  # Export the canonical Top 200 exercise catalog
  python3 -m training.run_training --list-top200 --out-dir training/output

  # Discover matching videos from wger public API without downloading/training
  python3 -m training.run_training --sources wger --discover-only --out-dir training/output

  # Train from wger + local Kaggle/Fitness-AQA/custom folder (deletes remote videos after extraction)
  python3 -m training.run_training --sources wger,local --local-dir /path/to/videos --out-dir training/output

  # Run a fast offline synthetic demo to verify DB/JSON/Android template output
  python3 -m training.run_training --synthetic-demo --out-dir training/output
"""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import signal
import sys
import tempfile
import time
from typing import Callable, Optional
import numpy as np

from .checkpoint import CheckpointStore, make_clip_key
from .datasets import (
    DatasetManifest,
    FitnessAqaIngester,
    FreeExerciseDbMetadataFetcher,
    LocalDatasetIngester,
    MmFitIngester,
    PexelsVideoFetcher,
    QevdIngester,
    VideoCandidate,
    WgerVideoFetcher,
    download_image_pair_to_temp,
    download_to_temp,
    validate_candidate_ids,
)
from .pose_extract import (
    KP,
    PoseTrack3D,
    build_track_from_photo_pair,
    extract_pose_from_image,
    extract_pose_from_video,
    load_mmfit_pose_segment,
    load_pose_track,
)
from .store import StandardStore
from .top200_exercises import (
    BY_ID,
    TOP_200_EXERCISES,
    export_top200_catalog,
    match_exercise_name,
)
from .trainer import (
    ClipExtractionResult,
    ExerciseStandard,
    extract_clip_reps,
    train_exercise_standard,
)


def _now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat()


def _configure_unbuffered_io() -> None:
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(line_buffering=True)
        except Exception:
            pass


def _log(msg: str) -> None:
    print(msg, flush=True)


def _fmt_elapsed(seconds: float) -> str:
    s = max(0, int(round(seconds)))
    h, rem = divmod(s, 3600)
    m, sec = divmod(rem, 60)
    if h:
        return f"{h}h{m:02d}m{sec:02d}s"
    return f"{m}m{sec:02d}s"


def _make_synthetic_track(
    exercise_kind: str,
    n_reps: int = 4,
    fps: float = 30.0,
    rep_s: float = 3.0,
    noise_px: float = 1.5,
    rng_seed: int = 42,
    depth_scale: float = 1.0,
    lean_bias_deg: float = 0.0,
) -> PoseTrack3D:
    """Generate a realistic COCO-17 side-view synthetic PoseTrack3D for demos and tests."""
    rng = np.random.default_rng(rng_seed)
    t_len = int(round(n_reps * rep_s * fps)) + int(round(0.6 * fps))
    xy = np.zeros((t_len, 17, 2), dtype=float)
    conf = np.full((t_len, 17), 0.95, dtype=float)
    world = np.zeros((t_len, 17, 3), dtype=float)

    # Approximate segment lengths in pixels (175 cm person ~ 440 px tall, ~0.4 cm/px)
    foot_x, foot_y = 640.0, 620.0
    shin_l = 105.0
    thigh_l = 108.0
    torso_l = 128.0
    u_arm_l = 78.0
    f_arm_l = 70.0

    for t in range(t_len):
        sec = t / fps
        # Smooth cyclic phase 0 -> 1 -> 0 per rep
        phase = 0.5 * (1.0 - np.cos(2.0 * np.pi * max(0.0, sec - 0.3) / rep_s))
        if sec < 0.3 or sec > 0.3 + n_reps * rep_s:
            phase = 0.0
        p = float(phase) * depth_scale

        if exercise_kind == "squat":
            shin_rad = np.radians(18.0 * p)
            thigh_rad = np.radians(78.0 * p)
            torso_rad = np.radians(28.0 * p + lean_bias_deg)
            ank = np.array([foot_x, foot_y - 16.0])
            knee = ank + shin_l * np.array([np.sin(shin_rad), -np.cos(shin_rad)])
            hip = knee + thigh_l * np.array([-np.sin(thigh_rad), -np.cos(thigh_rad)])
            sho = hip + torso_l * np.array([np.sin(torso_rad), -np.cos(torso_rad)])
            nose = sho + np.array([8.0, -44.0])
            elb = sho + u_arm_l * np.array([0.25, 0.96])
            wri = elb + f_arm_l * np.array([0.85, -0.52])
        elif exercise_kind == "curl":
            ank = np.array([foot_x, foot_y - 16.0])
            knee = ank + np.array([0.0, -shin_l])
            hip = knee + np.array([0.0, -thigh_l])
            torso_rad = np.radians(lean_bias_deg * p)
            sho = hip + torso_l * np.array([-np.sin(torso_rad), -np.cos(torso_rad)])
            nose = sho + np.array([6.0, -44.0])
            elb = sho + u_arm_l * np.array([0.10, 0.995])
            # Forearm sweeps from nearly straight down (168° elbow) to full curl (42° elbow)
            curl_ang = np.radians(12.0 + 128.0 * p)
            wri = elb + f_arm_l * np.array([np.sin(curl_ang), np.cos(curl_ang)])
        elif exercise_kind == "ohp":
            ank = np.array([foot_x, foot_y - 16.0])
            knee = ank + np.array([0.0, -shin_l])
            hip = knee + np.array([0.0, -thigh_l])
            torso_rad = np.radians(lean_bias_deg * p)
            sho = hip + torso_l * np.array([-np.sin(torso_rad), -np.cos(torso_rad)])
            nose = sho + np.array([6.0, -44.0])
            # Arms press straight overhead
            u_ang = np.radians(15.0 + 150.0 * p)
            elb = sho + u_arm_l * np.array([np.sin(u_ang), np.cos(u_ang)])
            wri = elb + np.array([10.0 * (1.0 - p), -f_arm_l])
        elif exercise_kind == "pushup":
            body_rad = np.radians(14.0 + 18.0 * (1.0 - p))
            ank = np.array([foot_x - 190.0, foot_y - 16.0])
            knee = ank + shin_l * np.array([np.cos(body_rad), -np.sin(body_rad)])
            hip = knee + thigh_l * np.array([np.cos(body_rad), -np.sin(body_rad)])
            sho = hip + torso_l * np.array([np.cos(body_rad), -np.sin(body_rad)])
            nose = sho + np.array([34.0, -16.0])
            wri = np.array([sho[0] + 4.0, foot_y - 10.0])
            bend = 46.0 * p
            elb = 0.5 * (sho + wri) + np.array([-bend, -6.0])
        elif exercise_kind == "rdl":
            ank = np.array([foot_x, foot_y - 16.0])
            knee = ank + np.array([6.0 * p, -shin_l])
            hip_shift = 42.0 * p
            hip = knee + np.array([-hip_shift, -thigh_l])
            torso_rad = np.radians(72.0 * p + lean_bias_deg)
            sho = hip + torso_l * np.array([np.sin(torso_rad), -np.cos(torso_rad)])
            nose = sho + np.array([28.0 * p, -38.0 * (1.0 - 0.5 * p)])
            elb = sho + np.array([0.0, u_arm_l])
            wri = elb + np.array([0.0, f_arm_l])
        else:
            raise ValueError(f"Unknown synthetic kind: {exercise_kind}")

        pts = {
            "nose": nose, "l_eye": nose + [-4, -4], "r_eye": nose + [4, -4],
            "l_ear": nose + [-10, -2], "r_ear": nose + [10, -2],
            "l_sho": sho + [-4, 0], "r_sho": sho + [4, 0],
            "l_elb": elb + [-3, 0], "r_elb": elb + [3, 0],
            "l_wri": wri + [-2, 0], "r_wri": wri + [2, 0],
            "l_hip": hip + [-4, 0], "r_hip": hip + [4, 0],
            "l_knee": knee + [-3, 0], "r_knee": knee + [3, 0],
            "l_ank": ank + [-3, 0], "r_ank": ank + [3, 0],
        }
        for k_name, pt in pts.items():
            idx = KP[k_name]
            jitter = rng.normal(0.0, noise_px, size=2)
            xy[t, idx] = pt + jitter
            world[t, idx, :2] = (xy[t, idx] - np.array([640.0, 420.0])) * 0.004
            world[t, idx, 2] = 0.0

    return PoseTrack3D(fps=fps, width=1280, height=720, xy=xy, conf=conf, world_xyz=world)


def run_synthetic_demo(out_dir: Path) -> dict:
    """Fast offline demo generating verified standards.json, standards.sqlite & Android templates."""
    started = _now_iso()
    demo_specs = [
        ("bb_back_squat", "squat"),
        ("db_bicep_curl", "curl"),
        ("bb_ohp", "ohp"),
        ("push_up", "pushup"),
        ("bb_rdl", "rdl"),
    ]
    standards: list[ExerciseStandard] = []
    videos_processed = 0

    for eid, kind in demo_specs:
        spec = BY_ID[eid]
        clips: list[ClipExtractionResult] = []
        for i, (rep_s, depth, seed) in enumerate([(2.8, 1.0, 11), (3.1, 0.98, 22), (3.0, 1.02, 33)]):
            tr = _make_synthetic_track(kind, n_reps=3, rep_s=rep_s, depth_scale=depth, noise_px=1.2, rng_seed=seed + i)
            res = extract_clip_reps(
                tr, spec, height_cm=175.0,
                source="synthetic_demo", license_label="internal-synthetic", source_name=f"{eid}_clip_{i+1}",
            )
            clips.append(res)
            videos_processed += 1
        std = train_exercise_standard(spec, clips)
        standards.append(std)

    store = StandardStore(out_dir)
    report = store.save_all(
        standards,
        sources=["synthetic_demo"],
        videos_processed=videos_processed,
        started_at=started,
        notes="Synthetic calibration demo across 5 core lifts",
        merge_existing=False,
    )
    print(f"[SYNTHETIC DEMO] Trained {len(standards)} exercises -> {store.json_path}, {store.db_path}, {store.android_dir}")
    return report


def process_candidate(
    candidate: VideoCandidate,
    keep_videos: bool,
    temp_dir: Path,
    height_cm: float,
    backend: str,
    device: str = "auto",
    rtmlib_mode: str = "balanced",
) -> ClipExtractionResult:
    """Extract pose & rep curves from a single candidate; delete temp download immediately."""
    spec = BY_ID[candidate.exercise_id]
    local_path: Optional[Path] = None
    downloaded_paths: list[Path] = []
    try:
        file_kind = candidate.metadata.get("file_kind")
        sf = int(candidate.metadata.get("start_frame") or 0)
        ef_raw = candidate.metadata.get("end_frame")
        ef = int(ef_raw) if ef_raw is not None else None

        if file_kind == "mmfit_pose_segment":
            track = load_mmfit_pose_segment(
                pose_2d_path=candidate.metadata["pose_2d_path"],
                start_frame=sf,
                end_frame=ef,
                pose_3d_path=candidate.metadata.get("pose_3d_path"),
                fps=float(candidate.metadata.get("fps") or 30.0),
            )
        elif file_kind == "photo_pair":
            downloaded_paths = download_image_pair_to_temp(candidate, temp_dir)
            s_xy, s_cf, s_w, w0, h0 = extract_pose_from_image(
                downloaded_paths[0], backend=backend, device=device, rtmlib_mode=rtmlib_mode
            )
            p_xy, p_cf, p_w, _, _ = extract_pose_from_image(
                downloaded_paths[1], backend=backend, device=device, rtmlib_mode=rtmlib_mode
            )
            track = build_track_from_photo_pair(
                s_xy, s_cf, p_xy, p_cf, w0, h0, start_world=s_w, peak_world=p_w
            )
        elif candidate.is_local:
            local_path = Path(candidate.url_or_path)
            if file_kind == "pose" or local_path.suffix.lower() in (".json", ".npz"):
                track = load_pose_track(local_path)
            else:
                track = extract_pose_from_video(
                    local_path,
                    backend=backend,
                    device=device,
                    rtmlib_mode=rtmlib_mode,
                    start_frame=sf,
                    end_frame=ef,
                )
        else:
            local_path = download_to_temp(candidate, temp_dir)
            downloaded_paths = [local_path]
            track = extract_pose_from_video(
                local_path,
                backend=backend,
                device=device,
                rtmlib_mode=rtmlib_mode,
                start_frame=sf,
                end_frame=ef,
            )

        return extract_clip_reps(
            track,
            spec,
            height_cm=height_cm,
            source=candidate.source,
            license_label=candidate.license,
            source_name=candidate.source_name,
        )
    except Exception as exc:
        return ClipExtractionResult(
            exercise_id=spec.id,
            accepted=False,
            reason=f"processing_error: {exc}",
            source=candidate.source,
            license=candidate.license,
            source_name=candidate.source_name,
        )
    finally:
        if not keep_videos:
            for dp in downloaded_paths:
                if dp.exists():
                    try:
                        dp.unlink()
                    except OSError:
                        pass


def discover_candidates(
    sources: list[str],
    local_dirs: list[Path],
    target_ids: Optional[set[str]],
    min_match_score: float,
    include_free_ex_db: bool,
    out_dir: Path,
    qevd_dirs: Optional[list[Path]] = None,
    mmfit_dirs: Optional[list[Path]] = None,
    fitness_aqa_dirs: Optional[list[Path]] = None,
    exclude_error_clips: bool = True,
) -> DatasetManifest:
    all_candidates: list[VideoCandidate] = []
    all_unmatched: list[dict] = []
    notes: dict = {}

    if "wger" in sources:
        _log("Discovering videos from wger public REST API...")
        try:
            cands, unm = WgerVideoFetcher().fetch_candidates(
                target_ids=target_ids, min_match_score=min_match_score
            )
            all_candidates.extend(cands)
            all_unmatched.extend(unm)
            notes["wger_matched"] = len(cands)
            _log(f"  wger: {len(cands)} matched, {len(unm)} unmatched")
        except Exception as exc:
            notes["wger_error"] = str(exc)
            _log(f"  wger warning: {exc}")

    if "local" in sources and local_dirs:
        _log(f"Scanning {len(local_dirs)} local dataset director{'y' if len(local_dirs)==1 else 'ies'}...")
        cands, unm = LocalDatasetIngester(local_dirs).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["local_matched"] = len(cands)
        _log(f"  local: {len(cands)} matched, {len(unm)} unmatched")

    if qevd_dirs:
        _log(f"Scanning QEVD director{'y' if len(qevd_dirs)==1 else 'ies'} (exclude_mistakes={exclude_error_clips})...")
        cands, unm = QevdIngester(qevd_dirs, exclude_mistakes=exclude_error_clips).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["qevd_matched"] = len(cands)
        _log(f"  qevd: {len(cands)} matched, {len(unm)} unmatched")

    if mmfit_dirs:
        _log(f"Scanning MM-Fit director{'y' if len(mmfit_dirs)==1 else 'ies'}...")
        cands, unm = MmFitIngester(mmfit_dirs).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["mmfit_matched"] = len(cands)
        _log(f"  mmfit: {len(cands)} matched, {len(unm)} unmatched")

    if fitness_aqa_dirs:
        _log(f"Scanning Fitness-AQA director{'y' if len(fitness_aqa_dirs)==1 else 'ies'} (exclude_errors={exclude_error_clips})...")
        cands, unm = FitnessAqaIngester(fitness_aqa_dirs, exclude_errors=exclude_error_clips).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["fitness_aqa_matched"] = len(cands)
        _log(f"  fitness_aqa: {len(cands)} matched, {len(unm)} unmatched")

    if "pexels" in sources:
        fetcher = PexelsVideoFetcher()
        if fetcher.enabled:
            covered = {c.exercise_id for c in all_candidates}
            targets = [e for e in TOP_200_EXERCISES if (target_ids is None or e.id in target_ids)]
            _log("Querying Pexels API for missing exercises...")
            cands, unm = fetcher.fetch_candidates(exercises=targets, skip_ids=covered)
            all_candidates.extend(cands)
            all_unmatched.extend(unm)
            notes["pexels_matched"] = len(cands)
            _log(f"  pexels: {len(cands)} matched")
        else:
            notes["pexels_skipped"] = "PEXELS_API_KEY not set"
            _log("  pexels skipped: set PEXELS_API_KEY to enable")

    if "free_exercise_db_photos" in sources:
        _log("Discovering real-human start/peak photo pairs from free-exercise-db...")
        try:
            cands, unm = FreeExerciseDbMetadataFetcher().fetch_photo_pair_candidates(
                target_ids=target_ids,
                min_match_score=max(0.55, min_match_score),
            )
            all_candidates.extend(cands)
            all_unmatched.extend(unm)
            notes["free_exercise_db_photos_matched"] = len(cands)
            _log(f"  free-exercise-db photos: {len(cands)} matched")
        except Exception as exc:
            notes["free_exercise_db_photos_error"] = str(exc)
            _log(f"  free-exercise-db photos warning: {exc}")

    if include_free_ex_db:
        _log("Cross-referencing yuhonas/free-exercise-db metadata...")
        try:
            aligned = FreeExerciseDbMetadataFetcher().fetch_alignment()
            meta_path = out_dir / "free_exercise_db_alignment.json"
            meta_path.parent.mkdir(parents=True, exist_ok=True)
            meta_path.write_text(json.dumps(aligned, indent=2, allow_nan=False), encoding="utf-8")
            notes["free_exercise_db_aligned"] = len(aligned)
            _log(f"  free-exercise-db aligned: {len(aligned)}/200 -> {meta_path}")
        except Exception as exc:
            notes["free_exercise_db_error"] = str(exc)
            _log(f"  free-exercise-db warning: {exc}")

    valid = validate_candidate_ids(all_candidates)
    manifest = DatasetManifest(
        created_at=_now_iso(),
        sources=sources,
        candidates=valid,
        unmatched=all_unmatched,
        notes=notes,
    )
    manifest_path = out_dir / "dataset_manifest.json"
    manifest.save(manifest_path)
    _log(f"Saved manifest ({len(valid)} candidates across {len({c.exercise_id for c in valid})} exercises) -> {manifest_path}")
    return manifest


def run_training_loop(
    store: StandardStore,
    checkpoint: CheckpointStore,
    grouped: dict[str, list[VideoCandidate]],
    ordered_ids: list[str],
    sources: list[str],
    *,
    max_videos_per_exercise: int = 6,
    height_cm: float = 175.0,
    backend: str = "mediapipe",
    device: str = "auto",
    rtmlib_mode: str = "balanced",
    save_every: int = 1,
    keep_videos: bool = False,
    resume: bool = True,
    retry_skipped: bool = False,
    no_clip_cache: bool = False,
    limit: Optional[int] = None,
    process_fn: Callable[..., ClipExtractionResult] = process_candidate,
) -> dict:
    """Durable, resumable training loop with per-clip caching and atomic per-exercise checkpoints."""
    started = _now_iso()
    t0_mono = time.monotonic()
    total_matched = len(ordered_ids)
    already_trained_ids = {s.id for s in store.list_standards()}
    prev_skipped = checkpoint.get_skipped()

    work_ids: list[str] = []
    skipped_prior_count = 0
    trained_prior_count = 0
    for eid in ordered_ids:
        if resume and eid in already_trained_ids:
            trained_prior_count += 1
            continue
        if resume and not retry_skipped and eid in prev_skipped:
            avail_count = len(grouped.get(eid) or [])
            prev_tried = int(prev_skipped[eid].get("clips_tried", 0))
            if avail_count <= prev_tried:
                skipped_prior_count += 1
                continue
        work_ids.append(eid)

    if limit is not None:
        work_ids = work_ids[:limit]

    _log(
        f"Resume status: {trained_prior_count} already trained, "
        f"{skipped_prior_count} previously skipped, {len(work_ids)} remaining "
        f"(total matched: {total_matched})."
    )

    if not work_ids:
        existing_ids = sorted(already_trained_ids)
        cov = store.coverage_report()
        checkpoint.save_progress({
            "status": "completed",
            "started_at": started,
            "total_exercises": total_matched,
            "trained_count": len(existing_ids),
            "skipped_count": len(checkpoint.get_skipped()),
            "remaining_count": 0,
            "videos_processed": 0,
            "elapsed_s": round(time.monotonic() - t0_mono, 1),
            "current_exercise": None,
            "trained_ids": existing_ids,
        })
        return cov

    interrupted = False
    prev_sigint = signal.getsignal(signal.SIGINT)
    prev_sigterm = signal.getsignal(signal.SIGTERM)

    def _handle_stop(signum, frame):
        nonlocal interrupted
        interrupted = True
        _log(f"\n[INTERRUPT] Signal {signum} received — finishing current atomic write and checkpointing...")

    can_install_signals = False
    try:
        signal.signal(signal.SIGINT, _handle_stop)
        signal.signal(signal.SIGTERM, _handle_stop)
        can_install_signals = True
    except ValueError:
        pass  # non-main thread

    trained_this_run: list[ExerciseStandard] = []
    pending_checkpoint: list[ExerciseStandard] = []
    pending_rejections: list[dict] = []
    videos_processed = 0
    save_every_eff = max(1, int(save_every))
    completed_work = 0
    all_trained_ids = set(already_trained_ids)
    total_work = len(work_ids)

    def _progress_snapshot(status: str, current_exercise: Optional[str]) -> None:
        checkpoint.save_progress({
            "status": status,
            "started_at": started,
            "total_exercises": total_matched,
            "trained_count": len(all_trained_ids),
            "skipped_count": len(checkpoint.get_skipped()),
            "remaining_count": max(0, total_work - completed_work),
            "videos_processed": videos_processed,
            "elapsed_s": round(time.monotonic() - t0_mono, 1),
            "current_exercise": current_exercise,
            "trained_ids": sorted(all_trained_ids),
        })

    def _flush_pending(notes: str) -> Optional[dict]:
        nonlocal pending_rejections
        report_out = None
        if pending_checkpoint:
            report_out = store.save_all(
                pending_checkpoint,
                sources=sources,
                videos_processed=videos_processed,
                started_at=started,
                notes=notes,
                merge_existing=True,
            )
            _log(
                f"  [CHECKPOINT SAVED {report_out['trained_count']}/200] "
                f"-> {store.db_path} ({_fmt_elapsed(time.monotonic() - t0_mono)})"
            )
            pending_checkpoint.clear()
        if pending_rejections:
            checkpoint.append_rejections(pending_rejections)
            pending_rejections.clear()
        return report_out

    try:
        _progress_snapshot("running", work_ids[0])
        with tempfile.TemporaryDirectory(prefix="gymcoach_train_") as tmp_root:
            temp_dir = Path(tmp_root) if not keep_videos else (store.out_dir / "downloaded_videos")
            if keep_videos:
                temp_dir.mkdir(parents=True, exist_ok=True)

            for idx, eid in enumerate(work_ids, start=1):
                if interrupted:
                    break
                spec = BY_ID[eid]
                pct = (100.0 * (idx - 1)) / max(1, total_work)
                elapsed_str = _fmt_elapsed(time.monotonic() - t0_mono)
                all_cands = grouped[eid]
                video_cands = sorted(
                    [c for c in all_cands if c.metadata.get("file_kind") != "photo_pair"],
                    key=lambda c: -c.match_score,
                )[:max_videos_per_exercise]
                photo_cands = sorted(
                    [c for c in all_cands if c.metadata.get("file_kind") == "photo_pair"],
                    key=lambda c: -c.match_score,
                )[:1]

                clip_cache = {} if no_clip_cache else checkpoint.load_clip_cache(eid)
                results: list[ClipExtractionResult] = []
                mid_exercise_interrupted = False
                _progress_snapshot("running", eid)

                def _run_candidate(cand: VideoCandidate, is_photo: bool = False) -> ClipExtractionResult:
                    nonlocal videos_processed
                    ckey = make_clip_key(cand)
                    if ckey in clip_cache:
                        cached_res = clip_cache[ckey]
                        tag = "accepted" if cached_res.accepted else "rejected"
                        _log(f"  cached ({cand.source}): {tag} ({cached_res.reason})")
                        return cached_res
                    res = process_fn(
                        cand,
                        keep_videos=keep_videos,
                        temp_dir=temp_dir,
                        height_cm=height_cm,
                        backend=backend,
                        device=device,
                        rtmlib_mode=rtmlib_mode,
                    )
                    videos_processed += 1
                    checkpoint.save_clip_result(eid, ckey, res)
                    clip_cache[ckey] = res
                    if not res.accepted:
                        pending_rejections.append({
                            "exercise_id": eid,
                            "source": cand.source,
                            "source_name": cand.source_name,
                            "reason": res.reason,
                        })
                        checkpoint.append_rejections(pending_rejections)
                        pending_rejections.clear()
                        _log(f"  rejected ({cand.source}): {res.reason}")
                    else:
                        kind_lbl = "interp reps" if is_photo else "reps"
                        _log(f"  accepted ({cand.source}): {res.rep_curves.shape[0]} {kind_lbl}, view={res.camera_view}, joint={res.primary_joint}")
                    _progress_snapshot("running", eid)
                    return res

                if video_cands:
                    _log(f"[{idx}/{total_work} | {pct:4.0f}% | {elapsed_str}] #{spec.rank:03d} {spec.id} — {len(video_cands)} real video clip(s)")
                    for cand in video_cands:
                        results.append(_run_candidate(cand, is_photo=False))
                        if interrupted:
                            mid_exercise_interrupted = True
                            break

                if not mid_exercise_interrupted and not any(r.accepted for r in results) and photo_cands:
                    _log(f"[{idx}/{total_work} | {pct:4.0f}% | {elapsed_str}] #{spec.rank:03d} {spec.id} — falling back to free-exercise-db photo pair")
                    for cand in photo_cands:
                        results.append(_run_candidate(cand, is_photo=True))
                        if interrupted:
                            mid_exercise_interrupted = True
                            break

                if mid_exercise_interrupted:
                    _log(f"  [PAUSED MID-EXERCISE] Cached {len(results)} clip(s) for {spec.id}; will resume cleanly.")
                    break

                if any(r.accepted for r in results):
                    std = train_exercise_standard(spec, results)
                    trained_this_run.append(std)
                    pending_checkpoint.append(std)
                    all_trained_ids.add(std.id)
                    checkpoint.clear_skipped(std.id)
                    _log(f"  -> TRAINED {spec.id} [{std.truth_tier}]: clips={std.ref_clip_count}, reps={std.ref_rep_count}, tol=±{std.tolerance_deg}°, quality={std.quality_score}")
                    completed_work += 1
                    if len(pending_checkpoint) >= save_every_eff:
                        _flush_pending(f"Incremental checkpoint ({len(trained_this_run)} trained this run)")
                    _progress_snapshot("running", None)
                else:
                    checkpoint.record_skipped(eid, reason="no_accepted_clips", clips_tried=len(results))
                    completed_work += 1
                    _log(f"  -> SKIPPED {spec.id}: no accepted clips (recorded so --resume skips it)")
                    _progress_snapshot("running", None)
    finally:
        if can_install_signals:
            signal.signal(signal.SIGINT, prev_sigint)
            signal.signal(signal.SIGTERM, prev_sigterm)
        final_status = "interrupted" if interrupted else "completed"
        final_report = _flush_pending(f"Final flush ({final_status}, {len(trained_this_run)} trained this run)")
        if final_report is None:
            final_report = store.coverage_report()
        _progress_snapshot(final_status, None)
        if interrupted:
            _log(
                f"[SAFE STOP] Saved {len(all_trained_ids)} trained / {len(checkpoint.get_skipped())} skipped. "
                f"Re-run with --resume to continue from where it stopped."
            )

    return final_report


def main() -> None:
    _configure_unbuffered_io()
    parser = argparse.ArgumentParser(
        description="Train Top-200 GymCoach biomechanical exercise standards from public datasets"
    )
    parser.add_argument("--out-dir", type=Path, default=Path("training/output"), help="Output directory for JSON/SQLite/templates")
    parser.add_argument("--sources", default="wger,local,qevd,mmfit,fitness_aqa,free_exercise_db_photos", help="Comma-separated sources: wger,local,qevd,mmfit,fitness_aqa,free_exercise_db_photos,pexels")
    parser.add_argument("--local-dir", type=Path, action="append", default=[], help="Local dataset directory (repeatable)")
    parser.add_argument("--qevd-dir", type=Path, action="append", default=[], help="QEVD dataset directory (repeatable)")
    parser.add_argument("--mmfit-dir", type=Path, action="append", default=[], help="MM-Fit dataset directory (repeatable)")
    parser.add_argument("--fitness-aqa-dir", type=Path, action="append", default=[], help="Fitness-AQA dataset directory (repeatable)")
    parser.add_argument("--include-error-clips", action="store_true", help="Include QEVD/Fitness-AQA clips tagged with form errors (default: excluded)")
    parser.add_argument("--manifest", type=Path, help="Reuse a previously saved dataset_manifest.json")
    parser.add_argument("--exercises", help="Comma-separated exercise IDs or names to filter")
    parser.add_argument("--limit", type=int, help="Max number of exercises to train")
    parser.add_argument("--max-videos-per-exercise", type=int, default=6, help="Cap clips processed per exercise")
    parser.add_argument("--min-match-score", type=float, default=0.55, help="Fuzzy name matching threshold")
    parser.add_argument("--height-cm", type=float, default=175.0, help="Default subject height for pixel-to-cm calibration")
    parser.add_argument("--backend", default="mediapipe", choices=["mediapipe", "rtmlib"], help="Pose estimation backend")
    parser.add_argument("--device", default="auto", choices=["auto", "cuda", "cpu"], help="Compute device for rtmlib GPU/CPU inference")
    parser.add_argument("--rtmlib-mode", default="balanced", choices=["lightweight", "balanced", "performance"], help="rtmlib Wholebody model size")
    parser.add_argument("--resume", action="store_true", help="Skip exercises already saved in out-dir standards DB/JSON and reuse clip cache")
    parser.add_argument("--retry-skipped", action="store_true", help="Re-attempt exercises previously recorded as skipped in checkpoints/progress.json")
    parser.add_argument("--no-clip-cache", action="store_true", help="Ignore cached per-clip extraction results and re-extract clips")
    parser.add_argument("--save-every", type=int, default=1, help="Checkpoint standards to disk every N trained exercises (default: 1)")
    parser.add_argument("--keep-videos", action="store_true", help="Keep downloaded remote videos instead of deleting after extraction")
    parser.add_argument("--list-top200", action="store_true", help="Write top200_catalog.json and exit")
    parser.add_argument("--discover-only", action="store_true", help="Build dataset_manifest.json without running pose extraction")
    parser.add_argument("--cross-ref-free-db", action="store_true", help="Fetch free-exercise-db metadata alignment")
    parser.add_argument("--synthetic-demo", action="store_true", help="Run offline synthetic calibration demo on 5 core lifts")
    parser.add_argument("--android-assets-dir", type=Path, default=None, help="Optional directory to sync Android template JSONs + index.json (e.g. android/app/src/main/assets/templates)")
    args = parser.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    if args.list_top200:
        cat_path = out_dir / "top200_catalog.json"
        cat_path.write_text(json.dumps(export_top200_catalog(), indent=2, allow_nan=False), encoding="utf-8")
        _log(f"Wrote Top 200 exercise catalog -> {cat_path}")
        return

    if args.synthetic_demo:
        report = run_synthetic_demo(out_dir)
        if args.android_assets_dir:
            synced = StandardStore(out_dir).sync_android_assets(args.android_assets_dir)
            _log(f"Synced {synced} Android template(s) -> {args.android_assets_dir}")
        _log(json.dumps({k: report[k] for k in ("trained_count", "total_top200", "coverage_pct", "avg_quality_score")}, indent=2))
        return

    target_ids: Optional[set[str]] = None
    if args.exercises:
        target_ids = set()
        for raw in args.exercises.split(","):
            raw = raw.strip()
            if not raw:
                continue
            if raw in BY_ID:
                target_ids.add(raw)
            else:
                spec, _ = match_exercise_name(raw, min_score=0.55)
                if spec is not None:
                    target_ids.add(spec.id)
                else:
                    _log(f"Warning: could not map exercise filter '{raw}'")

    sources = [s.strip().lower() for s in args.sources.split(",") if s.strip()]
    if args.manifest and args.manifest.exists():
        manifest = DatasetManifest.load(args.manifest)
        _log(f"Loaded manifest: {len(manifest.candidates)} candidates from {args.manifest}")
    else:
        manifest = discover_candidates(
            sources=sources,
            local_dirs=args.local_dir,
            target_ids=target_ids,
            min_match_score=args.min_match_score,
            include_free_ex_db=args.cross_ref_free_db,
            out_dir=out_dir,
            qevd_dirs=args.qevd_dir,
            mmfit_dirs=args.mmfit_dir,
            fitness_aqa_dirs=args.fitness_aqa_dir,
            exclude_error_clips=not args.include_error_clips,
        )

    if args.discover_only:
        return

    store = StandardStore(out_dir)
    checkpoint = CheckpointStore(out_dir)
    grouped = manifest.grouped_by_exercise()
    if target_ids is not None:
        grouped = {k: v for k, v in grouped.items() if k in target_ids}
    ordered_ids = sorted(grouped.keys(), key=lambda eid: BY_ID[eid].rank)

    report = run_training_loop(
        store=store,
        checkpoint=checkpoint,
        grouped=grouped,
        ordered_ids=ordered_ids,
        sources=sources,
        max_videos_per_exercise=args.max_videos_per_exercise,
        height_cm=args.height_cm,
        backend=args.backend,
        device=args.device,
        rtmlib_mode=args.rtmlib_mode,
        save_every=args.save_every,
        keep_videos=args.keep_videos,
        resume=args.resume,
        retry_skipped=args.retry_skipped,
        no_clip_cache=args.no_clip_cache,
        limit=args.limit,
    )
    _log(f"DONE: coverage={report['trained_count']}/200 ({report['coverage_pct']}%)")
    _log(f"Outputs: {store.json_path} | {store.db_path} | {store.android_dir} | {checkpoint.progress_path}")
    if args.android_assets_dir:
        synced = store.sync_android_assets(args.android_assets_dir)
        _log(f"Synced {synced} Android template(s) -> {args.android_assets_dir}")


if __name__ == "__main__":
    main()
