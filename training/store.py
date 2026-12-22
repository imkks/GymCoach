"""Persistence layer for trained exercise standards (JSON + SQLite + Android templates)."""
from __future__ import annotations

from collections import Counter
import csv
from datetime import datetime, timezone
import io
import json
import os
from pathlib import Path
import sqlite3
from typing import Optional
import uuid

from .top200_exercises import TOP_200_EXERCISES, BY_ID, match_exercise_name
from .trainer import ExerciseStandard, sanitize_json


def atomic_write_text(path: Path | str, text: str, encoding: str = "utf-8") -> None:
    """Crash-safe text write: write sibling temp file, flush + fsync, then os.replace."""
    target = Path(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = target.with_name(f".{target.name}.tmp")
    with open(tmp_path, "w", encoding=encoding, newline="") as fh:
        fh.write(text)
        fh.flush()
        os.fsync(fh.fileno())
    os.replace(tmp_path, target)


SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS exercise_standards (
    id TEXT PRIMARY KEY,
    rank INTEGER NOT NULL,
    name TEXT NOT NULL,
    category TEXT NOT NULL,
    primary_muscle TEXT NOT NULL,
    equipment TEXT NOT NULL,
    camera_view TEXT NOT NULL,
    primary_joint TEXT NOT NULL,
    start TEXT NOT NULL,
    min_range_cm REAL NOT NULL,
    min_gap_s REAL NOT NULL,
    avg_lift_s REAL NOT NULL,
    avg_lower_s REAL NOT NULL,
    tolerance_deg REAL NOT NULL,
    ref_rep_count INTEGER NOT NULL,
    turning_point_idx INTEGER NOT NULL,
    quality_score REAL NOT NULL,
    source_video_count INTEGER NOT NULL,
    trained_at TEXT NOT NULL,
    payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS joint_standards (
    exercise_id TEXT NOT NULL,
    joint_name TEXT NOT NULL,
    weight REAL,
    start_deg REAL,
    turning_point_deg REAL,
    lockout_deg REAL,
    min_deg REAL,
    max_deg REAL,
    rom_deg REAL,
    mean_std_deg REAL,
    PRIMARY KEY (exercise_id, joint_name),
    FOREIGN KEY (exercise_id) REFERENCES exercise_standards(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS training_runs (
    run_id TEXT PRIMARY KEY,
    started_at TEXT NOT NULL,
    finished_at TEXT NOT NULL,
    sources TEXT NOT NULL,
    exercises_trained INTEGER NOT NULL,
    videos_processed INTEGER NOT NULL,
    notes TEXT
);

CREATE TABLE IF NOT EXISTS source_of_truth (
    id TEXT PRIMARY KEY,
    rank INTEGER NOT NULL,
    name TEXT NOT NULL,
    truth_tier TEXT NOT NULL,
    n_datasets INTEGER NOT NULL,
    n_videos INTEGER NOT NULL,
    n_reps INTEGER NOT NULL,
    quality_score REAL NOT NULL,
    tolerance_deg REAL NOT NULL,
    avg_lift_s REAL,
    avg_lower_s REAL,
    avg_elbow_rom_deg REAL,
    avg_shoulder_rom_deg REAL,
    avg_hip_rom_deg REAL,
    avg_knee_rom_deg REAL,
    avg_trunk_lean_peak_deg REAL,
    row_json TEXT NOT NULL
);
"""


class StandardStore:
    """Stores and queries learned exercise standards across JSON, SQLite, and Android templates."""

    def __init__(self, out_dir: Path | str):
        self.out_dir = Path(out_dir)
        self.json_path = self.out_dir / "standards.json"
        self.db_path = self.out_dir / "standards.sqlite"
        self.android_dir = self.out_dir / "android_templates"
        self.coverage_path = self.out_dir / "coverage_report.json"
        self.sot_json_path = self.out_dir / "source_of_truth.json"
        self.sot_csv_path = self.out_dir / "source_of_truth.csv"

    def _connect(self) -> sqlite3.Connection:
        self.out_dir.mkdir(parents=True, exist_ok=True)
        conn = sqlite3.connect(str(self.db_path))
        conn.row_factory = sqlite3.Row
        conn.execute("PRAGMA foreign_keys = ON;")
        conn.execute("PRAGMA busy_timeout = 5000;")
        conn.execute("PRAGMA synchronous = NORMAL;")
        conn.executescript(SCHEMA_SQL)
        return conn

    def save_all(
        self,
        standards: list[ExerciseStandard],
        sources: Optional[list[str]] = None,
        videos_processed: int = 0,
        started_at: Optional[str] = None,
        notes: str = "",
        merge_existing: bool = True,
    ) -> dict:
        """Persist standards to standards.json, standards.sqlite, android_templates/*.json, and coverage_report.json."""
        self.out_dir.mkdir(parents=True, exist_ok=True)
        self.android_dir.mkdir(parents=True, exist_ok=True)

        merged: dict[str, ExerciseStandard] = {}
        if merge_existing:
            if self.db_path.exists():
                try:
                    conn = self._connect()
                    try:
                        rows = conn.execute("SELECT payload_json FROM exercise_standards").fetchall()
                        for r in rows:
                            try:
                                s = ExerciseStandard.from_dict(json.loads(r["payload_json"]))
                                merged[s.id] = s
                            except Exception:
                                continue
                    finally:
                        conn.close()
                except Exception:
                    pass
            if self.json_path.exists():
                try:
                    for s in self.load_from_json(self.json_path):
                        merged.setdefault(s.id, s)
                except Exception:
                    pass
        for s in standards:
            merged[s.id] = s

        ordered = sorted(merged.values(), key=lambda x: (x.rank, x.id))
        now_iso = datetime.now(timezone.utc).replace(microsecond=0).isoformat()

        # 1. Master standards.json (strict RFC-8259, atomic write)
        master_payload = sanitize_json({
            "version": 1,
            "updated_at": now_iso,
            "total_top200": len(TOP_200_EXERCISES),
            "trained_count": len(ordered),
            "exercises": [s.to_dict() for s in ordered],
        })
        atomic_write_text(
            self.json_path,
            json.dumps(master_payload, indent=2, allow_nan=False),
        )

        # 2. Android ReferenceTemplate.fromJson()-compatible files
        for s in ordered:
            tpl = s.to_android_template_dict()
            atomic_write_text(
                self.android_dir / f"{s.id}.json",
                json.dumps(tpl, indent=2, allow_nan=False),
            )

        # 2b. Compact multi-dataset Source of Truth JSON + CSV
        sot_rows = [s.to_source_of_truth_row() for s in ordered]
        sot_payload = sanitize_json({
            "version": 1,
            "updated_at": now_iso,
            "total_top200": len(TOP_200_EXERCISES),
            "trained_count": len(sot_rows),
            "by_truth_tier": dict(Counter(r["truth_tier"] for r in sot_rows)),
            "exercises": sot_rows,
        })
        atomic_write_text(
            self.sot_json_path,
            json.dumps(sot_payload, indent=2, allow_nan=False),
        )
        if sot_rows:
            fieldnames = list(sot_rows[0].keys())
            buf = io.StringIO()
            writer = csv.DictWriter(buf, fieldnames=fieldnames)
            writer.writeheader()
            writer.writerows(sot_rows)
            atomic_write_text(self.sot_csv_path, buf.getvalue())

        # 3. SQLite relational database
        conn = self._connect()
        try:
            with conn:
                for s in ordered:
                    payload_str = json.dumps(s.to_dict(), allow_nan=False)
                    conn.execute(
                        """
                        INSERT INTO exercise_standards (
                            id, rank, name, category, primary_muscle, equipment,
                            camera_view, primary_joint, start, min_range_cm, min_gap_s,
                            avg_lift_s, avg_lower_s, tolerance_deg, ref_rep_count,
                            turning_point_idx, quality_score, source_video_count,
                            trained_at, payload_json
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(id) DO UPDATE SET
                            rank=excluded.rank, name=excluded.name, category=excluded.category,
                            primary_muscle=excluded.primary_muscle, equipment=excluded.equipment,
                            camera_view=excluded.camera_view, primary_joint=excluded.primary_joint,
                            start=excluded.start, min_range_cm=excluded.min_range_cm,
                            min_gap_s=excluded.min_gap_s, avg_lift_s=excluded.avg_lift_s,
                            avg_lower_s=excluded.avg_lower_s, tolerance_deg=excluded.tolerance_deg,
                            ref_rep_count=excluded.ref_rep_count, turning_point_idx=excluded.turning_point_idx,
                            quality_score=excluded.quality_score, source_video_count=excluded.source_video_count,
                            trained_at=excluded.trained_at, payload_json=excluded.payload_json
                        """,
                        (
                            s.id, s.rank, s.name, s.category, s.primary_muscle, s.equipment,
                            s.camera_view, s.primary_joint, s.start, s.min_range_cm, s.min_gap_s,
                            s.avg_lift_s, s.avg_lower_s, s.tolerance_deg, s.ref_rep_count,
                            s.turning_point_idx, s.quality_score, s.source_video_count,
                            s.trained_at, payload_str,
                        ),
                    )
                    conn.execute("DELETE FROM joint_standards WHERE exercise_id = ?", (s.id,))
                    for j_name, js in s.joint_stats.items():
                        conn.execute(
                            """
                            INSERT INTO joint_standards (
                                exercise_id, joint_name, weight, start_deg, turning_point_deg,
                                lockout_deg, min_deg, max_deg, rom_deg, mean_std_deg
                            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                            (
                                s.id, j_name,
                                js.get("weight"), js.get("start_deg"), js.get("turning_point_deg"),
                                js.get("lockout_deg"), js.get("min_deg"), js.get("max_deg"),
                                js.get("rom_deg"), js.get("mean_std_deg"),
                            ),
                        )

                    sot = s.to_source_of_truth_row()
                    conn.execute(
                        """
                        INSERT INTO source_of_truth (
                            id, rank, name, truth_tier, n_datasets, n_videos, n_reps,
                            quality_score, tolerance_deg, avg_lift_s, avg_lower_s,
                            avg_elbow_rom_deg, avg_shoulder_rom_deg, avg_hip_rom_deg,
                            avg_knee_rom_deg, avg_trunk_lean_peak_deg, row_json
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(id) DO UPDATE SET
                            rank=excluded.rank, name=excluded.name, truth_tier=excluded.truth_tier,
                            n_datasets=excluded.n_datasets, n_videos=excluded.n_videos, n_reps=excluded.n_reps,
                            quality_score=excluded.quality_score, tolerance_deg=excluded.tolerance_deg,
                            avg_lift_s=excluded.avg_lift_s, avg_lower_s=excluded.avg_lower_s,
                            avg_elbow_rom_deg=excluded.avg_elbow_rom_deg,
                            avg_shoulder_rom_deg=excluded.avg_shoulder_rom_deg,
                            avg_hip_rom_deg=excluded.avg_hip_rom_deg,
                            avg_knee_rom_deg=excluded.avg_knee_rom_deg,
                            avg_trunk_lean_peak_deg=excluded.avg_trunk_lean_peak_deg,
                            row_json=excluded.row_json
                        """,
                        (
                            sot["id"], sot["rank"], sot["name"], sot["truth_tier"],
                            sot["n_datasets"], sot["n_videos"], sot["n_reps"],
                            sot["quality_score"], sot["tolerance_deg"], sot["avg_lift_s"], sot["avg_lower_s"],
                            sot.get("avg_elbow_rom_deg"), sot.get("avg_shoulder_rom_deg"),
                            sot.get("avg_hip_rom_deg"), sot.get("avg_knee_rom_deg"),
                            sot.get("avg_trunk_lean_peak_deg"),
                            json.dumps(sot, allow_nan=False),
                        ),
                    )

                run_id = uuid.uuid4().hex[:12]
                conn.execute(
                    """
                    INSERT INTO training_runs (run_id, started_at, finished_at, sources, exercises_trained, videos_processed, notes)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        run_id,
                        started_at or now_iso,
                        now_iso,
                        ",".join(sources or []),
                        len(standards),
                        videos_processed,
                        notes,
                    ),
                )
        finally:
            conn.close()

        # 4. Coverage report
        report = self.coverage_report(ordered)
        atomic_write_text(
            self.coverage_path,
            json.dumps(report, indent=2, allow_nan=False),
        )
        return report

    @staticmethod
    def load_from_json(path: Path | str) -> list[ExerciseStandard]:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        items = data.get("exercises", data) if isinstance(data, dict) else data
        return [ExerciseStandard.from_dict(x) for x in items]

    def list_standards(self) -> list[ExerciseStandard]:
        if self.db_path.exists():
            conn = self._connect()
            try:
                rows = conn.execute(
                    "SELECT payload_json FROM exercise_standards ORDER BY rank ASC, id ASC"
                ).fetchall()
                return [ExerciseStandard.from_dict(json.loads(r["payload_json"])) for r in rows]
            finally:
                conn.close()
        if self.json_path.exists():
            return self.load_from_json(self.json_path)
        return []

    def get_standard(self, id_or_name: str) -> Optional[ExerciseStandard]:
        key = id_or_name.strip().lower()
        target_id = key
        if target_id not in BY_ID:
            spec, _ = match_exercise_name(id_or_name, min_score=0.55)
            if spec is not None:
                target_id = spec.id

        if self.db_path.exists():
            conn = self._connect()
            try:
                row = conn.execute(
                    "SELECT payload_json FROM exercise_standards WHERE id = ?",
                    (target_id,),
                ).fetchone()
                if row is not None:
                    return ExerciseStandard.from_dict(json.loads(row["payload_json"]))
            finally:
                conn.close()

        if self.json_path.exists():
            for s in self.load_from_json(self.json_path):
                if s.id == target_id or s.name.lower() == key:
                    return s
        return None

    def coverage_report(self, trained: Optional[list[ExerciseStandard]] = None) -> dict:
        items = trained if trained is not None else self.list_standards()
        trained_ids = {s.id for s in items}
        builtin_ids = {e.id for e in TOP_200_EXERCISES if e.rank <= 48}
        remaining = [e for e in TOP_200_EXERCISES if e.id not in trained_ids]

        by_cat: dict[str, dict[str, int]] = {}
        for e in TOP_200_EXERCISES:
            bucket = by_cat.setdefault(e.category, {"total": 0, "trained": 0})
            bucket["total"] += 1
            if e.id in trained_ids:
                bucket["trained"] += 1

        by_truth_tier = dict(Counter(s.truth_tier for s in items))
        return sanitize_json({
            "total_top200": len(TOP_200_EXERCISES),
            "trained_count": len(trained_ids),
            "coverage_pct": round(100.0 * len(trained_ids) / len(TOP_200_EXERCISES), 1),
            "builtin_48_trained": len(trained_ids & builtin_ids),
            "avg_quality_score": round(sum(s.quality_score for s in items) / len(items), 1) if items else 0.0,
            "by_truth_tier": by_truth_tier,
            "by_category": by_cat,
            "trained_ids": sorted(trained_ids),
            "missing_count": len(remaining),
            "missing_top20": [{"rank": e.rank, "id": e.id, "name": e.name} for e in remaining[:20]],
        })

    def sync_android_assets(
        self,
        assets_dir: Path | str,
        standards: Optional[list[ExerciseStandard]] = None,
    ) -> int:
        """Write Android ReferenceTemplate JSON files + index.json into an assets directory."""
        items = standards if standards is not None else self.list_standards()
        target = Path(assets_dir)
        target.mkdir(parents=True, exist_ok=True)
        now_iso = datetime.now(timezone.utc).replace(microsecond=0).isoformat()
        index_entries = []
        for s in sorted(items, key=lambda x: (x.rank, x.id)):
            tpl = s.to_android_template_dict()
            atomic_write_text(
                target / f"{s.id}.json",
                json.dumps(tpl, indent=2, allow_nan=False),
            )
            index_entries.append({
                "id": s.id,
                "name": s.name,
                "truth_tier": s.truth_tier,
                "ref_clip_count": s.ref_clip_count or s.accepted_video_count,
                "ref_rep_count": s.ref_rep_count,
                "quality_score": s.quality_score,
            })
        index_payload = sanitize_json({
            "version": 1,
            "updated_at": now_iso,
            "count": len(index_entries),
            "templates": index_entries,
        })
        atomic_write_text(
            target / "index.json",
            json.dumps(index_payload, indent=2, allow_nan=False),
        )
        return len(index_entries)


def load_standard_from_path(store_or_file: Path | str, exercise_id_or_name: str) -> ExerciseStandard:
    """Load a single ExerciseStandard from a directory, standards.sqlite, or standards.json."""
    p = Path(store_or_file)
    if p.is_dir():
        std = StandardStore(p).get_standard(exercise_id_or_name)
    elif p.suffix.lower() in (".sqlite", ".db"):
        store = StandardStore(p.parent)
        store.db_path = p
        std = store.get_standard(exercise_id_or_name)
    else:
        std_list = StandardStore.load_from_json(p)
        key = exercise_id_or_name.strip().lower()
        spec, _ = match_exercise_name(exercise_id_or_name, min_score=0.55)
        target_id = spec.id if spec is not None else key
        std = next((s for s in std_list if s.id == target_id or s.name.lower() == key), None)

    if std is None:
        raise KeyError(f"No trained standard found for '{exercise_id_or_name}' in {p}")
    return std
