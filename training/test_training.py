"""Unit & integration tests for the training/ package (runs with stdlib + numpy only)."""
from __future__ import annotations

import ast
import json
from pathlib import Path
import sqlite3
import sys
import tempfile
import types
import unittest
from unittest.mock import MagicMock, patch
import numpy as np

from training.checkpoint import CheckpointStore
from training.compare import compare_track_to_standard
from training.datasets import (
    FitnessAqaIngester,
    LocalDatasetIngester,
    MmFitIngester,
    QevdIngester,
    VideoCandidate,
)
from training.pose_extract import (
    OPENPOSE18_TO_COCO17,
    build_track_from_photo_pair,
    clear_model_cache,
    detect_compute_device,
    get_rtmlib_model,
    save_pose_track_json,
)
from training.run_training import _make_synthetic_track, process_candidate, run_training_loop
from training.store import StandardStore, load_standard_from_path
from training.top200_exercises import BY_ID, TOP_200_EXERCISES, match_exercise_name
from training.trainer import (
    CURVE_LEN,
    FEATURE_NAMES,
    ClipExtractionResult,
    extract_clip_reps,
    train_exercise_standard,
)


BUILTIN_48_IDS = [
    "bb_back_squat", "bb_front_squat", "goblet_squat", "leg_press", "hack_squat",
    "leg_extension", "db_lunge", "bulgarian_split_squat", "bb_deadlift", "bb_rdl",
    "db_rdl", "bb_hip_thrust", "lying_leg_curl", "seated_leg_curl", "standing_calf_raise",
    "seated_calf_raise", "tibialis_raise", "adductor_machine", "bb_bench_press", "bb_incline_bench",
    "db_bench_press", "db_incline_press", "cable_chest_fly", "machine_chest_press", "push_up",
    "weighted_dip", "bb_ohp", "db_ohp", "db_lateral_raise", "cable_lateral_raise",
    "tricep_pushdown", "overhead_tricep_ext", "ez_skullcrusher", "pull_up", "lat_pulldown",
    "bb_row", "db_single_row", "seated_cable_row", "chest_supported_row", "face_pull",
    "rear_delt_fly", "bb_shrug", "db_bicep_curl", "bb_curl", "hammer_curl",
    "wrist_curl", "hanging_leg_raise", "cable_crunch",
]

ANDROID_REQUIRED_KEYS = {
    "id", "name", "camera_view", "primary_joint", "start",
    "min_range_cm", "min_gap_s", "avg_lift_s", "avg_lower_s",
    "tolerance_deg", "ref_rep_count", "turning_point_idx",
    "feature_names", "feature_weights", "required_joints", "canonical_curve",
}


class TestTop200Catalog(unittest.TestCase):
    def test_exact_count_and_uniqueness(self) -> None:
        self.assertEqual(len(TOP_200_EXERCISES), 200)
        ids = [e.id for e in TOP_200_EXERCISES]
        self.assertEqual(len(set(ids)), 200)
        ranks = [e.rank for e in TOP_200_EXERCISES]
        self.assertEqual(ranks, list(range(1, 201)))

    def test_all_builtin_48_ids_present(self) -> None:
        for bid in BUILTIN_48_IDS:
            self.assertIn(bid, BY_ID, f"Missing GymCoach built-in ID: {bid}")
            self.assertLessEqual(BY_ID[bid].rank, 48)

    def test_valid_views_and_starts(self) -> None:
        for e in TOP_200_EXERCISES:
            self.assertIn(e.expected_view, ("side", "front"))
            self.assertIn(e.expected_start, ("bottom", "top"))
            self.assertTrue(len(e.name) > 0)
            self.assertTrue(len(e.aliases) >= 1)


class TestExerciseMatching(unittest.TestCase):
    def test_dataset_name_matching(self) -> None:
        cases = [
            ("barbell biceps curl", "bb_curl"),
            ("Bench Press", "bb_bench_press"),
            ("romanian deadlift", "bb_rdl"),
            ("Bulgarian Split Squats", "bulgarian_split_squat"),
            ("tricep pushdown", "tricep_pushdown"),
            ("db ohp", "db_ohp"),
            ("pushups", "push_up"),
            ("pull-up", "pull_up"),
            ("lat pulldown", "lat_pulldown"),
            ("bb_back_squat", "bb_back_squat"),
        ]
        for raw, expected_id in cases:
            spec, score = match_exercise_name(raw)
            self.assertIsNotNone(spec, f"Failed to match '{raw}'")
            self.assertEqual(spec.id, expected_id, f"'{raw}' matched {spec.id} (expected {expected_id}, score={score})")
            self.assertGreaterEqual(score, 0.55)


