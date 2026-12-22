"""Public dataset & API fetchers for one-time exercise video collection.

Supports:
  1. WgerVideoFetcher        — public REST API (https://wger.de/api/v2/video/)
  2. LocalDatasetIngester    — Kaggle workoutfitness-video, Fitness-AQA, QEVD,
                               MM-Fit, or custom <exercise_name>/*.mp4 folders
  3. FreeExerciseDbMetadataFetcher — public-domain Unlicense metadata/instructions
  4. PexelsVideoFetcher      — optional royalty-free HD videos via PEXELS_API_KEY

Remote videos are streamed to a temporary directory and deleted immediately
after pose extraction unless keep_videos=True.
"""
from __future__ import annotations

from dataclasses import dataclass, field, asdict
import csv
import json
import os
from pathlib import Path
import time
from typing import Optional
import urllib.error
import urllib.parse
import urllib.request

from .top200_exercises import ExerciseSpec, TOP_200_EXERCISES, BY_ID, match_exercise_name

USER_AGENT = "GymCoach-BiomechanicsTrainer/1.0 (+https://github.com/evertrail/gymcoach)"
VIDEO_EXTS = {".mp4", ".mov", ".avi", ".webm", ".mkv", ".m4v"}
POSE_EXTS = {".json", ".npz"}

WGER_VIDEO_URL = "https://wger.de/api/v2/video/?limit=200"
WGER_EX_INFO_URL = "https://wger.de/api/v2/exerciseinfo/?limit=200"
FREE_EXERCISE_DB_URL = (
    "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/dist/exercises.json"
)
FREE_EXERCISE_DB_IMG_BASE = (
    "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises/"
)
PEXELS_SEARCH_URL = "https://api.pexels.com/videos/search"


def _http_get_json(
    url: str,
    headers: Optional[dict[str, str]] = None,
    timeout: int = 30,
    retries: int = 3,
) -> dict | list:
    req_headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if headers:
        req_headers.update(headers)
    last_err: Optional[Exception] = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=req_headers)
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                raw = resp.read().decode("utf-8")
                return json.loads(raw)
        except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, json.JSONDecodeError) as exc:
            last_err = exc
            if attempt + 1 < retries:
                time.sleep(1.0 * (2 ** attempt))
    raise RuntimeError(f"Failed GET {url}: {last_err}")


@dataclass
class VideoCandidate:
    exercise_id: str
    source: str                 # "wger", "local", "pexels", etc.
    source_name: str            # original exercise/folder name in the dataset
    url_or_path: str
    is_local: bool
    license: str = "unknown"
    match_score: float = 1.0
    metadata: dict = field(default_factory=dict)

    def to_dict(self) -> dict:
        return asdict(self)

    @classmethod
    def from_dict(cls, d: dict) -> "VideoCandidate":
        return cls(
            exercise_id=str(d["exercise_id"]),
            source=str(d["source"]),
            source_name=str(d["source_name"]),
            url_or_path=str(d["url_or_path"]),
            is_local=bool(d["is_local"]),
            license=str(d.get("license", "unknown")),
            match_score=float(d.get("match_score", 1.0)),
            metadata=dict(d.get("metadata") or {}),
        )


@dataclass
class DatasetManifest:
    created_at: str
    sources: list[str]
    candidates: list[VideoCandidate] = field(default_factory=list)
    unmatched: list[dict] = field(default_factory=list)
    notes: dict = field(default_factory=dict)

    def grouped_by_exercise(self) -> dict[str, list[VideoCandidate]]:
        grouped: dict[str, list[VideoCandidate]] = {}
        for c in self.candidates:
            grouped.setdefault(c.exercise_id, []).append(c)
        return grouped

    def to_dict(self) -> dict:
        return {
            "created_at": self.created_at,
            "sources": list(self.sources),
            "candidate_count": len(self.candidates),
            "unique_exercises_matched": len({c.exercise_id for c in self.candidates}),
            "unmatched_count": len(self.unmatched),
            "notes": self.notes,
            "candidates": [c.to_dict() for c in self.candidates],
            "unmatched": self.unmatched,
        }

    def save(self, path: Path) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(self.to_dict(), indent=2, allow_nan=False), encoding="utf-8")

    @classmethod
    def load(cls, path: Path) -> "DatasetManifest":
        data = json.loads(path.read_text(encoding="utf-8"))
        return cls(
            created_at=str(data.get("created_at", "")),
            sources=list(data.get("sources") or []),
            candidates=[VideoCandidate.from_dict(x) for x in (data.get("candidates") or [])],
            unmatched=list(data.get("unmatched") or []),
            notes=dict(data.get("notes") or {}),
        )


