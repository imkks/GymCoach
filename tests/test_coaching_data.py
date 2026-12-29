import json
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from scripts.compare_coaching_data import SCHEMA, compare


class CoachingDataTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.folder = Path(directory.name)

    def sample(self, sample_id, count, actual, view="side", mode="rep_review"):
        data = {
            "schema": SCHEMA,
            "session": {
                "sample_id": sample_id, "frames": 2, "width": 400, "height": 600,
                "joints": [f"j{i}" for i in range(17)], "backend": "test",
                "labels": {"exercise": "squat", "view": view, "actual_reps": actual,
                           "feedback": "unrated", "notes": ""},
                "engine": {"analysis_type": mode, "camera_view": "side", "set": {"n_reps": count},
                           "reps": [{"rep": i + 1} for i in range(count)]},
            },
            "frames": [
                {"x_px": [40] * 17, "y_px": [50] * 17, "confidence": [0.8] * 17,
                 "valid": valid, "back_outline_pct": None} for valid in (True, False)
            ],
        }
        path = self.folder / f"{sample_id}-{count}.json"
        path.write_text(json.dumps(data), encoding="utf-8")
        return path

    def test_labels_duplicates_and_missing_tracking(self):
        over = self.sample("over", 1, 0)
        result = compare([over, over, self.sample("under", 4, 6), self.sample("missing", 8, None)])
        group = result["groups"][0]
        self.assertEqual(3, group["sets"])
        self.assertEqual(2, group["count_labels"])
        self.assertEqual(1.5, group["mean_absolute_error"])
        self.assertEqual(-0.5, group["mean_signed_error"])
        self.assertEqual(50, result["sets"][0]["pose_frame_pct"])

    def test_separate_views_and_modes(self):
        result = compare([self.sample("a", 5, 5), self.sample("b", 5, 4, "front"),
                          self.sample("c", 1, None, mode="count_reps")])
        self.assertEqual(3, len(result["groups"]))
        self.assertEqual(1, sum(g["exact_counts"] for g in result["groups"]))
        self.assertTrue(any(g["mean_absolute_error"] is None for g in result["groups"]))

    def test_reference_comparison_and_unavailable_count_are_distinct(self):
        paths = []
        for sid, count in [("a", 2), ("b", None)]:
            path = self.sample(sid, 4, 2, mode="range_tempo")
            data = json.loads(path.read_text())
            data["session"]["engine"]["reference_counter"] = {"counted": count}
            path.write_text(json.dumps(data))
            paths.append(path)
        group = compare(paths)["groups"][0]
        self.assertEqual((2, 1, 1), (group["count_labels"], group["comparable_counts"], group["exact_counts"]))

    def test_conflicting_export_or_wrong_file_rejected(self):
        with self.assertRaises(ValueError):
            compare([self.sample("id", 2, 3), self.sample("id", 4, 4)])
        bad = self.folder / "backup.json"
        bad.write_text("{}", encoding="utf-8")
        with self.assertRaises(ValueError):
            compare([bad])
