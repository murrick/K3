#!/usr/bin/env bash
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
core=${1:-HEAD}
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes" "$work/home"
git -C "$repo" archive "$core" kanger/src | tar -x -C "$work"
find "$work/kanger/src" -name '*.java' > "$work/sources"
javac -encoding UTF-8 -d "$work/classes" @"$work/sources" "$here/IdentityProbe.java"
cd "$work"
java -Duser.home="$work/home" -cp "$work/classes" org.kanger.IdentityProbe
