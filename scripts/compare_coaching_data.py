#!/usr/bin/env python3
"""Compare one or more GymCoach set exports with manually reviewed labels."""

import argparse
import json
import math
from collections import Counter, defaultdict
from pathlib import Path
from statistics import mean

SCHEMA = "gymcoach.coaching.v1"


def read_set(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(data, dict) or data.get("schema") != SCHEMA:
        raise ValueError("expected a GymCoach coaching file, not a backup")
    session, frames = data["session"], data["frames"]
    labels, engine = session["labels"], session["engine"]
    actual, reported = labels["actual_reps"], engine["set"]["n_reps"]
    if type(reported) is not int or reported < 0 or reported != len(engine["reps"]):
        raise ValueError("inconsistent reported rep count")
    count = engine.get("reference_counter", {}).get("counted", reported)
    if count is not None and (type(count) is not int or count < 0):
        raise ValueError("invalid reference counter result")
    if actual is not None and (type(actual) is not int or not 0 <= actual <= 999):
        raise ValueError("invalid actual rep count")
    if not session["sample_id"] or not labels["exercise"].strip():
        raise ValueError("missing sample ID or exercise")
    if not frames or len(frames) != session["frames"] or len(session["joints"]) != 17:
        raise ValueError("incomplete pose track")
    tracked = 0
    lost = Counter()
    outline = 0
    for frame in frames:
        x, y, confidence = frame["x_px"], frame["y_px"], frame["confidence"]
        if any(len(row) != 17 for row in (x, y, confidence)):
            raise ValueError("incomplete joint data")
        tracked += bool(frame["valid"])
        outline += frame["back_outline_pct"] is not None
        for i, joint in enumerate(session["joints"]):
            if (not frame["valid"] or any(v is None or not math.isfinite(v) for v in (x[i], y[i], confidence[i]))
                    or confidence[i] < 0.3 or not 0 <= x[i] < session["width"] or not 0 <= y[i] < session["height"]):
                lost[joint] += 1
    return {
        "sample_id": session["sample_id"],
        "exercise": labels["exercise"].strip().casefold(),
        "view": labels["view"],
        "mode": engine["analysis_type"] or "preset",
        "backend": session["backend"],
        "estimated_view": engine["camera_view"],
        "reported": count,
        "analysis_windows": reported,
        "actual": actual,
        "count_error": None if actual is None or count is None else count - actual,
        "feedback": labels["feedback"],
        "notes": labels["notes"],
        "pose_frame_pct": round(100 * tracked / len(frames), 1),
        "outline_frame_pct": round(100 * outline / len(frames), 1),
        "low_tracking_pct": {j: round(100 * n / len(frames), 1) for j, n in lost.items() if n / len(frames) > 0.3},
        "unassessed_reps": [r["rep"] for r in engine["reps"] if r.get("tracking_note")],
    }


def compare(paths):
    unique = {}
    for path in paths:
        try:
            row = read_set(path)
            sample_id = row["sample_id"]
            if sample_id in unique and row != unique[sample_id]:
                raise ValueError("another export of this set has different labels. Keep one revision")
            unique[sample_id] = row
        except (OSError, KeyError, ValueError, TypeError, AttributeError) as error:
            raise ValueError(f"{path}: {error}") from error
    groups = defaultdict(list)
    for row in unique.values():
        groups[row["exercise"], row["view"], row["mode"]].append(row)
    summary = []
    for (exercise, view, mode), rows in sorted(groups.items()):
        errors = [r["count_error"] for r in rows if r["count_error"] is not None]
        summary.append({
            "exercise": exercise, "view": view, "mode": mode, "sets": len(rows),
            "count_labels": sum(r["actual"] is not None for r in rows),
            "comparable_counts": len(errors), "exact_counts": errors.count(0),
            "mean_absolute_error": round(mean(map(abs, errors)), 3) if errors else None,
            "mean_signed_error": round(mean(errors), 3) if errors else None,
            "feedback": dict(Counter(r["feedback"] for r in rows)),
        })
    return {"groups": summary, "sets": list(unique.values())}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", nargs="+", type=Path, help="JSON files or folders of GymCoach exports")
    args = parser.parse_args()
    paths = [p for item in args.inputs for p in (sorted(item.glob("*.json")) if item.is_dir() else [item])]
    if not paths:
        parser.error("no JSON files found")
    try:
        print(json.dumps(compare(paths), indent=2, allow_nan=False))
    except ValueError as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
