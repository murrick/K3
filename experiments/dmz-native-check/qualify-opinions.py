#!/usr/bin/env python3
"""Exercise the actual MVP console. Input and output of each case are retained."""
from pathlib import Path
import os
import re
import subprocess
import sys

repo = Path(__file__).resolve().parent
output = Path(sys.argv[1]).resolve()
output.mkdir(parents=True, exist_ok=True)
command = sys.argv[2:] or ["bash", str(repo / "run.sh")]
scenes = 0
collect = os.getenv("DMZ_COLLECT_FAILURES") == "1"
failures = []


def rules(*items):
    return "".join(f"!@x {a} -> {b};" for a, b in items)


def facts(*items):
    return "".join(f"!{a}(1);" for a in items)


def block(name, text):
    return f"{name}\n{text}\n.\n"


def survey(name, text, expect=None):
    global scenes
    stream = text + "opinions\nhistory\nexit\n"
    report = subprocess.run(command, input=stream, text=True, capture_output=True,
                            timeout=90, check=True).stdout
    (output / (name + ".input")).write_text(stream)
    (output / (name + ".log")).write_text(report)
    assert "ERROR " not in report, (name, report)
    try:
        if expect:
            expect(report)
        print(f"PASS {name}")
    except AssertionError:
        if not collect:
            raise
        failures.append(name)
        print(f"FAIL {name}")
    scenes += 1
    return report


def answers(report):
    return re.findall(r"^ANSWER #\d+ (true|false|UNKNOWN)", report, re.M)


def has(*strings):
    def assert_strings(report):
        for string in strings:
            assert string in report, (string, report)
    return assert_strings


def count_value(value, other=None):
    def assertion(report):
        result = answers(report)
        assert result.count("true") == value, result
        if other is not None:
            assert len(result) == other, result
    return assertion


qst = rules(("q(x)", "s(x)"), ("s(x)", "t(x)"))
both = rules(("q(x)", "s(x)"), ("q(x)", "~s(x)"), ("s(x)", "t(x)"), ("~s(x)", "~t(x)"))
cycle = qst + rules(("s(x)", "u(x)"), ("~s(x)", "~u(x)"))
manual = {
    "12": (both, facts("q", "z")),
    "13a": (both, facts("q", "s", "z")),
    "13b": (both, facts("q", "s", "t", "z")),
    "14": (rules(("q(x)", "s(x)"), ("q(x)", "~s(x)"), ("s(x)", "t(x)"), ("~s(x)", "t(x)"), ("q(x)", "~t(x)")), facts("q", "z")),
    "14a": (rules(("q(x)", "s(x)"), ("q(x)", "~s(x)"), ("s(x)", "t(x)"), ("~s(x)", "t(x)")), facts("q", "z")),
    "14c": (qst + rules(("q(x)", "~t(x)")), facts("q", "z")),
    "14d": (qst, facts("q", "~t", "z")),
    "15a": (qst, facts("q", "s", "z")),
    "15b": (qst, facts("~s", "~t", "z")),
    "16a": (qst, facts("q", "s", "t", "z")),
    "16b": (qst, facts("~q", "~s", "~t", "z")),
    "17": (qst + rules(("s(x)", "u(x)")), facts("q", "~t", "z")),
    "18a": (rules(("(~s(x) && u(x))", "hit(x)")), facts("~s", "~t", "u", "z")),
    "18b": (rules(("(~s(x) && u(x))", "hit(x)")), facts("~s", "~t", "z")),
    "19": (cycle, facts("~s", "~t", "u", "z")),
    "20a": (cycle, facts("s", "~t", "~u", "~q", "z")),
    "20b": (cycle, facts("~s", "~t", "z")),
    "21a": (cycle, facts("~s", "~t", "u", "~q", "z")),
    "21b": (cycle, facts("~s", "~t", "~u", "~q", "z")),
    "22": (cycle, facts("s", "u", "~t", "~q", "z")),
    "23a": (cycle, facts("t", "s", "u", "~q", "z")),
    "23b": (cycle, facts("~t", "u", "~q", "z")),
    "24a": (cycle, facts("s", "u", "~q", "z")),
    "24b": (cycle, facts("~s", "~t", "~q", "z")),
}
expected = {
    "12": ("s ~s t ~t", 2), "13a": ("t ~q ~s", 2), "13b": ("~q ~s", 2),
    "14": ("s ~s ~t", 1), "14a": ("s ~s t", 1), "14c": ("~t s t ~s", 2),
    "14d": ("~s s", 1), "15a": ("t", 0), "15b": ("~q", 0), "16a": ("", 0),
    "16b": ("", 0), "17": ("~s s u", 1), "18a": ("hit", 0), "18b": ("", 0),
    "19": ("s ~u ~q", 2), "20a": ("~s u", 2), "20b": ("~u ~q", 0),
    "21a": ("s ~u", 2), "21b": ("", 0), "22": ("t ~s", 2), "23a": ("", 0),
    "23b": ("s ~s", 1), "24a": ("t", 0), "24b": ("~u", 0),
}
order_disagreements = []
for number, (an, dmz) in manual.items():
    text = block("an", an) + block("dmz", dmz)
    report = survey("exp" + number, text + "step\n")
    products = sorted(re.findall(r"!(~?\w+)\(1\.0\);",
                                 re.search(r"^P \[(.*?)\] Solutions=", report, re.M).group(1)))
    pairs = len(re.findall(r"^PAIR ", report, re.M))
    want, count = expected[number]
    if (products, pairs) != (sorted(want.split()), count):
        order_disagreements.append((number, products, pairs, want, count))

