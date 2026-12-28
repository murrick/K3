#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
version=3.7.2
commit="$(git rev-parse HEAD)"
git diff --quiet HEAD
artifact="target/kanger3-baseline-${version}.jar"
test -f "$artifact"
destination="$root/target/core-release"
mkdir -p "$destination"
stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT
cp "$artifact" "$stage/kanger-core-${version}.jar"
cp LICENSE release-manifest.yaml "WHAT'S-NEW-${version}.md" "$stage/"
printf '%s\n' "$commit" > "$stage/SOURCE_COMMIT"
(
    cd "$stage"
    sha256sum -- * > SHA256SUMS
    zip -q "$stage/kanger-core-${version}.zip" ./*
)
mv "$stage/kanger-core-${version}.zip" "$destination/"
(
    cd "$destination"
    sha256sum "kanger-core-${version}.zip" > SHA256SUMS
)
