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
javac -cp "$deps" -d "$work/classes" @"$work/sources" "$here/GuardProbe.java" "$here/BindingIdentityProbe.java" "$here/DonorEdgeProbe.java"
baseline_cp="$work/classes:$deps"
linker="$work/base/kanger/src/org/kanger/Linker.java"
python3 "$here/instrument.py" "$linker"
javac -cp "$baseline_cp" -d "$work/trace" "$linker"
for probe in GuardProbe BindingIdentityProbe; do
    (cd "$work" && java -Duser.home="$work/home" -cp "$baseline_cp" "org.kanger.$probe") > "$work/$probe.plain"
    (cd "$work" && java -Duser.home="$work/home" -cp "$work/trace:$baseline_cp" "org.kanger.$probe") > "$work/$probe.trace"
    sed '/^REGISTER /d' "$work/$probe.trace" | diff -u "$work/$probe.plain" -
    cat "$work/$probe.trace"
done
python3 - "$work" <<'PY'
import pathlib
import re
import sys
root = pathlib.Path(sys.argv[1])
pattern = re.compile(r'^REGISTER rule=#(\d+) branch=(\d+) binding=\[(.*?)\] donors=\[(.*?)\] conclusion=(.*)$', re.M)
guards = (root / "GuardProbe.trace").read_text().split("FIXTURE reversed=")[1:]
assert len(guards) == 2, guards
for fixture, order in zip(guards, [("0", "1"), ("1", "0")]):
    phases = fixture.split("PHASE ")[1:]
    assert len(phases) == 4, phases
    f, g = order
    for phase, expected in zip(phases, [{f,g}, {g}, {f}, set()]):
        rows = pattern.findall(phase)
        assert len(rows) == len(expected) and {r[1] for r in rows} == expected, phase
        for rule, branch, bindings, donors, result in rows:
            assert (rule, bindings, donors, result) == ("0", "#1=1.0", "!r(1.0);", "!p(1.0);"), phase
dedupe = (root / "BindingIdentityProbe.trace").read_text().split("DEDUPE ")[1:]
assert len(dedupe) == 2, dedupe
for fixture in dedupe:
    rows = pattern.findall(fixture)
    assert len(rows) == 2 and {r[2] for r in rows} == {"#1=1.0", "#1=2.0"}, fixture
    assert {r[3] for r in rows} == {"!r(1.0,2.0);"} and "edges=1" in fixture, fixture
print("QUALIFIED: 8 guarded phases and 2 positive deduplication cases")
PY

(cd "$work" && java -Duser.home="$work/home" -cp "$baseline_cp" org.kanger.DonorEdgeProbe \
    '!@x (a(x) && b(x)) -> p(x); !a(1); !b(1);' \
    '!@x (b(x) && a(x)) -> p(x); !a(1); !b(1);' \
    '!@x @y (r(x,y) && r(y,x)) -> p(1); !r(1,1);' \
    '!@x (a(x) && b(x)) -> p(x); !a(1); !~p(1);' \
    '!@a $u rel(a,u); !@v rel(1,v) -> hit(v);') | sed -nE '/^FIXTURE|^accepted|^GENERATED|^  DONOR|^  CAUSE/p'