survey("common-and-alternative", block("an", rules(("(a(x) && b(x))", "p(x)"), ("d(x)", "p(x)"),
       ("(a(x) && c(x))", "~p(x)"))) + block("dmz", facts("a", "b", "c", "d")) + "step\n",
       has("joint=2", "joint=1", "AREA !p(1.0);", "AREA !~p(1.0);", "DONOR !a(1.0);"))
survey("compatible-marked", block("an", both) + block("dmz", facts("q", "z")) + "step\n",
       has("AREA !t(1.0); includes=[!t(1.0);, !s(1.0);, !q(1.0);]"))
def actual_donor_no_cut(report):
    has("AREA !p(1.0); includes=[!p(1.0);, !t(1.0);, !a(1.0);] cut=[]",
        "AREA !~t(1.0); includes=[!~t(1.0);, !~p(1.0);, !c(1.0);] cut=[]",
        "RESIDUE D=[] P=[] cut=[]", "2 pairs")(report)
    assert "CUT-DONOR" not in report, report

survey("cut-opposite", block("an", rules(("a(x)", "t(x)"), ("t(x)", "p(x)"), ("c(x)", "~p(x)")))
       + block("dmz", facts("a", "c")) + "step\n", actual_donor_no_cut)
survey("dependent-unsupported", block("an", "!@a $u rel(a,u);") + "step\n",
       has("UNSUPPORTED dependent witness", "checks=0"))
survey("limits-and-resume", block("an", rules(("a(x)", "p(x)"), ("a(x)", "~p(x)")))
       + block("dmz", facts("a")) + "limits 1 4 20\nrun\nlimits 20 4 20\n"
       + block("an", "") + "run\n", has("LIMIT CHECK count", "SATURATED", "COMBINATION"))
survey("repeat-exact", block("an", rules(("a(x)", "p(x)"))) + block("dmz", facts("a"))
       + "run\nopinions\nrun\n", has("checks=2 plans=0", "SATURATED"))
survey("cyclic-development", block("an", cycle) + block("dmz", facts("~s", "~t", "u", "~q", "z"))
       + "limits 30 16 70\nrun\n", has("SEPARATED", "COMBINATION", "REPEAT exact CHECK", "SATURATED"))
survey("mixed-fixed", block("an", rules(("a(x)", "p(x)"), ("c(x)", "~p(x)"), ("p(x)", "t(x)")))
       + block("x", facts("~t")) + block("dmz", facts("a", "c", "p"))
       + "step\nstep\nrun\n", has("PAIR FIXED", "PAIR CROSS", "REPEAT exact CHECK SEPARATED", "SATURATED"))
survey("native-order-before", block("an", facts("~t") + rules(("p(x)", "t(x)"), ("c(x)", "~p(x)")))
       + block("dmz", facts("p", "c")) + "step\n", has("PAIR FIXED"))
after = survey("native-order-after", block("an", rules(("p(x)", "t(x)"), ("c(x)", "~p(x)")) + facts("~t"))
       + block("dmz", facts("p", "c")) + "step\n", has("PAIR CROSS"))
assert "PAIR FIXED" not in after, after

survey("mixed-internal-cross", block("an", rules(("q(x)", "s(x)"), ("q(x)", "~s(x)"), ("a(x)", "p(x)")))
       + block("dmz", facts("q", "a", "~p")) + "step\n",
       has("PAIR INTERNAL", "PAIR CROSS", "3 pairs"))
survey("three-pairs", block("an", rules(("seed(x)", "p(x)"), ("seed(x)", "~p(x)"),
       ("seed(x)", "b(x)"), ("seed(x)", "~b(x)"), ("seed(x)", "z(x)"), ("seed(x)", "~z(x)")))
       + block("x", facts("seed")) + "step\n" + block("an", rules(("(p(x) && b(x) && z(x))", "hit(x)")))
       + "run\nask ?hit(1);\n", count_value(1, 8))

