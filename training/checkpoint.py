"""Durable per-clip & per-exercise checkpointing for crash-safe, resumable training."""
from __future__ import annotations

from datetime import datetime, timezone
import json
from pathlib import Path
from typing import Any

from .datasets import VideoCandidate
from .store import atomic_write_text
from .trainer import ClipExtractionResult, sanitize_json


def _utc_now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat()


def make_clip_key(candidate: VideoCandidate) -> str:
    """Deterministic key stable across Colab disconnects and Kaggle cache path changes."""
    meta = candidate.metadata or {}
    loc = Path(candidate.url_or_path).name if candidate.is_local else str(candidate.url_or_path)
    file_kind = str(meta.get("file_kind") or "video")
    sf = str(meta.get("start_frame") if meta.get("start_frame") is not None else "")
    ef = str(meta.get("end_frame") if meta.get("end_frame") is not None else "")
    return f"{candidate.source}|{candidate.source_name}|{file_kind}|{loc}|{sf}|{ef}"


class CheckpointStore:
    """Persists per-clip extraction results, skipped exercises, rejections, and live progress."""

    def __init__(self, out_dir: Path | str):
        self.out_dir = Path(out_dir)
        self.ckpt_dir = self.out_dir / "checkpoints"
        self.clips_dir = self.ckpt_dir / "clips"
        self.progress_path = self.ckpt_dir / "progress.json"
        self.rejected_path = self.out_dir / "rejected_clips.json"

    def _clip_path(self, exercise_id: str) -> Path:
        return self.clips_dir / f"{exercise_id}.json"

    def load_clip_cache(self, exercise_id: str) -> dict[str, ClipExtractionResult]:
        p = self._clip_path(exercise_id)
        if not p.exists():
            return {}
        try:
            raw = json.loads(p.read_text(encoding="utf-8"))
            clips = raw.get("clips") if isinstance(raw, dict) else {}
            if not isinstance(clips, dict):
                return {}
            out: dict[str, ClipExtractionResult] = {}
            for key, payload in clips.items():
                try:
                    out[str(key)] = ClipExtractionResult.from_dict(payload)
                except Exception:
                    continue
            return out
        except Exception:
            return {}

    def save_clip_result(
        self,
        exercise_id: str,
        clip_key: str,
        result: ClipExtractionResult,
    ) -> None:
        p = self._clip_path(exercise_id)
        existing_raw: dict[str, Any] = {}
        if p.exists():
            try:
                loaded = json.loads(p.read_text(encoding="utf-8"))
                if isinstance(loaded, dict):
                    existing_raw = loaded
            except Exception:
                existing_raw = {}
        clips = existing_raw.get("clips")
        if not isinstance(clips, dict):
            clips = {}
        clips[clip_key] = result.to_dict()
        payload = sanitize_json({
            "version": 1,
            "exercise_id": exercise_id,
            "updated_at": _utc_now_iso(),
            "clip_count": len(clips),
            "clips": clips,
        })
        atomic_write_text(p, json.dumps(payload, allow_nan=False))

    def load_progress(self) -> dict[str, Any]:
        if not self.progress_path.exists():
            return {}
        try:
            data = json.loads(self.progress_path.read_text(encoding="utf-8"))
            return data if isinstance(data, dict) else {}
        except Exception:
            return {}

    def save_progress(self, state: dict[str, Any]) -> None:
        merged = self.load_progress()
        merged.update(state)
        merged["updated_at"] = _utc_now_iso()
        if "skipped_exercises" not in merged or not isinstance(merged["skipped_exercises"], dict):
            merged["skipped_exercises"] = {}
        atomic_write_text(
            self.progress_path,
            json.dumps(sanitize_json(merged), indent=2, allow_nan=False),
        )

    def get_skipped(self) -> dict[str, dict[str, Any]]:
        progress = self.load_progress()
        skipped = progress.get("skipped_exercises")
        return dict(skipped) if isinstance(skipped, dict) else {}

    def record_skipped(self, exercise_id: str, reason: str, clips_tried: int) -> None:
        progress = self.load_progress()
        skipped = progress.get("skipped_exercises")
        if not isinstance(skipped, dict):
            skipped = {}
        skipped[exercise_id] = {
            "reason": reason,
            "clips_tried": int(clips_tried),
            "updated_at": _utc_now_iso(),
        }
        progress["skipped_exercises"] = skipped
        progress["updated_at"] = _utc_now_iso()
        atomic_write_text(
            self.progress_path,
            json.dumps(sanitize_json(progress), indent=2, allow_nan=False),
        )

    def clear_skipped(self, exercise_id: str) -> None:
        progress = self.load_progress()
        skipped = progress.get("skipped_exercises")
        if not isinstance(skipped, dict) or exercise_id not in skipped:
            return
        skipped.pop(exercise_id, None)
        progress["skipped_exercises"] = skipped
        progress["updated_at"] = _utc_now_iso()
        atomic_write_text(
            self.progress_path,
            json.dumps(sanitize_json(progress), indent=2, allow_nan=False),
        )

    def append_rejections(self, new_rejections: list[dict[str, Any]]) -> None:
        if not new_rejections:
            return
        existing: list[dict[str, Any]] = []
        if self.rejected_path.exists():
            try:
                loaded = json.loads(self.rejected_path.read_text(encoding="utf-8"))
                if isinstance(loaded, list):
                    existing = loaded
            except Exception:
                existing = []
        seen = {
            (
                str(r.get("exercise_id", "")),
                str(r.get("source", "")),
                str(r.get("source_name", "")),
                str(r.get("reason", "")),
            )
            for r in existing
            if isinstance(r, dict)
        }
        changed = False
        for r in new_rejections:
            key = (
                str(r.get("exercise_id", "")),
                str(r.get("source", "")),
                str(r.get("source_name", "")),
                str(r.get("reason", "")),
            )
            if key not in seen:
                seen.add(key)
                existing.append(r)
                changed = True
        if changed or not self.rejected_path.exists():
            atomic_write_text(
                self.rejected_path,
                json.dumps(sanitize_json(existing), indent=2, allow_nan=False),
            )
