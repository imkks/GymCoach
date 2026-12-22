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
import tempfile
from typing import Optional
import numpy as np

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
        print("Discovering videos from wger public REST API...")
        try:
            cands, unm = WgerVideoFetcher().fetch_candidates(
                target_ids=target_ids, min_match_score=min_match_score
            )
            all_candidates.extend(cands)
            all_unmatched.extend(unm)
            notes["wger_matched"] = len(cands)
            print(f"  wger: {len(cands)} matched, {len(unm)} unmatched")
        except Exception as exc:
            notes["wger_error"] = str(exc)
            print(f"  wger warning: {exc}")

    if "local" in sources and local_dirs:
        print(f"Scanning {len(local_dirs)} local dataset director{'y' if len(local_dirs)==1 else 'ies'}...")
        cands, unm = LocalDatasetIngester(local_dirs).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["local_matched"] = len(cands)
        print(f"  local: {len(cands)} matched, {len(unm)} unmatched")

    if qevd_dirs:
        print(f"Scanning QEVD director{'y' if len(qevd_dirs)==1 else 'ies'} (exclude_mistakes={exclude_error_clips})...")
        cands, unm = QevdIngester(qevd_dirs, exclude_mistakes=exclude_error_clips).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["qevd_matched"] = len(cands)
        print(f"  qevd: {len(cands)} matched, {len(unm)} unmatched")

    if mmfit_dirs:
        print(f"Scanning MM-Fit director{'y' if len(mmfit_dirs)==1 else 'ies'}...")
        cands, unm = MmFitIngester(mmfit_dirs).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["mmfit_matched"] = len(cands)
        print(f"  mmfit: {len(cands)} matched, {len(unm)} unmatched")

    if fitness_aqa_dirs:
        print(f"Scanning Fitness-AQA director{'y' if len(fitness_aqa_dirs)==1 else 'ies'} (exclude_errors={exclude_error_clips})...")
        cands, unm = FitnessAqaIngester(fitness_aqa_dirs, exclude_errors=exclude_error_clips).scan(
            target_ids=target_ids, min_match_score=min_match_score
        )
        all_candidates.extend(cands)
        all_unmatched.extend(unm)
        notes["fitness_aqa_matched"] = len(cands)
        print(f"  fitness_aqa: {len(cands)} matched, {len(unm)} unmatched")

    if "pexels" in sources:
        fetcher = PexelsVideoFetcher()
        if fetcher.enabled:
            covered = {c.exercise_id for c in all_candidates}
            targets = [e for e in TOP_200_EXERCISES if (target_ids is None or e.id in target_ids)]
            print("Querying Pexels API for missing exercises...")
            cands, unm = fetcher.fetch_candidates(exercises=targets, skip_ids=covered)
            all_candidates.extend(cands)
            all_unmatched.extend(unm)
            notes["pexels_matched"] = len(cands)
            print(f"  pexels: {len(cands)} matched")
        else:
            notes["pexels_skipped"] = "PEXELS_API_KEY not set"
            print("  pexels skipped: set PEXELS_API_KEY to enable")

    if "free_exercise_db_photos" in sources:
        print("Discovering real-human start/peak photo pairs from free-exercise-db...")
        try:
            cands, unm = FreeExerciseDbMetadataFetcher().fetch_photo_pair_candidates(
                target_ids=target_ids,
                min_match_score=max(0.55, min_match_score),
            )
            all_candidates.extend(cands)
            all_unmatched.extend(unm)
            notes["free_exercise_db_photos_matched"] = len(cands)
            print(f"  free-exercise-db photos: {len(cands)} matched")
        except Exception as exc:
            notes["free_exercise_db_photos_error"] = str(exc)
            print(f"  free-exercise-db photos warning: {exc}")

    if include_free_ex_db:
        print("Cross-referencing yuhonas/free-exercise-db metadata...")
        try:
            aligned = FreeExerciseDbMetadataFetcher().fetch_alignment()
            meta_path = out_dir / "free_exercise_db_alignment.json"
            meta_path.parent.mkdir(parents=True, exist_ok=True)
            meta_path.write_text(json.dumps(aligned, indent=2, allow_nan=False), encoding="utf-8")
            notes["free_exercise_db_aligned"] = len(aligned)
            print(f"  free-exercise-db aligned: {len(aligned)}/200 -> {meta_path}")
        except Exception as exc:
            notes["free_exercise_db_error"] = str(exc)
            print(f"  free-exercise-db warning: {exc}")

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
    print(f"Saved manifest ({len(valid)} candidates across {len({c.exercise_id for c in valid})} exercises) -> {manifest_path}")
    return manifest


