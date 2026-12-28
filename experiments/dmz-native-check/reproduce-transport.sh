#!/usr/bin/env bash
# Reproduce the transport-specific qualification without changing the historical oracle.
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
baseline=2198ab94826d660dad01d5d9e8275588bb7e9eaf
legacy_oracle=d9d4edd7586e4134e5e3b7f6c805f73956f90e63
dest=$(realpath -m "${1:?Usage: bash reproduce-transport.sh OUTPUT_DIRECTORY}")
mkdir -p "$dest"
[[ ! -e "$dest/baseline" && ! -e "$dest/candidate" ]] || { echo 'Choose a fresh evidence directory' >&2; exit 2; }
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/base" "$work/classes" "$work/home"
git -C "$repo" archive "$baseline" kanger/src experiments/dmz-native-check | tar -x -C "$work/base"
find "$work/base/kanger/src" -name '*.java' -print > "$work/sources"
javac -encoding UTF-8 -d "$work/classes" @"$work/sources" "$work/base/experiments/dmz-native-check/"*.java
git -C "$repo" show "$legacy_oracle:experiments/dmz-native-check/qualify-opinions.py" > "$work/qualify-opinions.py"
export DMZ_COLLECT_FAILURES=1
baseline_status=0
candidate_status=0
(cd "$work"; python3 "$work/qualify-opinions.py" "$dest/baseline" java -Duser.home="$work/home" -cp "$work/classes" org.kanger.NativeCheckConsole) > "$dest/baseline.log" 2>&1 || baseline_status=$?
bash "$here/run.sh" automate-historical "$dest/candidate" > "$dest/candidate.log" 2>&1 || candidate_status=$?
# The two inherited exceptions remain failures in both runs. A new failure,
# changed oracle, incomplete execution, or different output blocks qualification.
expected="OPINIONS QUALIFICATION FAIL cases=61 failures=['cut-opposite', 'cut-residual-path']"
for log in "$dest/baseline.log" "$dest/candidate.log"; do
    grep -Fx 'NATIVE DIFFERENCES []' "$log"
    grep -Fx "$expected" "$log"
done
[[ $baseline_status == 1 && $candidate_status == 1 ]]
python3 "$here/compare-transports.py" "$dest/baseline" "$dest/candidate" | tee "$dest/comparison.log"
