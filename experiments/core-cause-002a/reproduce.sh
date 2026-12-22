#!/usr/bin/env bash
set -euo pipefail

baseline=4b4a252cc311b2d2174ccee75b192036639b4df1
here=$(cd -- "$(dirname -- "$0")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
runtime=$(realpath -- "${1:?Path to recovery runtime containing server/lib}")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/base" "$work/classes" "$work/trace" "$work/home"
git -C "$repo" archive "$baseline" kanger/src | tar -x -C "$work/base"
find "$work/base/kanger/src" -name '*.java' -print > "$work/sources"
deps="$runtime/server/lib/*"
javac -cp "$deps" -d "$work/classes" @"$work/sources" "$here/BindingIdentityProbe.java"
baseline_cp="$work/classes:$deps"
linker="$work/base/kanger/src/org/kanger/Linker.java"
python3 "$here/instrument.py" "$linker"
javac -cp "$baseline_cp" -d "$work/trace" "$linker"
(cd "$work" && java -Duser.home="$work/home" -cp "$baseline_cp" org.kanger.BindingIdentityProbe) > "$work/plain.log"
(cd "$work" && java -Duser.home="$work/home" -cp "$work/trace:$baseline_cp" org.kanger.BindingIdentityProbe) > "$work/trace.log"
sed '/^REGISTER /d' "$work/trace.log" | diff -u "$work/plain.log" -
cat "$work/trace.log"
python3 - "$work/trace.log" <<'PY'
import pathlib
import re
import sys

log = pathlib.Path(sys.argv[1]).read_text()
cases = [c for c in log.split("FIXTURE ") if c]
assert len(cases) == 2, log
for case in cases:
    registrations = re.findall(
        r"^REGISTER rule=#(\d+) branch=(\d+) binding=\[(.*?)\] "
        r"donors=\[(.*?)\] conclusion=(.*)$", case, re.M
    )
    assert len(registrations) == 2, case
    assert {row[1] for row in registrations} == {"0", "1"}, case
    assert len({tuple(row[2].split(", ")) for row in registrations}) == 2, case
    assert {row[3] for row in registrations} == {"!r(1.0,2.0);"}, case
    assert len({(row[0], row[3], row[4]) for row in registrations}) == 1, case
print("CAUSE IDENTITY COUNTEREXAMPLE PASS (2/2 permutations)")
PY
