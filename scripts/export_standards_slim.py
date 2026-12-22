#!/usr/bin/env python3
"""Export a slim bundled-standards asset from the Colab standards bundle.

Reads the full standards.json (148 standards) and writes
android/app/src/main/assets/standards_slim.json containing only the fields
the app reads: everything ReferenceTemplate.fromJson needs, the statistical
spread matrices (canonical_std / canonical_within_std / canonical_p10 /
canonical_p90), tempo_stats, and provenance/gating fields (quality_score,
truth_tier, clip/rep counts). Two fields are precomputed here so the app
never re-derives audit logic:

  weighted_std_deg  feature-weighted mean of per-joint mean canonical std
                    (weights renormalised over joints with a non-null std)
  gate_class        "A" | "B" | "C" per the 2026-12-22 bundle audit
                    (GymCoach-Standards-Bundle-Audit-63.md):
                      A: gold + reps >= 8 + quality >= 68 + weighted std <= 16
                      C: bronze photo-pair, or weighted std > 28, or reps < 4,
                         or quality < 50, or dominant-joint ROM < 20, or plank
                      B: everything else
                    Statistical gates reproduce the audit exactly: A 8 / B 28
                    / C 27 among the 63 gold+silver, plus all 85 bronze in C.
                    Provenance demotions (GATE_OVERRIDES below, from
                    GymCoach-Bundle-Remaining-Audits.md) then apply on top,
                    giving final A 7 / B 25 / C 116.
                    truth_tier is only one input; clips/reps/std/quality
                    decide. Never gate on the tier label alone (9 "silver"
                    standards actually have 2-4 clips).
  suppress_tempo    true when lift/lower time sits at the 0.2 s floor
                    artefact (<= 0.26 s) or the standard is a bronze
                    photo-pair (synthetic tempo); tempo cues from those
                    are artefacts, not measurements.

Angles are rounded to 1 dp, weights to 4 dp, times to 3 dp to keep the
asset small. Null matrix cells are preserved (the app reads them as NaN).

Usage:
  python3 scripts/export_standards_slim.py [--input standards.json]
                                           [--output standards_slim.json]
Defaults: input = the local Colab snapshot under ~/workspace/goals/...,
output = android/app/src/main/assets/standards_slim.json in this repo.
"""

import argparse
import json
import os
import sys

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_INPUT = os.path.expanduser(
    "~/workspace/goals/gymcoach-ai-coach-and-tracker/hidden_files/"
    "colab-top200/snapshot/standards.json"
)
DEFAULT_OUTPUT = os.path.join(
    REPO_ROOT, "android/app/src/main/assets/standards_slim.json"
)

MATRIX_FIELDS = [
    "canonical_curve",
    "canonical_std",
    "canonical_within_std",
    "canonical_p10",
    "canonical_p90",
]


def round_matrix(matrix, digits=1):
    if matrix is None:
        return None
    return [
        [None if v is None else round(float(v), digits) for v in row]
        for row in matrix
    ]


def weighted_std_deg(ex):
    """Feature-weighted mean of per-joint mean std, renormalised over
    joints whose mean_std_deg is present."""
    total = 0.0
    weight_sum = 0.0
    for feature in ex["feature_names"]:
        stats = ex["joint_stats"][feature]
        mean_std = stats.get("mean_std_deg")
        if mean_std is None:
            continue
        total += stats["weight"] * mean_std
        weight_sum += stats["weight"]
    return total / weight_sum if weight_sum > 0 else float("inf")


def dominant_rom_deg(ex):
    feature = max(
        ex["feature_names"], key=lambda f: ex["joint_stats"][f]["weight"]
    )
    return ex["joint_stats"][feature].get("rom_deg") or 0.0


# Provenance demotions from the parallel bundle audit
# (GymCoach-Bundle-Remaining-Audits.md, 2026-12-22): statistical gates
# cannot see wrong-variant clip pollution, so these standards are demoted
# one class until a visual spot-check or the V2 re-audit lifts them.
#   chest_supported_row      A->B  all clips labelled only "t bar row";
#                                  chest support unverified
#   reverse_curl             B->C  trained on Reverse Nordic Curl (wrong
#                                  exercise entirely)
#   incline_machine_chest_press B->C  sole clip is a cable press
#   db_ohp                   B->C  generic "shoulder press" folder;
#                                  dumbbell use unverified
#   hanging_leg_raise        B->C  generic "leg raises" label, front+side
#                                  views pooled in one reference
GATE_OVERRIDES = {
    "chest_supported_row": "B",
    "reverse_curl": "C",
    "incline_machine_chest_press": "C",
    "db_ohp": "C",
    "hanging_leg_raise": "C",
}


