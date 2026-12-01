#!/usr/bin/env bash
# Build only; this never installs a module or alters the tablet.
set -euo pipefail
cd "$(dirname "$0")"
./build.sh
stage=build/magisk-stage
rm -rf "$stage"
mkdir -p "$stage/bin"
cp magisk/module.prop magisk/service.sh magisk/customize.sh "$stage/"
cp build/keymap "$stage/bin/keymap"
chmod 0755 "$stage/service.sh" "$stage/bin/keymap"
rm -f build/s8-keymap-magisk.zip
(cd "$stage" && zip -q -X -r ../s8-keymap-magisk.zip module.prop service.sh customize.sh bin)
echo "Built build/s8-keymap-magisk.zip (not installed)"