class TestTrainingAndComparison(unittest.TestCase):
    def test_multi_clip_training_and_outlier_rejection(self) -> None:
        spec = BY_ID["bb_back_squat"]
        c1 = extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=2.8, rng_seed=1), spec, source="test")
        c2 = extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.1, rng_seed=2), spec, source="test")
        # Inject 1 badly corrupted outlier rep curve (shallow + extreme torso lean)
        outlier_curve = c1.rep_curves[0].copy()
        outlier_curve[:, 3] = 165.0  # barely bent knee
        outlier_curve[:, 4] = 75.0   # extreme lean
        c_bad = extract_clip_reps(_make_synthetic_track("squat", n_reps=2, rep_s=3.0, rng_seed=3), spec, source="test")
        c_bad.rep_curves = np.concatenate([c_bad.rep_curves, outlier_curve[None, :, :]], axis=0)
        c_bad.lift_times_s.append(1.5)
        c_bad.lower_times_s.append(1.5)
        c_bad.rep_times_s.append(3.0)
        c_bad.turning_point_idxs.append(25.0)

        self.assertTrue(c1.accepted)
        self.assertTrue(c2.accepted)
        self.assertTrue(c_bad.accepted)

        std = train_exercise_standard(spec, [c1, c2, c_bad])
        self.assertGreaterEqual(std.outliers_removed, 1)
        self.assertEqual(len(std.canonical_curve), CURVE_LEN)
        self.assertEqual(len(std.canonical_curve[0]), len(FEATURE_NAMES))
        self.assertAlmostEqual(sum(std.feature_weights), 1.0, places=3)
        self.assertGreaterEqual(std.tolerance_deg, 8.0)
        self.assertLessEqual(std.tolerance_deg, 22.0)
        self.assertGreaterEqual(std.turning_point_idx, 5)
        self.assertLessEqual(std.turning_point_idx, CURVE_LEN - 6)
        self.assertIn("knee_deg", std.joint_stats)
        self.assertGreater(std.joint_stats["knee_deg"]["rom_deg"], 40.0)

    def test_storage_roundtrip_and_android_schema(self) -> None:
        spec_sq = BY_ID["bb_back_squat"]
        spec_cu = BY_ID["db_bicep_curl"]
        sq_std = train_exercise_standard(
            spec_sq,
            [extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=10), spec_sq, source="s1")],
        )
        cu_std = train_exercise_standard(
            spec_cu,
            [extract_clip_reps(_make_synthetic_track("curl", n_reps=3, rng_seed=20), spec_cu, source="s2")],
        )

        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp))
            report = store.save_all([sq_std, cu_std], sources=["test"], videos_processed=2)
            self.assertEqual(report["trained_count"], 2)
            self.assertEqual(report["total_top200"], 200)
            self.assertTrue(store.json_path.exists())
            self.assertTrue(store.db_path.exists())

            # Verify strict JSON (no NaN/Inf)
            raw_json = store.json_path.read_text(encoding="utf-8")
            self.assertNotIn("NaN", raw_json)
            self.assertNotIn("Infinity", raw_json)
            parsed = json.loads(raw_json)
            self.assertEqual(len(parsed["exercises"]), 2)

            # Verify Android ReferenceTemplate.fromJson() contract
            tpl_path = store.android_dir / "bb_back_squat.json"
            self.assertTrue(tpl_path.exists())
            tpl = json.loads(tpl_path.read_text(encoding="utf-8"))
            self.assertTrue(ANDROID_REQUIRED_KEYS.issubset(set(tpl.keys())))
            self.assertEqual(len(tpl["canonical_curve"]), 50)
            self.assertEqual(len(tpl["canonical_curve"][0]), 5)

            # Query SQLite by ID and fuzzy alias
            got_id = store.get_standard("bb_back_squat")
            got_alias = store.get_standard("bicep curl")
            self.assertIsNotNone(got_id)
            self.assertIsNotNone(got_alias)
            self.assertEqual(got_alias.id, "db_bicep_curl")

            # Verify load_standard_from_path works on sqlite and json
            self.assertEqual(load_standard_from_path(store.db_path, "squat").id, "bb_back_squat")
            self.assertEqual(load_standard_from_path(store.json_path, "db_bicep_curl").id, "db_bicep_curl")

            # Verify joint_standards rows populated
            conn = sqlite3.connect(str(store.db_path))
            try:
                cnt = conn.execute("SELECT COUNT(*) FROM joint_standards WHERE exercise_id='bb_back_squat'").fetchone()[0]
                self.assertEqual(cnt, 5)
            finally:
                conn.close()

    def test_compare_good_vs_flawed_squat(self) -> None:
        spec = BY_ID["bb_back_squat"]
        ref_clips = [
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=2.8, rng_seed=101), spec, source="ref"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.0, rng_seed=102), spec, source="ref"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.2, rng_seed=103), spec, source="ref"),
        ]
        std = train_exercise_standard(spec, ref_clips)

        good_track = _make_synthetic_track("squat", n_reps=3, rep_s=2.9, depth_scale=1.0, lean_bias_deg=0.0, rng_seed=201)
        bad_track = _make_synthetic_track("squat", n_reps=3, rep_s=2.9, depth_scale=0.52, lean_bias_deg=26.0, rng_seed=202)

        good_res = compare_track_to_standard(good_track, std)
        bad_res = compare_track_to_standard(bad_track, std)

        self.assertGreaterEqual(good_res["set"]["score"], 85)
        self.assertLess(bad_res["set"]["score"], good_res["set"]["score"] - 15)
        self.assertIsNotNone(bad_res["set"]["fix_first"])
        any_outside = any(kd["outside_tolerance"] for r in bad_res["reps"] for kd in r["key_diffs"])
        self.assertTrue(any_outside)
        fix_text = bad_res["set"]["fix_first"]
        self.assertTrue("knee_deg" in fix_text or "trunk_lean_deg" in fix_text or "hip_deg" in fix_text)

    def test_other_core_movements(self) -> None:
        for eid, kind in [("db_bicep_curl", "curl"), ("bb_ohp", "ohp"), ("push_up", "pushup"), ("bb_rdl", "rdl")]:
            spec = BY_ID[eid]
            tr = _make_synthetic_track(kind, n_reps=3, rep_s=2.8, rng_seed=77)
            res = extract_clip_reps(tr, spec, source="synth")
            self.assertTrue(res.accepted, f"{eid} failed: {res.reason}")
            std = train_exercise_standard(spec, [res])
            self.assertGreaterEqual(std.ref_rep_count, 2)

    def test_local_ingester_and_temp_cleanup(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "dataset"
            ex_dir = root / "barbell squat"
            ex_dir.mkdir(parents=True)
            pose_file = ex_dir / "clip01.json"
            save_pose_track_json(_make_synthetic_track("squat", n_reps=3, rng_seed=55), pose_file)

            cands, _ = LocalDatasetIngester([root]).scan()
            self.assertEqual(len(cands), 1)
            self.assertEqual(cands[0].exercise_id, "bb_back_squat")
            self.assertEqual(cands[0].metadata["file_kind"], "pose")

            # Verify remote video temp file is deleted after extraction when keep_videos=False
            temp_dir = Path(tmp) / "downloads"
            temp_dir.mkdir()
            fake_dl = temp_dir / "fake_remote.mp4"
            fake_dl.write_bytes(b"fake video bytes")

            remote_cand = VideoCandidate(
                exercise_id="bb_back_squat",
                source="wger",
                source_name="barbell squat",
                url_or_path="https://example.invalid/squat.mp4",
                is_local=False,
                license="CC-BY-4.0",
            )
            fake_track = _make_synthetic_track("squat", n_reps=3, rng_seed=88)
            with patch("training.run_training.download_to_temp", return_value=fake_dl), \
                 patch("training.run_training.extract_pose_from_video", return_value=fake_track):
                res = process_candidate(remote_cand, keep_videos=False, temp_dir=temp_dir, height_cm=175.0, backend="mediapipe")
            self.assertTrue(res.accepted)
            self.assertFalse(fake_dl.exists(), "Temporary downloaded video should be deleted after extraction")


class TestColabGpuSupport(unittest.TestCase):
    def tearDown(self) -> None:
        clear_model_cache()

    def test_detect_compute_device(self) -> None:
        self.assertEqual(detect_compute_device("cuda"), "cuda")
        self.assertEqual(detect_compute_device("cpu"), "cpu")

        fake_cuda_ort = types.SimpleNamespace(
            get_available_providers=lambda: ["CUDAExecutionProvider", "CPUExecutionProvider"]
        )
        with patch.dict(sys.modules, {"onnxruntime": fake_cuda_ort}):
            self.assertEqual(detect_compute_device("auto"), "cuda")

        fake_cpu_ort = types.SimpleNamespace(
            get_available_providers=lambda: ["CPUExecutionProvider"]
        )
        with patch.dict(sys.modules, {"onnxruntime": fake_cpu_ort}):
            self.assertEqual(detect_compute_device("auto"), "cpu")

    def test_rtmlib_model_cached_on_gpu(self) -> None:
        clear_model_cache()
        mock_cls = MagicMock(return_value=object())
        fake_rtmlib = types.SimpleNamespace(Wholebody=mock_cls)
        with patch.dict(sys.modules, {"rtmlib": fake_rtmlib}):
            m1 = get_rtmlib_model(mode="balanced", device="cuda")
            m2 = get_rtmlib_model(mode="balanced", device="cuda")
        self.assertIs(m1, m2)
        self.assertEqual(mock_cls.call_count, 1)
        mock_cls.assert_called_once_with(
            to_openpose=False, mode="balanced", backend="onnxruntime", device="cuda"
        )

    def test_resume_and_merge_preserves_existing_standards(self) -> None:
        spec_sq = BY_ID["bb_back_squat"]
        spec_cu = BY_ID["db_bicep_curl"]
        sq_std = train_exercise_standard(
            spec_sq,
            [extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=11), spec_sq, source="s1")],
        )
        cu_std = train_exercise_standard(
            spec_cu,
            [extract_clip_reps(_make_synthetic_track("curl", n_reps=3, rng_seed=22), spec_cu, source="s2")],
        )
        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp))
            store.save_all([sq_std], sources=["s1"], videos_processed=1, merge_existing=True)
            already_done = {s.id for s in store.list_standards()}
            self.assertEqual(already_done, {"bb_back_squat"})
            # Second incremental checkpoint merges without losing bb_back_squat
            report = store.save_all([cu_std], sources=["s2"], videos_processed=1, merge_existing=True)
            self.assertEqual(report["trained_count"], 2)
            self.assertIsNotNone(store.get_standard("bb_back_squat"))
            self.assertIsNotNone(store.get_standard("db_bicep_curl"))

    def test_colab_notebook_is_valid_gpu_nb_and_python(self) -> None:
        nb_path = Path(__file__).parent / "colab_train_top200.ipynb"
        self.assertTrue(nb_path.exists())
        nb = json.loads(nb_path.read_text(encoding="utf-8"))
        self.assertEqual(nb.get("nbformat"), 4)
        self.assertEqual(nb.get("metadata", {}).get("accelerator"), "GPU")
        code_cells = [c for c in nb["cells"] if c["cell_type"] == "code"]
        self.assertGreaterEqual(len(code_cells), 5)
        for i, cell in enumerate(code_cells):
            src = "".join(cell["source"])
            ast.parse(src, filename=f"colab_cell_{i + 1}")

    def test_photo_pair_source_of_truth_and_tier_priority(self) -> None:
        import csv
        spec = BY_ID["bb_back_squat"]
        full_track = _make_synthetic_track("squat", n_reps=1, rep_s=3.0, noise_px=0.0, rng_seed=42)
        # frame 9 = standing start, frame 54 = bottom peak
        start_idx = 9
        peak_idx = 54
        interp_track = build_track_from_photo_pair(
            full_track.xy[start_idx],
            full_track.conf[start_idx],
            full_track.xy[peak_idx],
            full_track.conf[peak_idx],
            full_track.width,
            full_track.height,
            start_world=full_track.world_xyz[start_idx],
            peak_world=full_track.world_xyz[peak_idx],
            n_reps=3,
            fps=30.0,
            rep_s=3.0,
        )
        photo_res = extract_clip_reps(
            interp_track,
            spec,
            source="free_exercise_db_photos",
            license_label="The Unlicense (public domain)",
        )
        self.assertTrue(photo_res.accepted, f"Photo pair failed: {photo_res.reason}")
        bronze_std = train_exercise_standard(spec, [photo_res])
        self.assertEqual(bronze_std.truth_tier, "bronze_photo_pair")
        self.assertLessEqual(bronze_std.quality_score, 65.0)
        self.assertEqual(bronze_std.tolerance_deg, 16.0)
        self.assertGreater(bronze_std.joint_stats["knee_deg"]["rom_deg"], 40.0)

        # Real multi-video run yields gold_multi_video
        v1 = extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=1), spec, source="wger")
        v2 = extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=2), spec, source="local")
        gold_std = train_exercise_standard(spec, [v1, v2])
        self.assertEqual(gold_std.truth_tier, "gold_multi_video")
        self.assertGreater(gold_std.quality_score, bronze_std.quality_score)

        # Verify source_of_truth.json, source_of_truth.csv, and SQLite table
        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp))
            report = store.save_all([gold_std], sources=["wger", "local"], videos_processed=2, merge_existing=False)
            self.assertEqual(report["by_truth_tier"].get("gold_multi_video"), 1)
            self.assertTrue(store.sot_json_path.exists())
            self.assertTrue(store.sot_csv_path.exists())
            sot_json = json.loads(store.sot_json_path.read_text(encoding="utf-8"))
            self.assertEqual(sot_json["trained_count"], 1)
            self.assertEqual(sot_json["exercises"][0]["truth_tier"], "gold_multi_video")
            with open(store.sot_csv_path, encoding="utf-8") as fh:
                csv_rows = list(csv.DictReader(fh))
            self.assertEqual(len(csv_rows), 1)
            self.assertEqual(csv_rows[0]["id"], "bb_back_squat")
            conn = sqlite3.connect(str(store.db_path))
            try:
                cnt = conn.execute("SELECT COUNT(*) FROM source_of_truth").fetchone()[0]
                self.assertEqual(cnt, 1)
            finally:
                conn.close()


