#!/usr/bin/env python3
"""
Extract a Minecraft sound by its registry/event id and estimate the semitone offset that
tunes it so a note block at note=12 plays it at F#4 (the reference pitch vanilla note-block
instruments use). Drop the printed offset into the mod's config "semitones" field.

How it works:
  1. Resolves the sound EVENT id (e.g. minecraft:block.amethyst_block.step) to the .ogg files
     it references, via the vanilla sounds.json. (A sound event maps to one or more sound file
     paths; we analyze each variant.)
  2. Locates each .ogg in the launcher asset store using assets/indexes/<version>.json
     (hash-named objects under assets/objects/<2-char>/<hash>).
  3. Estimates the fundamental frequency and prints the offset to F#4.

This is a calibration aid, not part of the mod runtime. Percussive break sounds have no clean
fundamental; treat their output as a starting point and fine-tune by ear against a harp note
block.

Dependencies: numpy, soundfile (libsndfile with Ogg/Vorbis support). See tools/README or the
top-level README for install instructions.
"""

import argparse
import glob
import json
import math
import os
import sys
from pathlib import Path

try:
    import numpy as np
    import soundfile as sf
except ImportError as e:
    sys.exit(
        f"Missing dependency: {e.name}.\n"
        "Run this tool via the wrapper, which sets up its own environment automatically:\n"
        "  tools/analyze-sound.sh <sound-event-id>\n"
        "Or, to run this script directly, install into a virtualenv: "
        "`python3 -m venv .venv && .venv/bin/pip install numpy soundfile`, "
        "then run `.venv/bin/python tools/analyze_sound.py ...`."
    )

# F#4 -- the note-block reference pitch (note=12 => pitch multiplier 1.0 on a tuned instrument).
FSHARP4_HZ = 369.994


def candidate_assets_dirs() -> list[Path]:
    """
    Asset directories to try, in priority order. Includes both the vanilla launcher's
    location and the Fabric Loom dev cache, since a mod developer's assets usually live in
    the latter (downloaded by Loom's `downloadAssets` task), not the launcher.
    """
    home = Path.home()
    dirs: list[Path] = []

    # Vanilla launcher, per OS.
    if sys.platform == "darwin":
        dirs.append(home / "Library" / "Application Support" / "minecraft" / "assets")
    elif os.name == "nt":
        dirs.append(Path(os.environ.get("APPDATA", home)) / ".minecraft" / "assets")
    else:
        dirs.append(home / ".minecraft" / "assets")

    # Fabric Loom dev cache (Gradle).
    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", home / ".gradle"))
    dirs.append(gradle_home / "caches" / "fabric-loom" / "assets")

    return dirs


def default_assets_dir() -> Path:
    """First candidate dir that actually has an indexes/ folder, else the first candidate."""
    candidates = candidate_assets_dirs()
    for d in candidates:
        if (d / "indexes").is_dir():
            return d
    return candidates[0]


def pick_index(assets_dir: Path, version: str | None) -> Path:
    indexes = assets_dir / "indexes"
    if not indexes.is_dir():
        searched = "\n".join(f"  - {d}" for d in candidate_assets_dirs())
        sys.exit(
            f"No indexes dir at {indexes}.\n"
            "Pass --assets to point at your Minecraft assets folder. Locations checked by default:\n"
            f"{searched}\n"
            "For a Fabric dev setup, run `./gradlew downloadAssets` first to populate the Loom cache."
        )
    if version:
        candidate = indexes / f"{version}.json"
        if not candidate.is_file():
            sys.exit(f"No index {candidate}. Available: {[p.stem for p in indexes.glob('*.json')]}")
        return candidate
    # Newest by mtime if no version given.
    candidates = sorted(indexes.glob("*.json"), key=lambda p: p.stat().st_mtime, reverse=True)
    if not candidates:
        sys.exit(f"No index files in {indexes}.")
    return candidates[0]


def load_sounds_json(index: dict, objects_dir: Path) -> dict:
    """Find and parse minecraft/sounds.json from the asset index."""
    objects = index["objects"]
    entry = objects.get("minecraft/sounds.json")
    if entry is None:
        sys.exit("Index has no minecraft/sounds.json; cannot resolve sound events to files.")
    path = object_path(objects_dir, entry["hash"])
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


def object_path(objects_dir: Path, h: str) -> Path:
    return objects_dir / h[:2] / h