class WgerVideoFetcher:
    """Fetches real-human exercise videos from the public wger REST API (no key needed)."""

    def __init__(self, timeout: int = 30, max_pages: int = 20):
        self.timeout = timeout
        self.max_pages = max_pages

    def _fetch_paginated(self, start_url: str) -> list[dict]:
        items: list[dict] = []
        url: Optional[str] = start_url
        pages = 0
        while url and pages < self.max_pages:
            payload = _http_get_json(url, timeout=self.timeout)
            if isinstance(payload, dict):
                items.extend(payload.get("results") or [])
                url = payload.get("next")
            else:
                break
            pages += 1
        return items

    def fetch_candidates(
        self,
        target_ids: Optional[set[str]] = None,
        min_match_score: float = 0.55,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        videos = self._fetch_paginated(WGER_VIDEO_URL)
        infos = self._fetch_paginated(WGER_EX_INFO_URL)

        # Map exercise base id -> English name
        id_to_name: dict[int, str] = {}
        for info in infos:
            ex_id = info.get("id")
            if ex_id is None:
                continue
            translations = info.get("translations") or []
            en_name = None
            for tr in translations:
                if tr.get("language") == 2 and tr.get("name"):
                    en_name = str(tr["name"]).strip()
                    break
            if not en_name and info.get("name"):
                en_name = str(info["name"]).strip()
            if en_name:
                id_to_name[int(ex_id)] = en_name

        candidates: list[VideoCandidate] = []
        unmatched: list[dict] = []
        for vid in videos:
            video_url = vid.get("video")
            ex_base = vid.get("exercise")
            if not video_url or ex_base is None:
                continue
            ex_name = id_to_name.get(int(ex_base), "")
            if not ex_name:
                unmatched.append({"source": "wger", "exercise_id": ex_base, "reason": "missing_name"})
                continue
            spec, score = match_exercise_name(ex_name, min_score=min_match_score)
            if spec is None:
                unmatched.append({"source": "wger", "name": ex_name, "score": score, "url": video_url})
                continue
            if target_ids is not None and spec.id not in target_ids:
                continue
            lic_obj = vid.get("license")
            lic = f"wger-license-{lic_obj}" if lic_obj is not None else "CC (check wger license field)"
            if vid.get("license_title"):
                lic = str(vid["license_title"])
            candidates.append(
                VideoCandidate(
                    exercise_id=spec.id,
                    source="wger",
                    source_name=ex_name,
                    url_or_path=str(video_url),
                    is_local=False,
                    license=lic,
                    match_score=score,
                    metadata={
                        "wger_video_id": vid.get("id"),
                        "wger_exercise_id": ex_base,
                        "license_author": vid.get("license_author"),
                        "size": vid.get("size"),
                        "width": vid.get("width"),
                        "height": vid.get("height"),
                        "duration": vid.get("duration"),
                    },
                )
            )
        return candidates, unmatched


class LocalDatasetIngester:
    """Scans local folders of downloaded public datasets (Kaggle, Fitness-AQA, QEVD, MM-Fit, custom).

    Expected layouts supported automatically:
      - <root>/<exercise_name_or_id>/*.mp4 (or .mov/.avi/.webm/.mkv/.json/.npz)
      - <root>/<dataset_name>/<exercise_name_or_id>/*.mp4
      - <root>/<exercise_name_clip01>.mp4
    """

    def __init__(self, roots: list[Path], license_label: str = "local-dataset"):
        self.roots = [Path(r) for r in roots]
        self.license_label = license_label

    def scan(
        self,
        target_ids: Optional[set[str]] = None,
        min_match_score: float = 0.55,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        candidates: list[VideoCandidate] = []
        unmatched: list[dict] = []

        for root in self.roots:
            if not root.exists():
                unmatched.append({"source": "local", "path": str(root), "reason": "directory_not_found"})
                continue
            for path in sorted(root.rglob("*")):
                if not path.is_file():
                    continue
                ext = path.suffix.lower()
                if ext not in VIDEO_EXTS and ext not in POSE_EXTS:
                    continue

                # Try immediate parent dir name first (best for Kaggle / custom folders)
                parent_name = path.parent.name if path.parent != root else ""
                stem_name = path.stem

                spec: Optional[ExerciseSpec] = None
                score = 0.0
                matched_label = parent_name or stem_name

                if parent_name:
                    spec, score = match_exercise_name(parent_name, min_score=min_match_score)
                    matched_label = parent_name

                if spec is None:
                    # Fallback: match against grandparent (e.g. <exercise>/side/clip.mp4)
                    if path.parent.parent != root and path.parent.parent != path.parent:
                        gp_name = path.parent.parent.name
                        spec, score = match_exercise_name(gp_name, min_score=min_match_score)
                        if spec is not None:
                            matched_label = gp_name

                if spec is None:
                    spec, score = match_exercise_name(stem_name, min_score=min_match_score)
                    matched_label = stem_name

                if spec is None:
                    unmatched.append(
                        {"source": "local", "path": str(path), "name": matched_label, "score": score}
                    )
                    continue
                if target_ids is not None and spec.id not in target_ids:
                    continue

                candidates.append(
                    VideoCandidate(
                        exercise_id=spec.id,
                        source="local",
                        source_name=matched_label,
                        url_or_path=str(path.resolve()),
                        is_local=True,
                        license=self.license_label,
                        match_score=score,
                        metadata={"file_kind": "pose" if ext in POSE_EXTS else "video", "ext": ext},
                    )
                )
        return candidates, unmatched


class FreeExerciseDbMetadataFetcher:
    """Cross-references Top 200 against yuhonas/free-exercise-db (Unlicense / public domain)."""

    def __init__(self, timeout: int = 30):
        self.timeout = timeout

    def fetch_alignment(self, min_match_score: float = 0.60) -> dict[str, dict]:
        data = _http_get_json(FREE_EXERCISE_DB_URL, timeout=self.timeout)
        if not isinstance(data, list):
            return {}
        aligned: dict[str, dict] = {}
        for item in data:
            name = str(item.get("name") or "").strip()
            if not name:
                continue
            spec, score = match_exercise_name(name, min_score=min_match_score)
            if spec is None:
                continue
            prev = aligned.get(spec.id)
            if prev is None or score > prev["match_score"]:
                aligned[spec.id] = {
                    "free_exercise_db_id": item.get("id"),
                    "name": name,
                    "match_score": score,
                    "level": item.get("level"),
                    "mechanic": item.get("mechanic"),
                    "equipment": item.get("equipment"),
                    "primary_muscles": item.get("primaryMuscles") or [],
                    "secondary_muscles": item.get("secondaryMuscles") or [],
                    "instructions": item.get("instructions") or [],
                    "images": item.get("images") or [],
                    "license": "The Unlicense (public domain)",
                }
        return aligned

    def fetch_photo_pair_candidates(
        self,
        target_ids: Optional[set[str]] = None,
        skip_ids: Optional[set[str]] = None,
        min_match_score: float = 0.58,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        """Build start/peak real-human photo-pair candidates from public-domain free-exercise-db."""
        data = _http_get_json(FREE_EXERCISE_DB_URL, timeout=self.timeout)
        if not isinstance(data, list):
            return [], [{"source": "free_exercise_db_photos", "reason": "invalid_payload"}]

        best_per_id: dict[str, VideoCandidate] = {}
        unmatched: list[dict] = []
        for item in data:
            name = str(item.get("name") or "").strip()
            images = item.get("images") or []
            if not name or len(images) < 2:
                continue
            spec, score = match_exercise_name(name, min_score=min_match_score)
            if spec is None:
                unmatched.append({"source": "free_exercise_db_photos", "name": name, "score": score})
                continue
            if target_ids is not None and spec.id not in target_ids:
                continue
            if skip_ids is not None and spec.id in skip_ids:
                continue
            prev = best_per_id.get(spec.id)
            if prev is not None and score <= prev.match_score:
                continue
            img_urls = [FREE_EXERCISE_DB_IMG_BASE + str(rel).lstrip("/") for rel in images[:2]]
            best_per_id[spec.id] = VideoCandidate(
                exercise_id=spec.id,
                source="free_exercise_db_photos",
                source_name=name,
                url_or_path=img_urls[0],
                is_local=False,
                license="The Unlicense (public domain)",
                match_score=score,
                metadata={
                    "file_kind": "photo_pair",
                    "free_exercise_db_id": item.get("id"),
                    "image_urls": img_urls,
                    "instructions": item.get("instructions") or [],
                },
            )
        return list(best_per_id.values()), unmatched


class PexelsVideoFetcher:
    """Optional royalty-free video fetcher using PEXELS_API_KEY env var."""

    def __init__(self, api_key: Optional[str] = None, per_exercise: int = 2, timeout: int = 25):
        self.api_key = api_key or os.environ.get("PEXELS_API_KEY", "").strip()
        self.per_exercise = per_exercise
        self.timeout = timeout

    @property
    def enabled(self) -> bool:
        return bool(self.api_key)

    def fetch_candidates(
        self,
        exercises: Optional[list[ExerciseSpec]] = None,
        skip_ids: Optional[set[str]] = None,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        if not self.enabled:
            return [], [{"source": "pexels", "reason": "PEXELS_API_KEY not set"}]

        targets = exercises if exercises is not None else TOP_200_EXERCISES
        candidates: list[VideoCandidate] = []
        unmatched: list[dict] = []
        headers = {"Authorization": self.api_key}

        for spec in targets:
            if skip_ids and spec.id in skip_ids:
                continue
            query = urllib.parse.quote(f"{spec.search_terms[0]} gym exercise")
            url = f"{PEXELS_SEARCH_URL}?query={query}&per_page={self.per_exercise}&min_duration=4&max_duration=45"
            try:
                payload = _http_get_json(url, headers=headers, timeout=self.timeout, retries=2)
            except Exception as exc:
                unmatched.append({"source": "pexels", "exercise_id": spec.id, "error": str(exc)})
                continue
            videos = payload.get("videos") if isinstance(payload, dict) else []
            for v in (videos or [])[: self.per_exercise]:
                files = v.get("video_files") or []
                mp4s = [f for f in files if f.get("file_type") == "video/mp4" and f.get("link")]
                if not mp4s:
                    continue
                # Pick smallest file with height >= 480 for fast download & crisp landmarks
                mp4s.sort(key=lambda f: (0 if (f.get("height") or 0) >= 480 else 1, abs((f.get("height") or 720) - 720)))
                chosen = mp4s[0]
                candidates.append(
                    VideoCandidate(
                        exercise_id=spec.id,
                        source="pexels",
                        source_name=spec.search_terms[0],
                        url_or_path=str(chosen["link"]),
                        is_local=False,
                        license="Pexels License (royalty-free commercial)",
                        match_score=0.75,
                        metadata={
                            "pexels_id": v.get("id"),
                            "width": chosen.get("width"),
                            "height": chosen.get("height"),
                            "duration": v.get("duration"),
                        },
                    )
                )
        return candidates, unmatched


def download_to_temp(
    candidate: VideoCandidate,
    temp_dir: Path,
    timeout: int = 90,
) -> Path:
    """Download a remote candidate video to temp_dir and return its local path."""
    if candidate.is_local:
        return Path(candidate.url_or_path)
    temp_dir.mkdir(parents=True, exist_ok=True)
    parsed = urllib.parse.urlparse(candidate.url_or_path)
    ext = Path(parsed.path).suffix.lower()
    if ext not in VIDEO_EXTS:
        ext = ".mp4"
    safe_src = candidate.source.replace("/", "_")
    fname = f"{candidate.exercise_id}_{safe_src}_{abs(hash(candidate.url_or_path)) & 0xFFFFFFFF:08x}{ext}"
    dest = temp_dir / fname
    req = urllib.request.Request(candidate.url_or_path, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp, open(dest, "wb") as out:
        while True:
            chunk = resp.read(1024 * 64)
            if not chunk:
                break
            out.write(chunk)
    return dest


def download_image_pair_to_temp(
    candidate: VideoCandidate,
    temp_dir: Path,
    timeout: int = 45,
) -> list[Path]:
    """Download start/peak photo-pair images for a candidate into temp_dir."""
    urls = list(candidate.metadata.get("image_urls") or [])
    if not urls:
        raise ValueError(f"Photo-pair candidate '{candidate.exercise_id}' has no image_urls.")
    temp_dir.mkdir(parents=True, exist_ok=True)
    paths: list[Path] = []
    for idx, url in enumerate(urls[:2]):
        parsed = urllib.parse.urlparse(url)
        ext = Path(parsed.path).suffix.lower() or ".jpg"
        if ext not in {".jpg", ".jpeg", ".png", ".webp"}:
            ext = ".jpg"
        dest = temp_dir / f"{candidate.exercise_id}_pair_{idx}_{abs(hash(url)) & 0xFFFFFFFF:08x}{ext}"
        req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
        with urllib.request.urlopen(req, timeout=timeout) as resp, open(dest, "wb") as out:
            while True:
                chunk = resp.read(1024 * 64)
                if not chunk:
                    break
                out.write(chunk)
        paths.append(dest)
    return paths


def validate_candidate_ids(candidates: list[VideoCandidate]) -> list[VideoCandidate]:
    """Keep only candidates mapped to valid Top-200 IDs."""
    return [c for c in candidates if c.exercise_id in BY_ID]


# ---------------------------------------------------------------------------
# QEVD (Qualcomm Exercise Video Dataset) Ingester
# ---------------------------------------------------------------------------

class QevdIngester:
    """Ingests QEVD-FIT-300K, QEVD-FIT-COACH, or Voxel51 HuggingFace JSON + videos.

    When exclude_mistakes=True (default), segments overlapping form_correction /
    mistake / error events and clips flagged as incorrect are excluded so bad
    form never pollutes the Source-of-Truth average angles.
    """

    ERROR_EVENT_TOKENS = ("correction", "mistake", "error", "wrong", "incorrect", "fix")

    def __init__(self, roots: list[Path] | Path, exclude_mistakes: bool = True, default_fps: float = 30.0):
        self.roots = [Path(r) for r in (roots if isinstance(roots, list) else [roots])]
        self.exclude_mistakes = exclude_mistakes
        self.default_fps = default_fps

    def _find_video(self, root: Path, ref: str, video_index: dict[str, Path]) -> Optional[Path]:
        if not ref:
            return None
        cand = Path(ref)
        if cand.is_absolute() and cand.exists():
            return cand
        rel = root / ref
        if rel.exists():
            return rel
        stem = cand.stem.lower()
        return video_index.get(stem) or video_index.get(cand.name.lower())

    @classmethod
    def _is_error_event(cls, ev: dict) -> bool:
        ev_type = str(ev.get("event_type") or ev.get("type") or "").lower()
        if any(tok in ev_type for tok in cls.ERROR_EVENT_TOKENS):
            return True
        if ev.get("has_error") or ev.get("is_mistake") or ev.get("mistake"):
            return True
        if ev.get("is_correct") is False:
            return True
        return False

    def scan(
        self,
        target_ids: Optional[set[str]] = None,
        min_match_score: float = 0.55,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        candidates: list[VideoCandidate] = []
        unmatched: list[dict] = []
        parsed_any_json = False

        for root in self.roots:
            if not root.exists():
                unmatched.append({"source": "qevd", "path": str(root), "reason": "directory_not_found"})
                continue

            video_index: dict[str, Path] = {}
            for p in root.rglob("*"):
                if p.is_file() and p.suffix.lower() in VIDEO_EXTS:
                    video_index[p.name.lower()] = p
                    video_index.setdefault(p.stem.lower(), p)

            json_files = sorted(root.rglob("*.json"))
            for jf in json_files:
                try:
                    data = json.loads(jf.read_text(encoding="utf-8"))
                except Exception:
                    continue

                # Case A: Session-level JSON with temporal_annotations / annotations / segments
                if isinstance(data, dict) and any(
                    k in data for k in ("temporal_annotations", "annotations", "segments")
                ):
                    events = (
                        data.get("temporal_annotations")
                        or data.get("annotations")
                        or data.get("segments")
                        or []
                    )
                    if not isinstance(events, list):
                        continue
                    parsed_any_json = True
                    meta = data.get("video_metadata") or {}
                    fps = float(meta.get("fps") or self.default_fps)
                    vid_ref = str(
                        data.get("video_path")
                        or data.get("video_file")
                        or data.get("video_id")
                        or data.get("session_id")
                        or jf.stem
                    )
                    vid_path = self._find_video(root, vid_ref, video_index)
                    if vid_path is None:
                        unmatched.append({"source": "qevd", "json": str(jf), "reason": "video_not_found"})
                        continue

                    error_ranges: list[tuple[int, int]] = []
                    for ev in events:
                        if not isinstance(ev, dict) or not self._is_error_event(ev):
                            continue
                        es = ev.get("frame_start")
                        ee = ev.get("frame_end")
                        if es is None and ev.get("timestamp_start") is not None:
                            es = int(round(float(ev["timestamp_start"]) * fps))
                        if ee is None and ev.get("timestamp_end") is not None:
                            ee = int(round(float(ev["timestamp_end"]) * fps))
                        if es is not None and ee is not None:
                            error_ranges.append((int(es), int(ee)))

                    for ev in events:
                        if not isinstance(ev, dict) or self._is_error_event(ev):
                            continue
                        ex_name = str(ev.get("exercise_name") or ev.get("exercise") or ev.get("label") or "").strip()
                        if not ex_name:
                            continue
                        sf = ev.get("frame_start")
                        ef = ev.get("frame_end")
                        if sf is None and ev.get("timestamp_start") is not None:
                            sf = int(round(float(ev["timestamp_start"]) * fps))
                        if ef is None and ev.get("timestamp_end") is not None:
                            ef = int(round(float(ev["timestamp_end"]) * fps))
                        sf_i = int(sf) if sf is not None else 0
                        ef_i = int(ef) if ef is not None else None

                        if self.exclude_mistakes and ef_i is not None:
                            if any(not (ef_i < e0 or sf_i > e1) for e0, e1 in error_ranges):
                                continue

                        spec, score = match_exercise_name(ex_name, min_score=min_match_score)
                        if spec is None:
                            unmatched.append({"source": "qevd", "name": ex_name, "score": score})
                            continue
                        if target_ids is not None and spec.id not in target_ids:
                            continue
                        candidates.append(
                            VideoCandidate(
                                exercise_id=spec.id,
                                source="qevd",
                                source_name=ex_name,
                                url_or_path=str(vid_path.resolve()),
                                is_local=True,
                                license="Qualcomm Data Research License",
                                match_score=score,
                                metadata={
                                    "file_kind": "video",
                                    "start_frame": sf_i,
                                    "end_frame": ef_i,
                                    "fps": fps,
                                },
                            )
                        )
                    continue

                # Case B: Clip-level list JSON
                if isinstance(data, list):
                    for item in data:
                        if not isinstance(item, dict):
                            continue
                        ex_name = str(item.get("exercise_name") or item.get("exercise") or item.get("label") or "").strip()
                        vid_ref = str(item.get("video_path") or item.get("file") or item.get("video_id") or "")
                        if not ex_name or not vid_ref:
                            continue
                        parsed_any_json = True
                        if self.exclude_mistakes and self._is_error_event(item):
                            continue
                        vid_path = self._find_video(root, vid_ref, video_index)
                        if vid_path is None:
                            continue
                        spec, score = match_exercise_name(ex_name, min_score=min_match_score)
                        if spec is None:
                            unmatched.append({"source": "qevd", "name": ex_name, "score": score})
                            continue
                        if target_ids is not None and spec.id not in target_ids:
                            continue
                        candidates.append(
                            VideoCandidate(
                                exercise_id=spec.id,
                                source="qevd",
                                source_name=ex_name,
                                url_or_path=str(vid_path.resolve()),
                                is_local=True,
                                license="Qualcomm Data Research License",
                                match_score=score,
                                metadata={"file_kind": "video"},
                            )
                        )

            # Fallback: directory-per-exercise layout
            if not parsed_any_json:
                lc, lu = LocalDatasetIngester([root], license_label="Qualcomm Data Research License").scan(
                    target_ids=target_ids, min_match_score=min_match_score
                )
                for c in lc:
                    c.source = "qevd"
                candidates.extend(lc)
                unmatched.extend(lu)

        return candidates, unmatched


# ---------------------------------------------------------------------------
# MM-Fit (Zenodo 7672767) Ingester & Metadata Helper
# ---------------------------------------------------------------------------

MMFIT_EXERCISE_MAP: dict[str, str] = {
    "squats": "bb_back_squat",
    "squat": "bb_back_squat",
    "pushups": "push_up",
    "push_ups": "push_up",
    "push-ups": "push_up",
    "dumbbell_shoulder_press": "db_ohp",
    "shoulder_press": "db_ohp",
    "lunges": "db_lunge",
    "lunge": "db_lunge",
    "dumbbell_rows": "db_single_row",
    "dumbbell_row": "db_single_row",
    "situps": "crunch",
    "sit_ups": "crunch",
    "sit-ups": "crunch",
    "tricep_extensions": "db_overhead_tricep_ext",
    "triceps_extensions": "db_overhead_tricep_ext",
    "bicep_curls": "db_bicep_curl",
    "biceps_curls": "db_bicep_curl",
    "lateral_raises": "db_lateral_raise",
}

MMFIT_ZENODO_RECORD_ID = "7672767"


class MmFitZenodoFetcher:
    """Inspect available MM-Fit archives on Zenodo without downloading blindly."""

    def __init__(self, record_id: str = MMFIT_ZENODO_RECORD_ID, timeout: int = 30):
        self.record_id = record_id
        self.timeout = timeout

    def fetch_files_list(self) -> list[dict]:
        url = f"https://zenodo.org/api/records/{self.record_id}"
        payload = _http_get_json(url, timeout=self.timeout)
        if not isinstance(payload, dict):
            return []
        out: list[dict] = []
        for f in payload.get("files") or []:
            links = f.get("links") or {}
            out.append({
                "key": f.get("key"),
                "size_mb": round(float(f.get("size") or 0) / (1024 * 1024), 1),
                "url": links.get("self") or links.get("download"),
            })
        return out


class MmFitIngester:
    """Ingests MM-Fit *_labels.csv paired with *_pose_2d.npy (+ optional *_pose_3d.npy) or *_rgb.mp4."""

    def __init__(self, roots: list[Path] | Path, fps: float = 30.0, min_segment_frames: int = 30):
        self.roots = [Path(r) for r in (roots if isinstance(roots, list) else [roots])]
        self.fps = fps
        self.min_segment_frames = min_segment_frames

    def _map_label(self, raw_label: str, min_match_score: float) -> tuple[Optional[ExerciseSpec], float]:
        key = raw_label.strip().lower().replace(" ", "_")
        if key in MMFIT_EXERCISE_MAP:
            return BY_ID[MMFIT_EXERCISE_MAP[key]], 1.0
        if key in ("non_activity", "non-activity", "null", "none", "jumping_jacks", ""):
            return None, 0.0
        return match_exercise_name(raw_label, min_score=min_match_score)

    def _parse_labels_csv(self, csv_path: Path) -> list[tuple[int, int, str]]:
        segments: list[tuple[int, int, str]] = []
        rows: list[list[str]] = []
        with open(csv_path, encoding="utf-8", errors="ignore", newline="") as fh:
            reader = csv.reader(fh)
            for row in reader:
                cleaned = [c.strip() for c in row if c.strip() != ""]
                if cleaned:
                    rows.append(cleaned)
        if not rows:
            return segments

        # Skip header if first row has non-numeric start
        start_idx = 0
        try:
            int(float(rows[0][0]))
        except ValueError:
            start_idx = 1

        data_rows = rows[start_idx:]
        if not data_rows:
            return segments

        # Interval format: start_frame, end_frame, reps, exercise_label (4+ cols)
        if len(data_rows[0]) >= 3:
            is_interval = True
            try:
                f0 = int(float(data_rows[0][0]))
                f1 = int(float(data_rows[0][1]))
                is_interval = f1 > f0
            except ValueError:
                is_interval = False
            if is_interval:
                for r in data_rows:
                    if len(r) < 3:
                        continue
                    try:
                        sf = int(float(r[0]))
                        ef = int(float(r[1]))
                    except ValueError:
                        continue
                    label = r[3] if len(r) >= 4 else r[2]
                    if ef - sf >= self.min_segment_frames:
                        segments.append((sf, ef, label))
                return segments

        # Per-frame format: frame_idx, exercise_label
        cur_label = None
        seg_start = 0
        prev_frame = 0
        for r in data_rows:
            if len(r) < 2:
                continue
            try:
                fr = int(float(r[0]))
            except ValueError:
                continue
            lab = r[1]
            if lab != cur_label:
                if cur_label is not None and (prev_frame - seg_start + 1) >= self.min_segment_frames:
                    segments.append((seg_start, prev_frame + 1, cur_label))
                cur_label = lab
                seg_start = fr
            prev_frame = fr
        if cur_label is not None and (prev_frame - seg_start + 1) >= self.min_segment_frames:
            segments.append((seg_start, prev_frame + 1, cur_label))
        return segments

    def scan(
        self,
        target_ids: Optional[set[str]] = None,
        min_match_score: float = 0.55,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        candidates: list[VideoCandidate] = []
        unmatched: list[dict] = []

        for root in self.roots:
            if not root.exists():
                unmatched.append({"source": "mmfit", "path": str(root), "reason": "directory_not_found"})
                continue

            for csv_path in sorted(root.rglob("*labels*.csv")):
                parent = csv_path.parent
                prefix = csv_path.name.split("labels")[0]
                pose_2d = next(iter(sorted(parent.glob(f"{prefix}*pose_2d*.npy"))), None)
                if pose_2d is None:
                    pose_2d = next(iter(sorted(parent.glob("*pose_2d*.npy"))), None)
                pose_3d = next(iter(sorted(parent.glob(f"{prefix}*pose_3d*.npy"))), None)
                if pose_3d is None:
                    pose_3d = next(iter(sorted(parent.glob("*pose_3d*.npy"))), None)
                rgb_vid = next(iter(sorted(parent.glob(f"{prefix}*rgb*.mp4"))), None)

                if pose_2d is None and rgb_vid is None:
                    unmatched.append({"source": "mmfit", "csv": str(csv_path), "reason": "no_pose_or_video"})
                    continue

                segments = self._parse_labels_csv(csv_path)
                for sf, ef, label in segments:
                    spec, score = self._map_label(label, min_match_score=min_match_score)
                    if spec is None:
                        unmatched.append({"source": "mmfit", "label": label, "csv": str(csv_path)})
                        continue
                    if target_ids is not None and spec.id not in target_ids:
                        continue
                    if pose_2d is not None:
                        candidates.append(
                            VideoCandidate(
                                exercise_id=spec.id,
                                source="mmfit",
                                source_name=f"{parent.name}:{label}",
                                url_or_path=str(pose_2d.resolve()),
                                is_local=True,
                                license="MM-Fit Academic / CC-BY (Zenodo 7672767)",
                                match_score=score,
                                metadata={
                                    "file_kind": "mmfit_pose_segment",
                                    "pose_2d_path": str(pose_2d.resolve()),
                                    "pose_3d_path": str(pose_3d.resolve()) if pose_3d is not None else None,
                                    "start_frame": sf,
                                    "end_frame": ef,
                                    "fps": self.fps,
                                },
                            )
                        )
                    elif rgb_vid is not None:
                        candidates.append(
                            VideoCandidate(
                                exercise_id=spec.id,
                                source="mmfit",
                                source_name=f"{parent.name}:{label}",
                                url_or_path=str(rgb_vid.resolve()),
                                is_local=True,
                                license="MM-Fit Academic / CC-BY (Zenodo 7672767)",
                                match_score=score,
                                metadata={
                                    "file_kind": "video",
                                    "start_frame": sf,
                                    "end_frame": ef,
                                    "fps": self.fps,
                                },
                            )
                        )
        return candidates, unmatched


# ---------------------------------------------------------------------------
# Fitness-AQA Ingester (Squat, OHP, Barbell Row)
# ---------------------------------------------------------------------------

class FitnessAqaIngester:
    """Ingests Fitness-AQA folders and excludes clips flagged with posture errors."""

    DIR_MAP: dict[str, str] = {
        "squat": "bb_back_squat",
        "backsquat": "bb_back_squat",
        "back_squat": "bb_back_squat",
        "ohp": "bb_ohp",
        "overheadpress": "bb_ohp",
        "overhead_press": "bb_ohp",
        "barbellrow": "bb_row",
        "barbell_row": "bb_row",
        "row": "bb_row",
    }

    def __init__(self, roots: list[Path] | Path, exclude_errors: bool = True):
        self.roots = [Path(r) for r in (roots if isinstance(roots, list) else [roots])]
        self.exclude_errors = exclude_errors

    def _load_error_ids(self, root: Path) -> set[str]:
        error_ids: set[str] = set()
        for jf in root.rglob("*.json"):
            low = jf.name.lower()
            if not any(k in low for k in ("error", "mistake", "label", "annot")):
                continue
            try:
                data = json.loads(jf.read_text(encoding="utf-8"))
            except Exception:
                continue
            if isinstance(data, dict):
                for vid_key, val in data.items():
                    has_err = False
                    if isinstance(val, bool):
                        has_err = val
                    elif isinstance(val, (int, float)):
                        has_err = val > 0
                    elif isinstance(val, list):
                        has_err = any(bool(x) for x in val)
                    elif isinstance(val, dict):
                        has_err = bool(val.get("error") or val.get("has_error") or val.get("errors"))
                    if has_err:
                        error_ids.add(Path(str(vid_key)).stem.lower())
        return error_ids

    def scan(
        self,
        target_ids: Optional[set[str]] = None,
        min_match_score: float = 0.55,
    ) -> tuple[list[VideoCandidate], list[dict]]:
        candidates: list[VideoCandidate] = []
        unmatched: list[dict] = []

        for root in self.roots:
            if not root.exists():
                unmatched.append({"source": "fitness_aqa", "path": str(root), "reason": "directory_not_found"})
                continue

            error_ids = self._load_error_ids(root) if self.exclude_errors else set()
            for vp in sorted(root.rglob("*")):
                if not vp.is_file() or vp.suffix.lower() not in VIDEO_EXTS:
                    continue
                if self.exclude_errors and vp.stem.lower() in error_ids:
                    continue

                spec: Optional[ExerciseSpec] = None
                score = 0.0
                matched_label = vp.parent.name
                # Walk ancestors up to root looking for Squat / OHP / BarbellRow
                for anc in [vp.parent, vp.parent.parent]:
                    if anc == root.parent:
                        break
                    key = anc.name.strip().lower().replace("-", "_").replace(" ", "_")
                    if key in self.DIR_MAP:
                        spec = BY_ID[self.DIR_MAP[key]]
                        score = 1.0
                        matched_label = anc.name
                        break
                    s_m, sc = match_exercise_name(anc.name, min_score=min_match_score)
                    if s_m is not None:
                        spec = s_m
                        score = sc
                        matched_label = anc.name
                        break

                if spec is None:
                    unmatched.append({"source": "fitness_aqa", "path": str(vp), "name": matched_label})
                    continue
                if target_ids is not None and spec.id not in target_ids:
                    continue

                candidates.append(
                    VideoCandidate(
                        exercise_id=spec.id,
                        source="fitness_aqa",
                        source_name=matched_label,
                        url_or_path=str(vp.resolve()),
                        is_local=True,
                        license="Fitness-AQA Research License",
                        match_score=score,
                        metadata={"file_kind": "video"},
                    )
                )
        return candidates, unmatched