survey("dedup-genesis", block("an", rules(("p(x)", "r(x)")))
       + block("opinion", facts("p")) + block("opinion", facts("p", "r")) + "run\nask ?r(1);\n",
       count_value(1, 1))
survey("resume-unsupported-matrix", block("an", rules(("a(x)", "p(x)"), ("a(x)", "~p(x)")))
       + block("dmz", facts("a")) + "step\n" + block("an", "!@a $u rel(a,u);")
       + "run\n" + block("an", "") + "run\n",
       has("QUIESCENT unsupported pending matrices", "COMBINATION", "SATURATED"))
survey("fixed-duplicate-membership", block("x", facts("p", "fixed")) + block("dmz", facts("p"))
       + "step\n" + block("x", "") + block("an", rules(("p(x)", "hit(x)")))
       + "run\nask ?hit(1);\n", count_value(1, 1))

source = rules(("seedp(x)", "p(x)"), ("seedp(x)", "~p(x)"),
               ("seedb(x)", "b(x)"), ("seedb(x)", "~b(x)"))
survey("independent-pairs", block("an", source) + block("x", facts("seedp", "seedb"))
       + "step\n" + block("an", rules(("(p(x) && b(x))", "hit(x)")))
       + "run\nask ?hit(1);\n", count_value(1, 4))
survey("no-subset-absorption", block("opinion", facts("p")) + block("opinion", facts("p", "r"))
       + "step\n" + block("an", facts("~r") + rules(("p(x)", "hit(x)")))
       + "run\nask ?hit(1);\n", count_value(1, 1))
survey("rev009a-copy", block("opinion", facts("p")) + block("opinion", facts("p", "~q"))
       + "step\n" + block("an", rules(("p(x)", "q(x)"), ("p(x)", "r(x)")))
       + "run\n" + block("an", rules(("r(x)", "s(x)"))) + "run\nask ?s(1);\n",
       count_value(2, 3))

def combinations(report):
    result = {}
    for roots, contents in re.findall(r"^COMBINATION \[(.*?)\] -> #\d+ \[(.*?)\]", report, re.M):
        get = lambda fragment: frozenset(re.findall(r"!(~?\w+)\(1\.0\);", fragment))
        result[get(roots)] = get(contents)
    return result


def distribution(all_choices, with_u, *requirements):
    def assert_distribution(report):
        result = combinations(report)
        assert len(result) == all_choices, result
        assert {k for k, v in result.items() if "u" in v} == set(map(frozenset, with_u)), result
        has(*requirements)(report)
    return assert_distribution


exp25_an, exp25_dmz = manual["17"]
initial = block("an", exp25_an) + block("dmz", exp25_dmz) + "run\nopinions\n"
independent = block("an", manual["18a"][0]) + "run\nask ?hit(1);\nopinions\n"
later = block("an", rules(("~s(x)", "result(x)"))) + "run\nask ?result(1);\nask ?~u(1);\n"
for where in ("an", "x"):
    boundary = block("an", facts("~u")) if where == "an" else block("an", "") + block("x", facts("~u"))
    clear = "" if where == "an" else block("x", "")
    report = survey("exp025-fixed-" + where, initial + independent + boundary + "run\nopinions\n" + clear + later,
                    distribution(2, [("s",)], "EXCLUDED fixed boundary", "RESIDUAL INCLUDE !u", "RESIDUAL OMIT !u"))
    assert answers(report) == ["UNKNOWN", "UNKNOWN", "true", "UNKNOWN"], report
    states = [frozenset(re.findall(r"!(~?\w+)\(1\.0\);", line)) for line in report.splitlines()
              if line.startswith("OPINION #")]
    assert states[:2] == [frozenset(("q", "s", "t", "u", "z")), frozenset(("~q", "~s", "~t", "z"))], states
    assert states[-1] == frozenset(("~q", "~s", "~t", "z", "result")), states

authored = survey("exp025-authored-t3", block("an", exp25_an) + block("dmz", exp25_dmz + facts("u"))
                  + "run\n" + independent, distribution(2, [("s",), ("~s",)], "RESIDUE D="))
assert answers(authored).count("true") == 1, authored
history = survey("exp025-historical-t3", initial + block("an", rules(("q(x)", "b(x)"), ("q(x)", "~b(x)")))
                 + "step\n" + block("an", "") + "run\n", has("GENESIS"))
assert all("u" in combinations(history)[frozenset((sign,))] for sign in ("b", "~b")), history

