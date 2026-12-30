#!/usr/bin/env python3
"""Compare uninterrupted and resumed console matrix traversal."""
import pathlib
import re
import subprocess
import sys


def fixture(pairs):
    rules = " ".join(
        f"!@x a{i}(x)->p(x); !@x a{i}(x)->~p(x);" for i in range(pairs)
    )
    seeds = " ".join(f"!$u a{i}(u);" for i in range(pairs))
    return f"an\n{rules}\n.\ndmz\n{seeds}\n.\nstep\nan\n.\nlimits 4 100 4\n"


def invoke(name, scene):
    (output / (name + ".in")).write_text(scene)
    result = subprocess.run(command, input=scene, text=True, capture_output=True, check=True)
    (output / (name + ".log")).write_text(result.stdout)
    assert "ERROR " not in result.stdout, name
    return result.stdout.splitlines()


def history(lines):
    return [line for line in lines if line.startswith(("STATE ", "GENESIS ", "OPINION ", "policy="))]


def combinations(lines):
    return [line for line in lines if line.startswith("NATIVE COMBINATION ")]


def check_pauses(lines, budget, terminal="SATURATED"):
    pauses = [i for i, line in enumerate(lines) if line.startswith("LIMIT traversal budget ")]
    assert pauses and all(lines[i + 1] == "PENDING" for i in pauses), pauses
    assert all(f"visits={budget} " in lines[i] for i in pauses), pauses
    saturated = [i for i, line in enumerate(lines) if line.startswith(("SATURATED", "QUIESCENT"))]
    assert saturated and saturated[0] > pauses[-1], "false saturation before traversal completed"
    assert lines[saturated[0]].startswith(terminal), lines[saturated[0]]
    return len(pauses)


output = pathlib.Path(sys.argv[1])
output.mkdir(parents=True, exist_ok=True)
command = sys.argv[2:]
summary = "opinions\nhistory\nexit\n"
for pairs, budget in ((2, 1), (4, 3), (6, 7)):
    source = fixture(pairs)
    unlimited = invoke(f"budget-{pairs}-unlimited", "options traversal-budget 0\n" + source + "run\n" + summary)
    resumed = invoke(f"budget-{pairs}-resumed", f"options traversal-budget {budget}\n" + source + "run\nstep\n" * 300 + summary)
    count = check_pauses(resumed, budget)
    assert history(unlimited) == history(resumed), pairs
    assert combinations(unlimited) == combinations(resumed), pairs
    assert len(combinations(resumed)) == 2 ** pairs, pairs
    assert "policy=causal checks=4 plans=0" in resumed, pairs
    assert sum(line.startswith("STATE #") for line in resumed) == 4, pairs
    print(f"BUDGET {pairs} pairs PASS pauses={count} compositions={2 ** pairs} checks=4 opinions=4")

# Pause just after the DFS begins, then change the receiving An and disable
# the budget. The started plan must still complete in the original empty An.
pinned = invoke("pinned-receiver", "options\noptions traversal-budget 1\n" + fixture(2) + "step\n"
                "an\n!@x p(x)->new_an(x);\n.\noptions traversal-budget 0\n"
                "step\nhistory\nreset\noptions\nexit\n")
assert pinned.count("traversal-budget=100000") == 2
assert any(line.startswith("LIMIT traversal budget visits=1 ") for line in pinned)
edges = [line for line in pinned if line.startswith("GENESIS #1 ->") and " compose native " in line]
assert len(edges) == 4 and all(line.endswith("An= X=") for line in edges), edges
assert not any("!new_an(" in line for line in pinned), pinned
print("PINNED AN/X, DISABLE ON RESUME AND RESET PASS")
# Recursive passes can allocate different physical IDs in fresh receiving
# Minds. Compare every genesis edge in order after removing pass-local IDs.
recursive = "an\n!@x a(x)->p(x); !@x a(x)->~p(x);\n.\ndmz\n!$u a(u); !z(1);\n.\n"
unlimited = invoke("recursive-unlimited", "options traversal-budget 0\n" + recursive + "run\n" + summary)
resumed = invoke("recursive-resumed", "options traversal-budget 1\n" + recursive + "run\n" * 60 + summary)
terminal = next(line for line in unlimited if line.startswith(("SATURATED", "QUIESCENT")))
pauses = check_pauses(resumed, 1, terminal)
normalize = re.compile(r"(compose native )\[.*?\](?= An=)")
assert [normalize.sub(r"\1[]", line) for line in history(unlimited)] == [
    normalize.sub(r"\1[]", line) for line in history(resumed)
]
assert sum(" compose native " in line for line in history(resumed)) > 2
print(f"RECURSION AND GENESIS PASS pauses={pauses}")
print("WC_NATIVE_TRAVERSAL_BUDGET_PASS")
