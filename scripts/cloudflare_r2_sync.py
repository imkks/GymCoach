#!/usr/bin/env python3
"""
Builds a normalized catalog.json for GymCoach (supports openGym 6,554-exercise catalogue,
free-exercise-db, or raw media folder) and uploads catalog.json + media/* to Cloudflare R2.

Supports two upload backends:
  1. Fast parallel Cloudflare R2 REST API (default when --account-id is provided), reusing
     your logged-in `npx wrangler login` OAuth token with keep-alive sockets & resume checkpoint.
  2. Fallback `npx wrangler r2 object put` CLI uploader.

Usage:
  python3 scripts/cloudflare_r2_sync.py \
      --bucket gymcoach-media \
      --account-id f02ec2407bca11a7f93aa31704ead649 \
      --opengym-catalogue /tmp/oss-media-src/openGym/catalogue \
      --out /tmp/r2_build/catalog.json \
      --checkpoint /tmp/r2_build/uploaded.txt \
      --workers 24
"""
import argparse
import http.client
import json
import mimetypes
import re
import subprocess
import threading
import time
import urllib.parse
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

MEDIA_EXTS = {".webp", ".gif", ".png", ".jpg", ".jpeg", ".mp4"}

MUSCLE_MAP = {
    "pectorals": "CHEST",
    "chest": "CHEST",
    "serratus anterior": "CHEST",
    "lats": "LATS",
    "latissimus dorsi": "LATS",
    "upper back": "UPPER_BACK",
    "middle back": "UPPER_BACK",
    "rhomboids": "UPPER_BACK",
    "back": "UPPER_BACK",
    "traps": "TRAPS",
    "trapezius": "TRAPS",
    "levator scapulae": "TRAPS",
    "delts": "FRONT_DELTS",
    "shoulders": "FRONT_DELTS",
    "anterior deltoid": "FRONT_DELTS",
    "front delts": "FRONT_DELTS",
    "lateral deltoid": "SIDE_DELTS",
    "side delts": "SIDE_DELTS",
    "rear delts": "REAR_DELTS",
    "posterior deltoid": "REAR_DELTS",
    "rotator cuff": "REAR_DELTS",
    "biceps": "BICEPS",
    "brachialis": "BICEPS",
    "triceps": "TRICEPS",
    "forearms": "FOREARMS",
    "wrist flexors": "FOREARMS",
    "wrist extensors": "FOREARMS",
    "grip muscles": "FOREARMS",
    "abs": "ABS",
    "abdominals": "ABS",
    "obliques": "ABS",
    "core": "ABS",
    "hip flexors": "ABS",
    "lower back": "LOWER_BACK",
    "spine": "LOWER_BACK",
    "erector spinae": "LOWER_BACK",
    "quads": "QUADS",
    "quadriceps": "QUADS",
    "hamstrings": "HAMSTRINGS",
    "glutes": "GLUTES",
    "abductors": "GLUTES",
    "adductors": "ADDUCTORS",
    "calves": "CALVES",
    "soleus": "CALVES",
    "gastrocnemius": "CALVES",
    "tibialis": "TIBIALIS",
    "cardiovascular system": "QUADS",
}

EQUIP_MAP = {
    "barbell": "BARBELL",
    "olympic barbell": "BARBELL",
    "trap bar": "BARBELL",
    "smith machine": "MACHINE",
    "dumbbell": "DUMBBELL",
    "cable": "CABLE",
    "leverage machine": "MACHINE",
    "machine": "MACHINE",
    "sled machine": "MACHINE",
    "assisted": "MACHINE",
    "body weight": "BODYWEIGHT",
    "bodyweight": "BODYWEIGHT",
    "body only": "BODYWEIGHT",
    "weighted": "BODYWEIGHT",
    "kettlebell": "KETTLEBELL",
    "ez barbell": "EZ_BAR",
    "ez bar": "EZ_BAR",
    "e-z curl bar": "EZ_BAR",
    "band": "BAND",
    "resistance band": "BAND",
}

