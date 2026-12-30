#!/usr/bin/env python3
"""Require equal input and semantic traces; only local Mind address labels may differ."""
from pathlib import Path
import re
import sys

# D/P labels describe native input/product ownership. Preserve both the role
# and a one-to-one mapping between concrete owner IDs within every CHECK.
address = re.compile(r"\b([DP])@(\d+)\b")
check = re.compile(r"^D .* CHECK physical T\d+$")


def same_log(old, new):
    pairs = {}
    reverse = {}
    a, b = old.splitlines(keepends=True), new.splitlines(keepends=True)
    assert len(a) == len(b), "line count"
    for number, (x, y) in enumerate(zip(a, b), 1):
        if check.match(x.rstrip("\r\n")):
            pairs.clear()
            reverse.clear()
        assert address.sub(r"\1@MIND", x) == address.sub(r"\1@MIND", y), (number, x, y)
        for (role_x, i), (role_y, j) in zip(address.findall(x), address.findall(y)):
            assert role_x == role_y, (number, x, y)
            # Same address must remain the same owner even across donor and pair lines.
            assert pairs.setdefault(i, j) == j and reverse.setdefault(j, i) == i, (number, x, y)
            # Monotone allocation keeps the ordering of distinct input floors.
            assert all((int(k) < int(i)) == (int(v) < int(j)) for k, v in pairs.items()), (number, x, y)


def compare(base, candidate):
    files = sorted(base.glob("*.input"))
    assert len(files) == 61, f"expected 61 inputs, got {len(files)}"
    assert {p.name for p in files} == {p.name for p in candidate.glob("*.input")}
    assert {p.name for p in base.glob("*.log")} == {p.name for p in candidate.glob("*.log")} == {p.with_suffix('.log').name for p in files}
    exact = 0
    for source in files:
        assert source.read_bytes() == (candidate / source.name).read_bytes(), source.name
        left = source.with_suffix(".log").read_bytes()
        right = (candidate / source.with_suffix(".log").name).read_bytes()
        if left == right:
            exact += 1
        try:
            same_log(left.decode("utf-8"), right.decode("utf-8"))
        except AssertionError as error:
            raise AssertionError(f"{source.stem}: {error}") from error
    print(f"PASS input={len(files)}/{len(files)} exact-output={exact}/{len(files)} "
          f"owner-mapped-output={len(files)}/{len(files)}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Usage: compare-transports.py BASELINE_DIR CANDIDATE_DIR")
    compare(Path(sys.argv[1]), Path(sys.argv[2]))