class TestMultiDatasetIngesters(unittest.TestCase):
    def test_mmfit_ingester_and_pose_segment_training(self) -> None:
        sq = _make_synthetic_track("squat", n_reps=3, rep_s=3.0, noise_px=0.8, rng_seed=77)
        n_frames = sq.n_frames
        # Build OpenPose-18 array in official MM-Fit channels-first layout (3, N, 18)
        op18 = np.zeros((3, n_frames, 18), dtype=float)
        for coco_idx, op_idx in enumerate(OPENPOSE18_TO_COCO17):
            op18[0, :, op_idx] = sq.xy[:, coco_idx, 0]
            op18[1, :, op_idx] = sq.xy[:, coco_idx, 1]
            op18[2, :, op_idx] = sq.conf[:, coco_idx]
        # Fill neck (op_idx=1) as midpoint of shoulders
        op18[0, :, 1] = 0.5 * (op18[0, :, 2] + op18[0, :, 5])
        op18[1, :, 1] = 0.5 * (op18[1, :, 2] + op18[1, :, 5])
        op18[2, :, 1] = 0.95

        with tempfile.TemporaryDirectory() as tmp:
            w_dir = Path(tmp) / "w00"
            w_dir.mkdir()
            np.save(str(w_dir / "w00_pose_2d.npy"), op18)
            csv_text = f"0,{n_frames},3,squats\n"
            (w_dir / "w00_labels.csv").write_text(csv_text, encoding="utf-8")

            cands, unm = MmFitIngester([Path(tmp)]).scan()
            self.assertEqual(len(cands), 1, f"unmatched={unm}")
            self.assertEqual(cands[0].exercise_id, "bb_back_squat")
            self.assertEqual(cands[0].source, "mmfit")
            self.assertEqual(cands[0].metadata["file_kind"], "mmfit_pose_segment")

            res = process_candidate(
                cands[0], keep_videos=False, temp_dir=Path(tmp),
                height_cm=175.0, backend="mediapipe",
            )
            self.assertTrue(res.accepted, f"MM-Fit segment rejected: {res.reason}")
            std = train_exercise_standard(BY_ID["bb_back_squat"], [res])
            self.assertEqual(std.sources, ["mmfit"])
            self.assertGreater(std.joint_stats["knee_deg"]["rom_deg"], 40.0)

    def test_qevd_ingester_filters_mistakes_and_slices_segments(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "qevd"
            root.mkdir()
            vid = root / "session_001.mp4"
            vid.write_bytes(b"fake")
            annot = {
                "session_id": "session_001",
                "video_file": "session_001.mp4",
                "video_metadata": {"fps": 30},
                "temporal_annotations": [
                    {
                        "event_type": "exercise_segment",
                        "exercise_name": "squats",
                        "frame_start": 0,
                        "frame_end": 200,
                    },
                    {
                        "event_type": "exercise_segment",
                        "exercise_name": "push ups",
                        "frame_start": 300,
                        "frame_end": 500,
                    },
                    {
                        "event_type": "form_correction",
                        "frame_start": 350,
                        "frame_end": 390,
                        "feedback_text": "Keep your hips level",
                    },
                ],
            }
            (root / "session_001.json").write_text(json.dumps(annot), encoding="utf-8")

            clean_cands, _ = QevdIngester([root], exclude_mistakes=True).scan()
            self.assertEqual(len(clean_cands), 1)
            self.assertEqual(clean_cands[0].exercise_id, "bb_back_squat")
            self.assertEqual(clean_cands[0].metadata["start_frame"], 0)
            self.assertEqual(clean_cands[0].metadata["end_frame"], 200)

            all_cands, _ = QevdIngester([root], exclude_mistakes=False).scan()
            self.assertEqual(len(all_cands), 2)

    def test_fitness_aqa_ingester_filters_errors(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "fitness_aqa"
            sq_dir = root / "Squat"
            sq_dir.mkdir(parents=True)
            (sq_dir / "clip_good.mp4").write_bytes(b"good")
            (sq_dir / "clip_bad.mp4").write_bytes(b"bad")
            (root / "error_annotations.json").write_text(
                json.dumps({"clip_good": 0, "clip_bad": ["knees_caving"]}),
                encoding="utf-8",
            )

            clean_cands, _ = FitnessAqaIngester([root], exclude_errors=True).scan()
            self.assertEqual(len(clean_cands), 1)
            self.assertEqual(clean_cands[0].exercise_id, "bb_back_squat")
            self.assertTrue(clean_cands[0].url_or_path.endswith("clip_good.mp4"))

            all_cands, _ = FitnessAqaIngester([root], exclude_errors=False).scan()
            self.assertEqual(len(all_cands), 2)

    def test_hierarchical_median_and_clip_outlier_rejection(self) -> None:
        spec = BY_ID["bb_back_squat"]
        # 3 clean clips (3 reps each) + 1 large shifted clip (12 reps) that would skew a pooled mean/median
        clean_clips = [
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=2.8, lean_bias_deg=0.0, rng_seed=11), spec, source="clean"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.0, lean_bias_deg=0.0, rng_seed=12), spec, source="clean"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.1, lean_bias_deg=0.0, rng_seed=13), spec, source="clean"),
        ]
        rogue_clip = extract_clip_reps(
            _make_synthetic_track("squat", n_reps=12, rep_s=2.9, depth_scale=0.55, lean_bias_deg=35.0, rng_seed=99),
            spec,
            source="rogue",
        )
        baseline = train_exercise_standard(spec, clean_clips)
        combined = train_exercise_standard(spec, clean_clips + [rogue_clip])

        self.assertGreaterEqual(combined.clip_outliers_removed, 1)
        self.assertEqual(combined.ref_clip_count, 3)
        self.assertIsNotNone(combined.canonical_within_std)
        self.assertEqual(len(combined.canonical_within_std), CURVE_LEN)
        # Canonical turning-point knee angle should match the 3 clean clips, not the 12-rep shifted clip
        base_knee = baseline.joint_stats["knee_deg"]["turning_point_deg"]
        comb_knee = combined.joint_stats["knee_deg"]["turning_point_deg"]
        self.assertAlmostEqual(comb_knee, base_knee, delta=3.0)
        self.assertIn("within_std_deg", combined.joint_stats["knee_deg"])

    def test_android_template_includes_stats_and_asset_sync(self) -> None:
        spec = BY_ID["bb_back_squat"]
        clips = [
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=2.8, rng_seed=31), spec, source="s1"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.1, rng_seed=32), spec, source="s2"),
        ]
        std = train_exercise_standard(spec, clips)
        tpl = std.to_android_template_dict()
        self.assertTrue(ANDROID_REQUIRED_KEYS.issubset(set(tpl.keys())))
        for k in ("truth_tier", "quality_score", "ref_clip_count", "canonical_std", "canonical_within_std", "canonical_p10", "canonical_p90", "tempo_stats", "joint_stats"):
            self.assertIn(k, tpl)
        self.assertEqual(tpl["ref_clip_count"], 2)

        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp) / "out")
            store.save_all([std], sources=["s1", "s2"], videos_processed=2)
            assets_dir = Path(tmp) / "android_assets"
            count = store.sync_android_assets(assets_dir)
            self.assertEqual(count, 1)
            self.assertTrue((assets_dir / "bb_back_squat.json").exists())
            idx_path = assets_dir / "index.json"
            self.assertTrue(idx_path.exists())
            idx = json.loads(idx_path.read_text(encoding="utf-8"))
            self.assertEqual(idx["count"], 1)
            self.assertEqual(idx["templates"][0]["id"], "bb_back_squat")
            self.assertEqual(idx["templates"][0]["ref_clip_count"], 2)

    def test_compare_emits_set_medians_z_scores_and_rms_z(self) -> None:
        spec = BY_ID["bb_back_squat"]
        ref_clips = [
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=2.8, rng_seed=121), spec, source="ref1"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.0, rng_seed=122), spec, source="ref2"),
            extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rep_s=3.2, rng_seed=123), spec, source="ref3"),
        ]
        std = train_exercise_standard(spec, ref_clips)
        good_res = compare_track_to_standard(_make_synthetic_track("squat", n_reps=3, rep_s=2.9, rng_seed=221), std)
        bad_res = compare_track_to_standard(
            _make_synthetic_track("squat", n_reps=3, rep_s=2.9, depth_scale=0.52, lean_bias_deg=26.0, rng_seed=222),
            std,
        )

        self.assertIn("trait_comparisons", good_res)
        self.assertGreater(len(good_res["trait_comparisons"]), 0)
        good_rms = good_res["set"]["rms_z_score"]
        bad_rms = bad_res["set"]["rms_z_score"]
        self.assertIsNotNone(good_rms)
        self.assertIsNotNone(bad_rms)
        self.assertLess(good_rms, 1.5)
        self.assertGreater(bad_rms, good_rms + 1.0)
        self.assertIsNotNone(bad_res["set"]["fix_first"])
        self.assertIn("median", bad_res["set"]["fix_first"])
        self.assertIn("z=", bad_res["set"]["fix_first"])
        self.assertEqual(good_res["set"]["ref_clip_count"], 3)
        self.assertEqual(good_res["set"]["ref_truth_tier"], "gold_multi_video")

    def test_per_clip_checkpoint_resume_after_mid_exercise_disconnect(self) -> None:
        spec = BY_ID["bb_back_squat"]
        cands = [
            VideoCandidate(
                exercise_id="bb_back_squat",
                source="local",
                source_name="squat_1",
                url_or_path="/tmp/vm1_cache/squat_1.mp4",
                is_local=True,
                license="CC-BY-4.0",
                match_score=1.0,
            ),
            VideoCandidate(
                exercise_id="bb_back_squat",
                source="local",
                source_name="squat_2",
                url_or_path="/tmp/vm1_cache/squat_2.mp4",
                is_local=True,
                license="CC-BY-4.0",
                match_score=0.95,
            ),
            VideoCandidate(
                exercise_id="bb_back_squat",
                source="local",
                source_name="squat_3",
                url_or_path="/tmp/vm1_cache/squat_3.mp4",
                is_local=True,
                license="CC-BY-4.0",
                match_score=0.90,
            ),
        ]
        # Different VM path for the exact same local filenames must still hit cache
        cands_vm2 = [
            VideoCandidate(
                exercise_id=c.exercise_id,
                source=c.source,
                source_name=c.source_name,
                url_or_path=f"/root/new_kaggle_cache/{Path(c.url_or_path).name}",
                is_local=True,
                license=c.license,
                match_score=c.match_score,
            )
            for c in cands
        ]
        calls_run1: list[str] = []

        def flaky_process(cand: VideoCandidate, **kw) -> ClipExtractionResult:
            calls_run1.append(cand.source_name)
            if cand.source_name == "squat_3":
                raise RuntimeError("simulated Colab disconnect")
            seed = 10 if cand.source_name == "squat_1" else 20
            return extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=seed), spec, source="local", source_name=cand.source_name)

        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp))
            ckpt = CheckpointStore(Path(tmp))
            with self.assertRaisesRegex(RuntimeError, "simulated Colab disconnect"):
                run_training_loop(
                    store=store,
                    checkpoint=ckpt,
                    grouped={"bb_back_squat": cands},
                    ordered_ids=["bb_back_squat"],
                    sources=["local"],
                    save_every=1,
                    resume=True,
                    process_fn=flaky_process,
                )
            self.assertEqual(calls_run1, ["squat_1", "squat_2", "squat_3"])
            # First 2 clips must already be persisted even though clip 3 crashed
            cached = ckpt.load_clip_cache("bb_back_squat")
            self.assertEqual(len(cached), 2)
            self.assertIsNone(store.get_standard("bb_back_squat"))

            calls_run2: list[str] = []

            def healthy_process(cand: VideoCandidate, **kw) -> ClipExtractionResult:
                calls_run2.append(cand.source_name)
                return extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=30), spec, source="local", source_name=cand.source_name)

            report = run_training_loop(
                store=store,
                checkpoint=ckpt,
                grouped={"bb_back_squat": cands_vm2},
                ordered_ids=["bb_back_squat"],
                sources=["local"],
                save_every=1,
                resume=True,
                process_fn=healthy_process,
            )
            # Only squat_3 should be re-extracted; squat_1 and squat_2 came from clip cache
            self.assertEqual(calls_run2, ["squat_3"])
            self.assertEqual(report["trained_count"], 1)
            std = store.get_standard("bb_back_squat")
            self.assertIsNotNone(std)
            self.assertEqual(std.ref_clip_count, 3)
            progress = ckpt.load_progress()
            self.assertEqual(progress["status"], "completed")
            self.assertEqual(progress["trained_count"], 1)

    def test_resume_skips_previously_failed_exercise_unless_retry_skipped(self) -> None:
        cands = [
            VideoCandidate(
                exercise_id="bb_back_squat",
                source="wger",
                source_name="bad_1",
                url_or_path="https://example.invalid/bad1.mp4",
                is_local=False,
                license="CC-BY-4.0",
            ),
            VideoCandidate(
                exercise_id="bb_back_squat",
                source="wger",
                source_name="bad_2",
                url_or_path="https://example.invalid/bad2.mp4",
                is_local=False,
                license="CC-BY-4.0",
            ),
        ]
        call_count = 0

        def failing_process(cand: VideoCandidate, **kw) -> ClipExtractionResult:
            nonlocal call_count
            call_count += 1
            return ClipExtractionResult(
                exercise_id="bb_back_squat",
                accepted=False,
                reason="no_complete_reps_detected",
                source=cand.source,
                license=cand.license,
                source_name=cand.source_name,
            )

        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp))
            ckpt = CheckpointStore(Path(tmp))
            run_training_loop(
                store=store,
                checkpoint=ckpt,
                grouped={"bb_back_squat": cands},
                ordered_ids=["bb_back_squat"],
                sources=["wger"],
                resume=True,
                process_fn=failing_process,
            )
            self.assertEqual(call_count, 2)
            self.assertIn("bb_back_squat", ckpt.get_skipped())
            self.assertTrue(ckpt.rejected_path.exists())
            rejs = json.loads(ckpt.rejected_path.read_text(encoding="utf-8"))
            self.assertEqual(len(rejs), 2)

            # Second run with resume=True skips it without calling process_fn
            run_training_loop(
                store=store,
                checkpoint=ckpt,
                grouped={"bb_back_squat": cands},
                ordered_ids=["bb_back_squat"],
                sources=["wger"],
                resume=True,
                retry_skipped=False,
                no_clip_cache=True,
                process_fn=failing_process,
            )
            self.assertEqual(call_count, 2)

            # Third run with retry_skipped=True retries the exercise
            run_training_loop(
                store=store,
                checkpoint=ckpt,
                grouped={"bb_back_squat": cands},
                ordered_ids=["bb_back_squat"],
                sources=["wger"],
                resume=True,
                retry_skipped=True,
                no_clip_cache=True,
                process_fn=failing_process,
            )
            self.assertEqual(call_count, 4)

    def test_store_recovers_from_corrupted_json_using_sqlite(self) -> None:
        spec_sq = BY_ID["bb_back_squat"]
        spec_cu = BY_ID["db_bicep_curl"]
        sq_std = train_exercise_standard(
            spec_sq,
            [extract_clip_reps(_make_synthetic_track("squat", n_reps=3, rng_seed=11), spec_sq, source="s1")],
        )
        cu_std = train_exercise_standard(
            spec_cu,
            [extract_clip_reps(_make_synthetic_track("curl", n_reps=3, rng_seed=22), spec_cu, source="s2")],
        )
        with tempfile.TemporaryDirectory() as tmp:
            store = StandardStore(Path(tmp))
            store.save_all([sq_std], sources=["s1"], videos_processed=1, merge_existing=True)
            # Simulate truncated/corrupted JSON from abrupt runtime disconnect
            store.json_path.write_text("{corrupted truncated", encoding="utf-8")

            report = store.save_all([cu_std], sources=["s2"], videos_processed=1, merge_existing=True)
            self.assertEqual(report["trained_count"], 2)
            self.assertIsNotNone(store.get_standard("bb_back_squat"))
            self.assertIsNotNone(store.get_standard("db_bicep_curl"))
            repaired = json.loads(store.json_path.read_text(encoding="utf-8"))
            self.assertEqual(repaired["trained_count"], 2)


if __name__ == "__main__":
    unittest.main()
