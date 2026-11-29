#!/usr/bin/env bash
set -euo pipefail
VENV_DIR="$HOME/Library/Application Support/GripDrop/venv"
PY_BIN=""
for cand in /opt/homebrew/bin/python3 /usr/local/bin/python3 /Library/Frameworks/Python.framework/Versions/Current/bin/python3 "$(command -v python3 || true)"; do
  if [ -n "$cand" ] && [ -x "$cand" ]; then
    PY_BIN="$cand"
    break
  fi
done
if [ -z "$PY_BIN" ]; then
  echo "Python 3 not found. Install Python 3 from https://www.python.org/downloads/macos/ or 'brew install python@3.12'"
  exit 1
fi
mkdir -p "$(dirname "$VENV_DIR")"
"$PY_BIN" -m venv "$VENV_DIR"
"$VENV_DIR/bin/pip" install --upgrade pip
"$VENV_DIR/bin/pip" install "mediapipe>=0.10.14" "opencv-python>=4.9.0" "websockets>=12.0"
echo "Camera gesture dependencies installed into: $VENV_DIR"