# GymCoach built-in ID -> search phrases matched against openGym exercise names
BUILTIN_MATCH_TERMS = {
    "bb_back_squat": ["barbell full squat", "barbell back squat", "barbell squat"],
    "bb_front_squat": ["barbell front squat"],
    "goblet_squat": ["dumbbell goblet squat", "kettlebell goblet squat", "goblet squat"],
    "leg_press": ["sled 45° leg press", "sled leg press", "lever leg press"],
    "hack_squat": ["sled hack squat", "hack squat"],
    "leg_extension": ["lever leg extension", "leg extension"],
    "db_lunge": ["dumbbell lunge", "dumbbell walking lunge"],
    "bulgarian_split_squat": ["dumbbell single leg split squat", "bulgarian split squat"],
    "bb_deadlift": ["barbell deadlift"],
    "bb_rdl": ["barbell romanian deadlift"],
    "db_rdl": ["dumbbell romanian deadlift"],
    "bb_hip_thrust": ["barbell glute bridge", "barbell hip thrust"],
    "lying_leg_curl": ["lever lying leg curl", "lying leg curl"],
    "seated_leg_curl": ["lever seated leg curl", "seated leg curl"],
    "standing_calf_raise": ["lever standing calf raise", "standing calf raise"],
    "seated_calf_raise": ["lever seated calf raise", "seated calf raise"],
    "tibialis_raise": ["tibialis raise"],
    "adductor_machine": ["lever seated hip adduction", "hip adduction"],
    "bb_bench_press": ["barbell bench press"],
    "bb_incline_bench": ["barbell incline bench press"],
    "db_bench_press": ["dumbbell bench press"],
    "db_incline_press": ["dumbbell incline bench press"],
    "cable_chest_fly": ["cable middle fly", "cable chest fly", "cable fly"],
    "machine_chest_press": ["lever chest press", "machine chest press"],
    "push_up": ["push-up", "push up"],
    "weighted_dip": ["chest dip", "weighted dip", "triceps dip"],
    "bb_ohp": ["barbell standing military press", "barbell overhead press", "barbell shoulder press"],
    "db_ohp": ["dumbbell standing overhead press", "dumbbell seated shoulder press", "dumbbell shoulder press"],
    "db_lateral_raise": ["dumbbell lateral raise"],
    "cable_lateral_raise": ["cable one arm lateral raise", "cable lateral raise"],
    "tricep_pushdown": ["cable pushdown", "cable triceps pushdown"],
    "overhead_tricep_ext": ["cable overhead triceps extension", "overhead triceps extension"],
    "ez_skullcrusher": ["ez barbell lying triceps extension", "skull crusher"],
    "pull_up": ["pull-up", "pull up"],
    "lat_pulldown": ["cable lat pulldown", "cable pulldown"],
    "bb_row": ["barbell bent over row"],
    "db_single_row": ["dumbbell bent over row", "dumbbell one arm row"],
    "seated_cable_row": ["cable seated row"],
    "chest_supported_row": ["lever t-bar row", "chest supported row"],
    "face_pull": ["cable face pull", "face pull"],
    "rear_delt_fly": ["dumbbell rear delt fly", "dumbbell lying rear lateral raise", "rear delt fly"],
    "bb_shrug": ["barbell shrug"],
    "db_bicep_curl": ["dumbbell biceps curl", "dumbbell bicep curl"],
    "bb_curl": ["ez barbell curl", "barbell curl"],
    "hammer_curl": ["dumbbell hammer curl"],
    "wrist_curl": ["dumbbell wrist curl", "wrist curl"],
    "hanging_leg_raise": ["hanging leg raise"],
    "cable_crunch": ["cable kneeling crunch", "cable crunch"],
}

COMPOUND_HINTS = (
    "squat", "deadlift", "press", "row", "pull-up", "pull up", "pulldown",
    "chin-up", "dip", "lunge", "thrust", "clean", "snatch", "push-up", "push up"
)


