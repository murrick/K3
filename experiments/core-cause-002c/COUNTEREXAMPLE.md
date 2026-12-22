# CORE-CAUSE-002c — quantified donor reference

Core baseline: 4b4a252cc311b2d2174ccee75b192036639b4df1.
Parent checkpoint: 8ddfa23d07cc95038c693710e3c8f31d52eb2230.
Production code untouched.

```less
!@a $u rel(a,u);
!@v rel(1,v) -> hit(v);
!@v hit(v) -> out(v);
```

The existing partial Linker finds the quantified assertion Rule #0 as the
donor of the new dependent production. The source is not a materialized
atom. A canonical rule reference to #0 resolves, but its original Domain
as a Solve, a base projection, and a concrete rel(1,u[1]) Solve all fail
under Cause.getDonor(). Native packCauses also drops each attempted edge
when tested on a detached Rule copy. The materialized out-to-hit causal
link is resolvable, but the recursive path ends at hit.

This evidence concerns donor reachability, not the identity of branches,
bindings or UDF calculations. The trace is taken after the native partial
production was registered. No extra inference or materialization of the
donor was performed. The runner compares traced and untraced output after
removing trace records.

The separate UDF probe uses the same constant-function pattern as
KangerFactorySafetyRunner. It examines generated records before and after
redefinition and CHECK, and separates query truth from materialization.
No UDF lifecycle behavior was changed.

JDK 21 and Python 3:
```bash
R=/home/murray/Projects/K3/recovery/DMZ-REV-009-NATIVE-OPINION-EVOLUTION-2026-12-21
bash experiments/core-cause-002c/reproduce.sh "$R/runtime"
```
From the recovery copy pass the repository path as the second argument.