def gate_class(ex, wstd):
    override = GATE_OVERRIDES.get(ex["id"])
    if override is not None:
        return override
    return statistical_gate_class(ex, wstd)


def statistical_gate_class(ex, wstd):
    if (
        ex.get("truth_tier") == "gold_multi_video"
        and ex["ref_rep_count"] >= 8
        and ex["quality_score"] >= 68
        and wstd <= 16
    ):
        return "A"
    if (
        ex.get("truth_tier") == "bronze_photo_pair"
        or wstd > 28
        or ex["ref_rep_count"] < 4
        or ex["quality_score"] < 50
        or dominant_rom_deg(ex) < 20
        or ex["id"] == "plank"
    ):
        return "C"
    return "B"


def suppress_tempo(ex):
    if ex.get("truth_tier") == "bronze_photo_pair":
        return True
    return min(ex["avg_lift_s"], ex["avg_lower_s"]) <= 0.26


def slim_entry(ex):
    wstd = weighted_std_deg(ex)
    entry = {
        "id": ex["id"],
        "name": ex["name"],
        "camera_view": ex["camera_view"],
        "primary_joint": ex["primary_joint"],
        "start": ex["start"],
        "min_range_cm": round(float(ex["min_range_cm"]), 1),
        "min_gap_s": round(float(ex["min_gap_s"]), 3),
        "avg_lift_s": round(float(ex["avg_lift_s"]), 3),
        "avg_lower_s": round(float(ex["avg_lower_s"]), 3),
        "tolerance_deg": round(float(ex["tolerance_deg"]), 1),
        "ref_rep_count": ex["ref_rep_count"],
        "turning_point_idx": ex["turning_point_idx"],
        "feature_names": ex["feature_names"],
        "feature_weights": [round(float(w), 4) for w in ex["feature_weights"]],
        "required_joints": ex["required_joints"],
        "quality_score": round(float(ex["quality_score"]), 1),
        "truth_tier": ex.get("truth_tier"),
        "ref_clip_count": ex.get("ref_clip_count", 0),
        "accepted_video_count": ex.get("accepted_video_count", 0),
        "weighted_std_deg": round(wstd, 1),
        "gate_class": gate_class(ex, wstd),
        "suppress_tempo": suppress_tempo(ex),
        "tempo_stats": {
            k: round(float(v), 3) for k, v in ex["tempo_stats"].items()
        },
    }
    for field in MATRIX_FIELDS:
        entry[field] = round_matrix(ex.get(field))
    return entry


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", default=DEFAULT_INPUT)
    parser.add_argument("--output", default=DEFAULT_OUTPUT)
    args = parser.parse_args()

    with open(args.input) as f:
        bundle = json.load(f)
    exercises = bundle["exercises"]
    entries = [slim_entry(ex) for ex in exercises]

    out = {
        "version": bundle.get("version"),
        "updated_at": bundle.get("updated_at"),
        "count": len(entries),
        "exercises": entries,
    }
    os.makedirs(os.path.dirname(args.output), exist_ok=True)
    with open(args.output, "w") as f:
        json.dump(out, f, separators=(",", ":"))

    gates = {}
    for e in entries:
        gates[e["gate_class"]] = gates.get(e["gate_class"], 0) + 1
    size = os.path.getsize(args.output)
    print(f"wrote {args.output}")
    print(f"entries: {len(entries)}  gates: {dict(sorted(gates.items()))}")
    print(f"suppress_tempo: {sum(e['suppress_tempo'] for e in entries)}")
    print(f"size: {size} bytes ({size / 1024:.0f} KiB)")
    if len(entries) != 148 or gates != {"A": 7, "B": 25, "C": 116}:
        print("WARNING: counts differ from audited bundle (148, A7/B25/C116 post-demotion)",
              file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
