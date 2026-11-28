#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
codesign --force --deep --sign - GripDrop.app || true
hdiutil create -volname "GRIPDROP" -srcfolder GripDrop.app -ov -format UDZO GripDrop.dmg
echo "Created $(pwd)/GripDrop.dmg"