def main() -> None:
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
    parser.add_argument("--resume", action="store_true", help="Skip exercises already saved in out-dir standards DB/JSON")
    parser.add_argument("--save-every", type=int, default=5, help="Checkpoint standards to disk every N trained exercises")
    parser.add_argument("--keep-videos", action="store_true", help="Keep downloaded remote videos instead of deleting after extraction")
    parser.add_argument("--list-top200", action="store_true", help="Write top200_catalog.json and exit")
    parser.add_argument("--discover-only", action="store_true", help="Build dataset_manifest.json without running pose extraction")
    parser.add_argument("--cross-ref-free-db", action="store_true", help="Fetch free-exercise-db metadata alignment")
    parser.add_argument("--synthetic-demo", action="store_true", help="Run offline synthetic calibration demo on 5 core lifts")
    args = parser.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    if args.list_top200:
        cat_path = out_dir / "top200_catalog.json"
        cat_path.write_text(json.dumps(export_top200_catalog(), indent=2, allow_nan=False), encoding="utf-8")
        print(f"Wrote Top 200 exercise catalog -> {cat_path}")
        return

    if args.synthetic_demo:
        report = run_synthetic_demo(out_dir)
        print(json.dumps({k: report[k] for k in ("trained_count", "total_top200", "coverage_pct", "avg_quality_score")}, indent=2))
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
                    print(f"Warning: could not map exercise filter '{raw}'")

    sources = [s.strip().lower() for s in args.sources.split(",") if s.strip()]
    if args.manifest and args.manifest.exists():
        manifest = DatasetManifest.load(args.manifest)
        print(f"Loaded manifest: {len(manifest.candidates)} candidates from {args.manifest}")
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

    started = _now_iso()
    store = StandardStore(out_dir)
    grouped = manifest.grouped_by_exercise()
    if target_ids is not None:
        grouped = {k: v for k, v in grouped.items() if k in target_ids}

    ordered_ids = sorted(grouped.keys(), key=lambda eid: BY_ID[eid].rank)
    if args.resume:
        already_done = {s.id for s in store.list_standards()}
        skipped = [eid for eid in ordered_ids if eid in already_done]
        if skipped:
            print(f"Resume mode: skipping {len(skipped)} already-trained exercise(s).")
            ordered_ids = [eid for eid in ordered_ids if eid not in already_done]
    if args.limit is not None:
        ordered_ids = ordered_ids[: args.limit]

    if not ordered_ids:
        print("No remaining matched exercise candidates to train. Pass --local-dir or omit --resume to re-train.")
        return

    trained: list[ExerciseStandard] = []
    pending_checkpoint: list[ExerciseStandard] = []
    rejection_log: list[dict] = []
    videos_processed = 0
    save_every = max(1, int(args.save_every))

    with tempfile.TemporaryDirectory(prefix="gymcoach_train_") as tmp_root:
        temp_dir = Path(tmp_root) if not args.keep_videos else (out_dir / "downloaded_videos")
        if args.keep_videos:
            temp_dir.mkdir(parents=True, exist_ok=True)

        for eid in ordered_ids:
            spec = BY_ID[eid]
            all_cands = grouped[eid]
            video_cands = sorted(
                [c for c in all_cands if c.metadata.get("file_kind") != "photo_pair"],
                key=lambda c: -c.match_score,
            )[: args.max_videos_per_exercise]
            photo_cands = sorted(
                [c for c in all_cands if c.metadata.get("file_kind") == "photo_pair"],
                key=lambda c: -c.match_score,
            )[:1]

            results: list[ClipExtractionResult] = []
            if video_cands:
                print(f"[#{spec.rank:03d} {spec.id}] Processing {len(video_cands)} real video clip(s)...")
                for cand in video_cands:
                    res = process_candidate(
                        cand,
                        keep_videos=args.keep_videos,
                        temp_dir=temp_dir,
                        height_cm=args.height_cm,
                        backend=args.backend,
                        device=args.device,
                        rtmlib_mode=args.rtmlib_mode,
                    )
                    videos_processed += 1
                    results.append(res)
                    if not res.accepted:
                        rejection_log.append({
                            "exercise_id": eid,
                            "source": cand.source,
                            "source_name": cand.source_name,
                            "reason": res.reason,
                        })
                        print(f"  rejected ({cand.source}): {res.reason}")
                    else:
                        print(f"  accepted ({cand.source}): {res.rep_curves.shape[0]} reps, view={res.camera_view}, joint={res.primary_joint}")

            # Only fall back to public-domain photo pairs when no accepted real videos exist
            if not any(r.accepted for r in results) and photo_cands:
                print(f"[#{spec.rank:03d} {spec.id}] Falling back to free-exercise-db start/peak photo pair...")
                for cand in photo_cands:
                    res = process_candidate(
                        cand,
                        keep_videos=args.keep_videos,
                        temp_dir=temp_dir,
                        height_cm=args.height_cm,
                        backend=args.backend,
                        device=args.device,
                        rtmlib_mode=args.rtmlib_mode,
                    )
                    videos_processed += 1
                    results.append(res)
                    if not res.accepted:
                        rejection_log.append({
                            "exercise_id": eid,
                            "source": cand.source,
                            "source_name": cand.source_name,
                            "reason": res.reason,
                        })
                        print(f"  rejected ({cand.source}): {res.reason}")
                    else:
                        print(f"  accepted ({cand.source}): {res.rep_curves.shape[0]} interp reps, view={res.camera_view}, joint={res.primary_joint}")

            if any(r.accepted for r in results):
                std = train_exercise_standard(spec, results)
                trained.append(std)
                pending_checkpoint.append(std)
                print(f"  -> TRAINED {spec.id} [{std.truth_tier}]: reps={std.ref_rep_count}, tol=±{std.tolerance_deg}°, quality={std.quality_score}")
                if len(pending_checkpoint) >= save_every:
                    ckpt_report = store.save_all(
                        pending_checkpoint,
                        sources=sources,
                        videos_processed=videos_processed,
                        started_at=started,
                        notes=f"Incremental checkpoint ({len(trained)} trained this run)",
                        merge_existing=True,
                    )
                    print(f"  [CHECKPOINT] Saved {ckpt_report['trained_count']}/200 exercises -> {store.db_path}")
                    pending_checkpoint.clear()
            else:
                print(f"  -> SKIPPED {spec.id}: no accepted clips")

    rej_path = out_dir / "rejected_clips.json"
    rej_path.write_text(json.dumps(rejection_log, indent=2, allow_nan=False), encoding="utf-8")

    report = store.save_all(
        pending_checkpoint if pending_checkpoint else trained,
        sources=sources,
        videos_processed=videos_processed,
        started_at=started,
        notes=f"Trained {len(trained)}/{len(ordered_ids)} matched exercises",
        merge_existing=True,
    )
    print(f"DONE: trained={len(trained)}, videos={videos_processed}, coverage={report['trained_count']}/200 ({report['coverage_pct']}%)")
    print(f"Outputs: {store.json_path} | {store.db_path} | {store.android_dir}")


if __name__ == "__main__":
    main()
