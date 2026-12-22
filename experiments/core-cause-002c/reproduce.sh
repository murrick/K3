#!/usr/bin/env bash
set -euo pipefail

baseline=4b4a252cc311b2d2174ccee75b192036639b4df1
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "${2:-$here}" rev-parse --show-toplevel)
runtime=$(realpath -- "${1:?Path to recovery runtime containing server/lib}")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/base" "$work/classes" "$work/trace" "$work/home"
git -C "$repo" archive "$baseline" kanger/src | tar -x -C "$work/base"
find "$work/base/kanger/src" -name '*.java' -print > "$work/sources"
deps="$runtime/server/lib/*"
javac -cp "$deps" -d "$work/classes" @"$work/sources" "$here/WitnessCauseProbe.java" "$here/UdfLifecycleProbe.java"
baseline_cp="$work/classes:$deps"
linker="$work/base/kanger/src/org/kanger/Linker.java"
python3 "$here/instrument.py" "$linker"
javac -cp "$baseline_cp" -d "$work/trace" "$linker"
(cd "$work" && java -Duser.home="$work/home" -cp "$baseline_cp" org.kanger.WitnessCauseProbe) > "$work/plain"
(cd "$work" && java -Duser.home="$work/home" -cp "$work/trace:$baseline_cp" org.kanger.WitnessCauseProbe) > "$work/traced"
sed '/^TRACE /d' "$work/traced" | diff -u "$work/plain" -
test "$(grep -c '^TRACE SOLVE .* resolved=null$' "$work/traced")" = 3
test "$(grep -c '^TRACE CLEANUP edges-after=0$' "$work/traced")" = 3
grep -q '^TRACE ACTUAL #0 stored=false rule-ref=true$' "$work/traced"
cat "$work/traced"
(cd "$work" && java -Duser.home="$work/home" -cp "$baseline_cp" org.kanger.UdfLifecycleProbe)