def normalize_id(raw: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", raw.lower()).strip("_")


def map_muscle(raw: str | None) -> str:
    if not raw:
        return "CHEST"
    key = raw.lower().strip()
    return MUSCLE_MAP.get(key, "CHEST")


def map_equipment(raw: str | None) -> str:
    if not raw:
        return "MACHINE"
    key = raw.lower().strip()
    return EQUIP_MAP.get(key, "MACHINE")


def build_opengym_catalog(
    cat_dir: Path,
    top_n: int | None = None,
    uploaded_keys: set[str] | None = None,
) -> tuple[dict, list[tuple[str, Path, str]]]:
    ex_dir = cat_dir / "exercises"
    still_dir = cat_dir / "media" / "still"
    clip_dir = cat_dir / "media" / "clip"

    exercises: list[dict] = []
    meta_by_id: dict[str, dict] = {}
    by_norm_name: dict[str, dict] = {}
    media_by_key: dict[str, tuple[str, Path, str]] = {}

    for jp in sorted(ex_dir.glob("*.json")):
        raw = json.loads(jp.read_text(encoding="utf-8"))
        eid = str(raw.get("id") or jp.stem).strip()
        name = str(raw.get("name") or eid).strip()
        # Title-case neatly while keeping abbreviations clean
        display_name = name.title() if name == name.lower() else name
        prim = map_muscle(raw.get("target") or raw.get("bodyPart"))
        secs = []
        for sm in raw.get("secondaryMuscles") or []:
            mapped = map_muscle(str(sm))
            if mapped != prim and mapped not in secs:
                secs.append(mapped)
        eq = map_equipment(raw.get("equipment"))
        lower_name = name.lower()
        is_comp = any(h in lower_name for h in COMPOUND_HINTS)

        still_file = still_dir / f"{eid}.webp"
        clip_file = clip_dir / f"{eid}.mp4"
        media_path = f"media/still/{eid}.webp" if still_file.exists() else None
        video_path = f"media/clip/{eid}.mp4" if clip_file.exists() else None

        if still_file.exists():
            media_by_key[media_path] = (media_path, still_file, "image/webp")
        if clip_file.exists():
            media_by_key[video_path] = (video_path, clip_file, "video/mp4")

        entry = {
            "id": eid,
            "name": display_name,
            "primary_muscle": prim,
            "secondary_muscles": secs,
            "equipment": eq,
            "is_compound": is_comp,
            "is_bodyweight": eq == "BODYWEIGHT",
            "instructions": [str(s).strip() for s in (raw.get("instructions") or []) if str(s).strip()],
            "media_path": media_path,
            "video_path": video_path,
        }
        exercises.append(entry)
        meta_by_id[eid] = {
            "is_female_variant": bool(raw.get("femaleVariant") and str(raw.get("name", "")).lower().startswith("female")),
            "raw_eq": str(raw.get("equipment") or "").lower(),
            "has_both": bool(media_path and video_path),
            "name_len": len(name),
            "has_instructions": len(entry["instructions"]) > 0,
            "uploaded_both": bool(
                uploaded_keys
                and media_path in uploaded_keys
                and video_path in uploaded_keys
            ),
        }
        by_norm_name.setdefault(lower_name, entry)

    # Also emit overlay entries matching GymCoach built-in IDs so built-in lifts instantly get media/video!
    overlays: list[dict] = []
    matched_source_ids: list[str] = []
    for gc_id, terms in BUILTIN_MATCH_TERMS.items():
        matched = None
        for t in terms:
            if t in by_norm_name:
                matched = by_norm_name[t]
                break
        if matched is None:
            for t in terms:
                for lname, cand in by_norm_name.items():
                    if t in lname and cand.get("media_path"):
                        matched = cand
                        break
                if matched is not None:
                    break
        if matched is not None:
            if matched["id"] not in matched_source_ids:
                matched_source_ids.append(matched["id"])
            overlays.append({
                "id": gc_id,
                "name": matched["name"],
                "primary_muscle": matched["primary_muscle"],
                "secondary_muscles": matched["secondary_muscles"],
                "equipment": matched["equipment"],
                "is_compound": matched["is_compound"],
                "is_bodyweight": matched["is_bodyweight"],
                "instructions": matched["instructions"],
                "media_path": matched["media_path"],
                "video_path": matched["video_path"],
            })

    if top_n is not None and top_n > 0:
        selected_ids: list[str] = list(matched_source_ids)
        selected_set = set(selected_ids)
        by_id = {e["id"]: e for e in exercises}

        core_eq = {"BARBELL", "DUMBBELL", "CABLE", "MACHINE", "BODYWEIGHT", "EZ_BAR", "KETTLEBELL"}
        exotic_words = ("band", "roller", "bosu", "stability", "medicine ball", "tire", "sledgehammer", "rope", "female", "v. 2", "v. 3", "(male)", "(female)", "with plate", "olympic")

        def score_entry(e: dict) -> tuple:
            m = meta_by_id[e["id"]]
            lname = e["name"].lower()
            is_exotic = any(w in lname for w in exotic_words)
            return (
                1 if m["has_both"] else 0,
                1 if m["uploaded_both"] else 0,
                1 if m["has_instructions"] else 0,
                1 if not m["is_female_variant"] else 0,
                1 if e["equipment"] in core_eq else 0,
                1 if not is_exotic else 0,
                1 if e["is_compound"] else 0,
                -m["name_len"],
            )

        # Round-robin across muscles for balanced coverage, skipping already selected IDs
        by_muscle: dict[str, list[dict]] = {}
        for e in exercises:
            if e["id"] in selected_set or not meta_by_id[e["id"]]["has_both"]:
                continue
            by_muscle.setdefault(e["primary_muscle"], []).append(e)
        for mlist in by_muscle.values():
            mlist.sort(key=score_entry, reverse=True)

        muscle_order = sorted(by_muscle.keys())
        round_idx = 0
        while len(selected_ids) < top_n:
            added_any = False
            for mkey in muscle_order:
                if len(selected_ids) >= top_n:
                    break
                mlist = by_muscle[mkey]
                if round_idx < len(mlist):
                    cand = mlist[round_idx]
                    selected_ids.append(cand["id"])
                    selected_set.add(cand["id"])
                    added_any = True
            if not added_any:
                break
            round_idx += 1

        exercises = [by_id[eid] for eid in selected_ids if eid in by_id]

    needed_keys: list[str] = []
    seen_keys: set[str] = set()
    for e in overlays + exercises:
        for k in (e.get("media_path"), e.get("video_path")):
            if k and k in media_by_key and k not in seen_keys:
                needed_keys.append(k)
                seen_keys.add(k)

    upload_items = [media_by_key[k] for k in needed_keys]
    all_entries = overlays + exercises
    return {
        "version": 2,
        "source": "opengym",
        "curated_top_n": top_n,
        "count": len(exercises),
        "overlays": len(overlays),
        "exercises": all_entries,
    }, upload_items


def build_generic_catalog(media_dir: Path | None, source_json: Path | None, media_prefix: str) -> tuple[dict, list[tuple[str, Path, str]]]:
    exercises = []
    upload_items: list[tuple[str, Path, str]] = []
    if source_json and source_json.exists():
        raw = json.loads(source_json.read_text(encoding="utf-8"))
        exercises = raw.get("exercises", raw.get("items", [])) if isinstance(raw, dict) else (raw if isinstance(raw, list) else [])

    media_files = {}
    if media_dir and media_dir.exists():
        for p in sorted(media_dir.rglob("*")):
            if p.is_file() and p.suffix.lower() in MEDIA_EXTS:
                rel = p.relative_to(media_dir).as_posix()
                key = f"{media_prefix.strip('/')}/{rel}"
                ctype = mimetypes.guess_type(p.name)[0] or ("image/webp" if p.suffix.lower() == ".webp" else "application/octet-stream")
                upload_items.append((key, p, ctype))
                media_files[normalize_id(p.stem)] = key

    for ex in exercises:
        if not isinstance(ex, dict):
            continue
        eid = normalize_id(str(ex.get("id", "")))
        if eid in media_files and not ex.get("media_path"):
            ex["media_path"] = media_files[eid]

    return {"version": 2, "exercises": exercises}, upload_items


def read_wrangler_token() -> str:
    candidates = [
        Path.home() / "Library" / "Preferences" / ".wrangler" / "config" / "default.toml",
        Path.home() / ".wrangler" / "config" / "default.toml",
    ]
    for path in candidates:
        if path.exists():
            txt = path.read_text(encoding="utf-8")
            m = re.search(r'oauth_token\s*=\s*"([^"]+)"', txt)
            if m:
                return m.group(1)
    raise RuntimeError("Could not find Wrangler oauth_token. Run `npx wrangler login` first.")


def refresh_wrangler_token() -> str:
    subprocess.run(["npx", "--yes", "wrangler", "whoami"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    return read_wrangler_token()


def upload_via_api(
    account_id: str,
    bucket: str,
    items: list[tuple[str, Path, str]],
    workers: int,
    checkpoint_path: Path | None,
    dry_run: bool,
    rate_limit: float = 3.9,
    force_keys: set[str] | None = None,
) -> tuple[int, int, int]:
    done: set[str] = set()
    if checkpoint_path and checkpoint_path.exists():
        done = {line.strip() for line in checkpoint_path.read_text(encoding="utf-8").splitlines() if line.strip()}

    force = force_keys or set()
    pending = [it for it in items if it[0] in force or it[0] not in done]
    skipped = len(items) - len(pending)
    print(f"Total objects: {len(items)} | Already uploaded (checkpoint): {skipped} | Remaining: {len(pending)}")
    if dry_run or not pending:
        for k, f, ct in pending[:10]:
            print(f"[DRY-RUN] PUT {bucket}/{k} ({ct}, {f.stat().st_size}B)")
        if len(pending) > 10:
            print(f"[DRY-RUN] ... and {len(pending) - 10} more")
        return 0, skipped, 0

    token_lock = threading.Lock()
    state = {"token": read_wrangler_token()}
    ckpt_lock = threading.Lock()
    if checkpoint_path:
        checkpoint_path.parent.mkdir(parents=True, exist_ok=True)
    ckpt_fh = open(checkpoint_path, "a", encoding="utf-8") if checkpoint_path else None

    tls = threading.local()

    def get_conn() -> http.client.HTTPSConnection:
        c = getattr(tls, "conn", None)
        if c is None:
            c = http.client.HTTPSConnection("api.cloudflare.com", timeout=60)
            tls.conn = c
        return c

    def reset_conn() -> None:
        c = getattr(tls, "conn", None)
        if c is not None:
            try:
                c.close()
            except Exception:
                pass
            tls.conn = None

    rate_lock = threading.Lock()
    next_slot = {"t": time.monotonic()}
    interval = (1.0 / rate_limit) if rate_limit > 0 else 0.0

    def acquire_rate_slot() -> None:
        if interval <= 0:
            return
        with rate_lock:
            now = time.monotonic()
            wait_for = next_slot["t"] - now
            if wait_for > 0:
                next_slot["t"] += interval
            else:
                next_slot["t"] = now + interval
        if wait_for > 0:
            time.sleep(wait_for)

    def put_one(item: tuple[str, Path, str]) -> tuple[str, bool, str]:
        key, path, content_type = item
        encoded_key = urllib.parse.quote(key, safe="/")
        api_path = f"/client/v4/accounts/{account_id}/r2/buckets/{bucket}/objects/{encoded_key}"
        data = path.read_bytes()
        cache_ctrl = "public, max-age=300" if key == "catalog.json" else "public, max-age=31536000, immutable"

        for attempt in range(8):
            try:
                acquire_rate_slot()
                with token_lock:
                    tok = state["token"]
                headers = {
                    "Authorization": f"Bearer {tok}",
                    "Content-Type": content_type,
                    "Cache-Control": cache_ctrl,
                    "Content-Length": str(len(data)),
                    "Connection": "keep-alive",
                }
                conn = get_conn()
                conn.request("PUT", api_path, body=data, headers=headers)
                resp = conn.getresponse()
                resp_body = resp.read()
                if 200 <= resp.status < 300:
                    return key, True, ""
                if resp.status == 401 and attempt < 5:
                    with token_lock:
                        state["token"] = refresh_wrangler_token()
                    reset_conn()
                    continue
                if resp.status == 429 and attempt < 7:
                    ra = resp.getheader("Retry-After")
                    delay_s = float(ra) if ra and ra.replace(".", "", 1).isdigit() else min(30.0, 2.0 * (attempt + 1))
                    time.sleep(delay_s)
                    reset_conn()
                    continue
                if resp.status in (500, 502, 503, 504) and attempt < 7:
                    time.sleep(min(15.0, 1.0 * (2 ** min(attempt, 4))))
                    reset_conn()
                    continue
                return key, False, f"HTTP {resp.status}: {resp_body[:160].decode(errors='replace')}"
            except Exception as exc:
                reset_conn()
                if attempt < 7:
                    time.sleep(min(15.0, 1.0 * (2 ** min(attempt, 4))))
                    continue
                return key, False, str(exc)
        return key, False, "max retries exceeded"

    uploaded = 0
    failed = 0
    t0 = time.monotonic()
    failures: list[str] = []
    try:
        with ThreadPoolExecutor(max_workers=workers) as ex:
            futs = [ex.submit(put_one, it) for it in pending]
            for idx, fut in enumerate(as_completed(futs), 1):
                key, ok, err = fut.result()
                if ok:
                    uploaded += 1
                    if ckpt_fh is not None:
                        with ckpt_lock:
                            ckpt_fh.write(key + "\n")
                            if uploaded % 25 == 0:
                                ckpt_fh.flush()
                else:
                    failed += 1
                    failures.append(f"{key}: {err}")
                if idx % 200 == 0 or idx == len(pending):
                    elapsed = max(0.01, time.monotonic() - t0)
                    rate = uploaded / elapsed
                    print(f"Progress: {idx}/{len(pending)} | ok={uploaded} failed={failed} | {rate:.1f} obj/s | {elapsed:.1f}s")
    finally:
        if ckpt_fh is not None:
            ckpt_fh.flush()
            ckpt_fh.close()

    if failures:
        print("Sample failures:")
        for line in failures[:10]:
            print(" ", line)
    return uploaded, len(done), failed


def upload_via_wrangler(bucket: str, items: list[tuple[str, Path, str]], dry_run: bool) -> None:
    for key, path, ctype in items:
        cache_ctrl = "public, max-age=300" if key == "catalog.json" else "public, max-age=31536000, immutable"
        cmd = [
            "npx", "wrangler", "r2", "object", "put",
            f"{bucket}/{key}",
            "--file", str(path),
            "--content-type", ctype,
            "--cache-control", cache_ctrl,
            "--remote",
        ]
        if dry_run:
            print("[DRY-RUN]", " ".join(cmd))
        else:
            subprocess.run(cmd, check=True)


def main() -> None:
    parser = argparse.ArgumentParser(description="Sync GymCoach exercise media and catalog.json to Cloudflare R2")
    parser.add_argument("--bucket", required=True, help="Cloudflare R2 bucket name")
    parser.add_argument("--account-id", help="Cloudflare account ID (enables fast parallel REST API upload)")
    parser.add_argument("--opengym-catalogue", type=Path, help="Path to openGym catalogue/ folder")
    parser.add_argument("--media-dir", type=Path, help="Local folder containing media files")
    parser.add_argument("--free-exercise-db", type=Path, help="Optional free-exercise-db exercises.json or catalog.json")
    parser.add_argument("--media-prefix", default="media", help="R2 object prefix for generic media files")
    parser.add_argument("--out", type=Path, default=Path("build_r2/catalog.json"), help="Output catalog.json path")
    parser.add_argument("--checkpoint", type=Path, help="Checkpoint file path for resumable uploads")
    parser.add_argument("--workers", type=int, default=8, help="Parallel upload workers (API mode)")
    parser.add_argument("--rate", type=float, default=3.9, help="Max requests/sec in API mode (Cloudflare REST limit is 4.0/s)")
    parser.add_argument("--top-n", type=int, help="Curate top N important exercises (includes all 48 GymCoach built-in overlays)")
    parser.add_argument("--dry-run", action="store_true", help="Print actions without uploading")
    args = parser.parse_args()

    existing_keys: set[str] = set()
    if args.checkpoint and args.checkpoint.exists():
        existing_keys = {line.strip() for line in args.checkpoint.read_text(encoding="utf-8").splitlines() if line.strip()}

    if args.opengym_catalogue:
        catalog, items = build_opengym_catalog(args.opengym_catalogue, top_n=args.top_n, uploaded_keys=existing_keys)
    else:
        catalog, items = build_generic_catalog(args.media_dir, args.free_exercise_db, args.media_prefix)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(catalog, separators=(",", ":")), encoding="utf-8")
    print(f"Wrote {len(catalog['exercises'])} catalog entries to {args.out} ({args.out.stat().st_size / (1024*1024):.2f} MB)")

    all_items = [("catalog.json", args.out, "application/json")] + items
    if args.account_id:
        uploaded, skipped, failed = upload_via_api(
            args.account_id,
            args.bucket,
            all_items,
            args.workers,
            args.checkpoint,
            args.dry_run,
            args.rate,
            force_keys={"catalog.json"},
        )
        print(f"FINISHED: uploaded={uploaded}, skipped={skipped}, failed={failed}")
        if failed > 0:
            raise SystemExit(1)
    else:
        upload_via_wrangler(args.bucket, all_items, args.dry_run)


if __name__ == "__main__":
    main()
