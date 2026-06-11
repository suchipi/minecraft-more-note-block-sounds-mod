#!/usr/bin/env bash
#
# Extract a Minecraft sound by its event id and print the "semitones" offset that tunes it to
# F#4 for use in the mod config.
#
# Usage:
#   tools/analyze-sound.sh <sound-event-id> [--assets <dir>] [--version <ver>] [--out <dir>]
#
# Examples:
#   tools/analyze-sound.sh minecraft:block.amethyst_block.step
#   tools/analyze-sound.sh minecraft:block.bone_block.break --version 26.1.1
#
# Dependencies are managed automatically: on first run this creates a private Python virtual
# environment under tools/.venv and installs numpy + soundfile into it (system Python is left
# untouched, so this works on PEP 668 "externally managed" Pythons like Homebrew's). Later runs
# reuse the venv. Requires python3 with the venv module (standard on macOS/Linux).
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VENV_DIR="${SCRIPT_DIR}/.venv"
VENV_PY="${VENV_DIR}/bin/python"
SCRIPT="${SCRIPT_DIR}/analyze_sound.py"

if [ "$#" -lt 1 ]; then
	echo "Usage: $0 <sound-event-id> [--assets <dir>] [--version <ver>] [--out <dir>]" >&2
	echo "Example: $0 minecraft:block.amethyst_block.step" >&2
	exit 1
fi

# Pick a bootstrap python3.
if ! command -v python3 >/dev/null 2>&1; then
	echo "error: python3 not found on PATH. Install Python 3 and retry." >&2
	exit 1
fi

# True if the venv exists and already has the deps importable (fast path / self-heal check).
venv_ready() {
	[ -x "$VENV_PY" ] && "$VENV_PY" -c "import numpy, soundfile" >/dev/null 2>&1
}

if ! venv_ready; then
	echo "Setting up Python environment in ${VENV_DIR} (first run only)..." >&2
	if [ ! -x "$VENV_PY" ]; then
		if ! python3 -m venv "$VENV_DIR"; then
			echo "error: failed to create virtualenv at ${VENV_DIR}." >&2
			echo "Your python3 may be missing the venv module (Debian/Ubuntu: apt install python3-venv)." >&2
			exit 1
		fi
	fi
	# Installing into the venv is allowed even when system Python is externally managed.
	"$VENV_PY" -m pip install --quiet --upgrade pip >/dev/null 2>&1 || true
	if ! "$VENV_PY" -m pip install --quiet numpy soundfile; then
		echo "error: failed to install numpy + soundfile into ${VENV_DIR}." >&2
		echo "Check your network connection, then retry. To start over, delete ${VENV_DIR}." >&2
		exit 1
	fi
	if ! venv_ready; then
		echo "error: dependencies installed but still not importable. Delete ${VENV_DIR} and retry." >&2
		exit 1
	fi
fi

exec "$VENV_PY" "$SCRIPT" "$@"