def event_to_sound_paths(sounds_json: dict, event_id: str) -> list[str]:
    """
    Resolve a sound EVENT id to its .ogg resource paths (without extension/namespace),
    e.g. 'block.amethyst_block.step' -> ['block/amethyst_block/step1', ...].
    """
    key = event_id.split(":", 1)[-1]  # drop 'minecraft:' namespace if present
    entry = sounds_json.get(key)
    if entry is None:
        sys.exit(f"Sound event '{key}' not found in sounds.json.")
    paths = []
    for sound in entry.get("sounds", []):
        name = sound["name"] if isinstance(sound, dict) else sound
        name = name.split(":", 1)[-1]  # strip namespace
        paths.append(name)
    if not paths:
        sys.exit(f"Sound event '{key}' references no sound files.")
    return paths


def extract_ogg(index: dict, objects_dir: Path, sound_path: str, out_dir: Path) -> Path | None:
    """Copy the hash-named object for minecraft/sounds/<sound_path>.ogg into out_dir."""
    asset_key = f"minecraft/sounds/{sound_path}.ogg"
    entry = index["objects"].get(asset_key)
    if entry is None:
        print(f"  ! no asset for {asset_key}", file=sys.stderr)
        return None
    src = object_path(objects_dir, entry["hash"])
    if not src.is_file():
        print(f"  ! object missing on disk: {src}", file=sys.stderr)
        return None
    out_dir.mkdir(parents=True, exist_ok=True)
    dest = out_dir / (sound_path.replace("/", "_") + ".ogg")
    dest.write_bytes(src.read_bytes())
    return dest


def estimate_fundamental_hz(path: Path) -> float | None:
    """
    Estimate fundamental frequency via autocorrelation on the loudest window.
    Robust-ish for tonal sounds; unreliable for pure noise/percussion (caller is warned).
    """
    data, rate = sf.read(str(path), dtype="float64", always_2d=True)
    mono = data.mean(axis=1)
    if mono.size == 0:
        return None

    # Analyze the highest-energy ~0.25s window.
    win = min(int(rate * 0.25), mono.size)
    if win < 64:
        win = mono.size
    energy = np.convolve(mono ** 2, np.ones(win), mode="valid")
    start = int(np.argmax(energy)) if energy.size else 0
    seg = mono[start:start + win]
    seg = seg - seg.mean()
    if not np.any(seg):
        return None
    seg *= np.hanning(seg.size)

    corr = np.correlate(seg, seg, mode="full")[seg.size - 1:]
    # Search lag range for ~50 Hz..2000 Hz.
    min_lag = max(int(rate / 2000), 1)
    max_lag = min(int(rate / 50), corr.size - 1)
    if max_lag <= min_lag:
        return None
    lag = int(np.argmax(corr[min_lag:max_lag])) + min_lag
    if lag <= 0:
        return None
    return rate / lag


def semitones_to_fsharp4(freq_hz: float) -> float:
    return 12.0 * math.log2(FSHARP4_HZ / freq_hz)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("sound_id", help="Sound event id, e.g. minecraft:block.amethyst_block.step")
    parser.add_argument("--assets", type=Path, default=default_assets_dir(),
                        help=f"Minecraft assets dir (default: {default_assets_dir()})")
    parser.add_argument("--version", help="Asset index version (default: newest .json in indexes/)")
    parser.add_argument("--out", type=Path, default=Path(".tmp/sounds"),
                        help="Where to copy extracted .ogg files (default: .tmp/sounds)")
    args = parser.parse_args()

    index_path = pick_index(args.assets, args.version)
    objects_dir = args.assets / "objects"
    print(f"Using asset index: {index_path.name}")

    with open(index_path, "r", encoding="utf-8") as f:
        index = json.load(f)

    sounds_json = load_sounds_json(index, objects_dir)
    sound_paths = event_to_sound_paths(sounds_json, args.sound_id)

    print(f"Event '{args.sound_id}' -> {len(sound_paths)} file(s).")
    freqs = []
    for sp in sound_paths:
        dest = extract_ogg(index, objects_dir, sp, args.out)
        if dest is None:
            continue
        freq = estimate_fundamental_hz(dest)
        if freq is None:
            print(f"  {sp}: could not estimate pitch (likely noise/percussion).")
            continue
        offset = semitones_to_fsharp4(freq)
        freqs.append(freq)
        print(f"  {sp}: ~{freq:6.1f} Hz  ->  semitones to F#4: {offset:+.2f}")

    if freqs:
        median = float(np.median(freqs))
        offset = semitones_to_fsharp4(median)
        print()
        print(f"Median fundamental: ~{median:.1f} Hz")
        print(f"Suggested config \"semitones\": {offset:+.2f}")
    else:
        print("\nNo pitch estimate available; tune by ear.")


if __name__ == "__main__":
    main()
