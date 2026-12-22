#!/usr/bin/env bash
set -euo pipefail

baseline=4b4a252cc311b2d2174ccee75b192036639b4df1
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
runtime=$(realpath -- "${1:?Path to recovery runtime containing server/lib and server/modules}")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/base" "$work/classes" "$work/home"
git -C "$repo" archive "$baseline" kanger/src kanger-data-dumb2/src | tar -x -C "$work/base"
find "$work/base/kanger/src" -name '*.java' -print > "$work/sources"
deps="$runtime/server/lib/*:$runtime/server/modules/*"
storage="$work/base/kanger-data-dumb2/src"
javac -cp "$deps" -sourcepath "$storage" -d "$work/classes" @"$work/sources" \
    "$storage/org/kanger/storage/dumb2/adapter/RuleAdapter.java" \
    "$storage/org/kanger/storage/dumb2/adapter/CauseStructuralAdapter.java" \
    "$here/StorageBoundaryProbe.java"
(cd "$work" && java -Duser.home="$work/home" -cp "$work/classes:$deps" org.kanger.StorageBoundaryProbe)