base = rules(("q(x)", "s(x)"), ("c(x)", "~s(x)"))
pair = rules(("h(x)", "b(x)"), ("j(x)", "~b(x)"))
joined = rules(("(s(x) && b(x))", "u(x)"), ("(~s(x) && ~b(x))", "u(x)"))
inputs = facts("q", "c", "z", "h", "j", "a")
for name, extra, choices, expected_u in [
    ("positive", rules(("s(x)", "u(x)")), 2, [("s",)]),
    ("negative", rules(("~s(x)", "u(x)")), 2, [("~s",)]),
    ("or", rules(("s(x)", "u(x)"), ("~s(x)", "u(x)")), 2, [("s",), ("~s",)]),
    ("and-opposites", rules(("(s(x) && ~s(x))", "u(x)")), 2, []),
    ("independent", rules(("z(x)", "u(x)")), 2, [("s",), ("~s",)]),
    ("dependent-or-independent", rules(("s(x)", "u(x)"), ("z(x)", "u(x)")), 2, [("s",), ("~s",)]),
    ("transitive", rules(("s(x)", "v(x)"), ("v(x)", "u(x)")), 2, [("s",)]),
    ("cycle", rules(("s(x)", "v(x)"), ("v(x)", "u(x)"), ("u(x)", "v(x)")), 2, [("s",)]),
    ("s-and-b", pair + rules(("(s(x) && b(x))", "u(x)")), 4, [("s", "b")]),
    ("s-and-not-b", pair + rules(("(s(x) && ~b(x))", "u(x)")), 4, [("s", "~b")]),
    ("s-or-b", pair + rules(("s(x)", "u(x)"), ("b(x)", "u(x)")), 4, [("s", "b"), ("s", "~b"), ("~s", "b")]),
    ("joint-or", pair + joined, 4, [("s", "b"), ("~s", "~b")]),
]:
    report = survey("residue-" + name, block("an", base + extra) + block("dmz", inputs) + "step\n"
                    + block("an", "") + "run\n", distribution(choices, expected_u, "RESIDUAL GROUPS !u"))
    if name == "cycle":
        assert "CYCLE #" in report, report
    if name == "and-opposites":
        assert "required=[!~s(1.0);, !s(1.0);]" in report, report

survey("joint-or-reordered", block("an", rules(("j(x)", "~b(x)"), ("h(x)", "b(x)"),
       ("c(x)", "~s(x)"), ("q(x)", "s(x)"), ("(~b(x) && ~s(x))", "u(x)"), ("(b(x) && s(x))", "u(x)")))
       + block("dmz", facts("a", "j", "h", "z", "c", "q")) + "step\n" + block("an", "") + "run\n",
       distribution(4, [("s", "b"), ("~s", "~b")]))
def actual_donor_residue(report):
    distribution(3, [("~t", "~p")], "RESIDUAL GROUPS !u", "RESIDUAL INCLUDE !u")(report)
    assert "CUT-DONOR" not in report, report
    assert "AREA !~t(1.0); includes=[!~t(1.0);, !~p(1.0);, !c(1.0);] cut=[]" in report, report

survey("cut-residual-path", block("an", rules(("a(x)", "t(x)"), ("t(x)", "p(x)"), ("c(x)", "~p(x)"), ("~t(x)", "u(x)")))
       + block("dmz", inputs) + "step\n" + block("an", "") + "run\n", actual_donor_residue)

# Genuine antipodal donor: the actual Cause, not a reconstruction from the
# conflicting literals, reaches the opposite sign in the same live CHECK.
survey("cut-opposite-native", block("an", rules(("~p(x)", "p(x)"))) + block("dmz", facts("~p"))
       + "step\n" + block("an", "") + "run\n",
       distribution(2, [], "PAIR CROSS", "CUT-DONOR", "AREA !p(1.0); includes=[!p(1.0);] cut=[!~p(1.0);]"))
# A whole AND group is missing one donor in the selected positive area;
# its descendant cannot be inherited as grounded residual production.
survey("cut-residual-path-native", block("an", rules(("(~p(x) && a(x))", "p(x)"), ("p(x)", "u(x)")))
       + block("dmz", facts("~p", "a")) + "step\n" + block("an", "") + "run\n",
       distribution(3, [], "CUT-DONOR", "joint=2", "RESIDUAL GROUPS !u", "RESIDUAL OMIT !u",
                    "AREA !p(1.0); includes=[!p(1.0);, !a(1.0);] cut=[!~p(1.0);]"))
survey("u-in-d-and-p", block("an", rules(("s(x)", "u(x)"))) + block("dmz", facts("s", "~u"))
       + "step\n" + block("an", "") + "run\n", has("PAIR CROSS", "COMBINATION", "SATURATED"))

print("NATIVE DIFFERENCES", order_disagreements)
if failures:
    print("OPINIONS QUALIFICATION FAIL cases=" + str(scenes) + " failures=" + str(failures))
    sys.exit(1)
print("OPINIONS QUALIFICATION PASS cases=" + str(scenes))
