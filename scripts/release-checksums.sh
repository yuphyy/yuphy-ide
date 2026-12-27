#!/usr/bin/env bash
# Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
# The release job runs on Linux after collecting the three platform builds and packing the sources.
set -euo pipefail
version=$1
[[ $version =~ ^[0-9]+[.][0-9]+[.][0-9]+$ ]]
cd "$2"
archives=("yuphy-$version-linux-x64.tar.gz" "yuphy-$version-mac-arm64.tar.gz" "yuphy-$version-windows-x64.zip")
files=("${archives[@]}" "yuphy-ide-$version.tgz" yuphy.exe)
shopt -s nullglob
entries=(*)
if [[ ${#entries[@]} != 8 ]]; then
  echo "Expected five packages and three platform checksums" >&2
  exit 1
fi
for name in "${files[@]}" "${archives[@]/%/.sha256}"; do
  if [[ ! -f $name || ! -s $name || -L $name ]]; then
    echo "Missing or invalid release file: $name" >&2
    exit 1
  fi
done
# Read only the expected files. A checksum from another runner cannot choose a path.
for name in "${archives[@]}"; do
  actual=$(sha256sum -- "$name")
  expected=$(<"$name.sha256")
  if [[ ${expected/ \*/  } != "$actual" ]]; then
    echo "Archive checksum mismatch: $name" >&2
    exit 1
  fi
done
sha256sum -- "${files[@]}" > SHA256SUMS
sha256sum --strict --check SHA256SUMS
