#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build
"${CC:-cc}" -std=c99 -Wall -Wextra -Werror test_mapping.c -o build/test_mapping
build/test_mapping
if command -v zig >/dev/null 2>&1; then
  zig_cmd=(zig)
elif command -v nix >/dev/null 2>&1; then
  zig_cmd=(nix --extra-experimental-features 'nix-command flakes' shell nixpkgs#zig --command zig)
else
  echo 'Install Zig or Nix to cross-compile the Android ARM64 binaries.' >&2
  exit 1
fi
for src in keymap capture_test; do
  "${zig_cmd[@]}" cc -target aarch64-linux-musl -static -O2 -std=c11 -Wall -Wextra -Werror "$src.c" -o "build/$src"
done
echo 'Built build/{keymap,capture_test}'
