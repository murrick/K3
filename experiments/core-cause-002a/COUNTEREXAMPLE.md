# CORE-CAUSE-002a — Cause identity counterexample

Core: 4b4a252cc311b2d2174ccee75b192036639b4df1.
Parent checkpoint: 7f2540f6adba288d5eb70729b8ff37d9aabd71e5.

```less
!@x (r(x,2) || r(1,x)) -> p(1);
!r(1,2);
```

The two native branch reductions register the same conclusion with the same
Rule and the same single donor. Their bindings are x=1 and x=2. Reversing the
disjuncts reverses branch order and preserves both applications. Treating
identity as Rule plus donor list loses one application even with an ordered
list. This violates retention of detected distinct full bindings.

The runner compiles exact Core sources, then overlays a temporary Linker
with read-only tracing immediately after setProduced/setSolves on the normal
route. It compares all other output byte-for-byte against the uninstrumented
execution. The assertions check both actual production registrations, not
candidate observations from TerminalSupportCapture.

Use JDK 21 and Python 3. From the experimental checkout:
```bash
R=/home/murray/Projects/K3/recovery/DMZ-REV-009-NATIVE-OPINION-EVOLUTION-2026-12-21
bash experiments/core-cause-002a/reproduce.sh "$R/runtime"
```

Stopped before modifying production code. This counterexample establishes
the need for an application discriminator beyond Rule and donors. It does
not establish which minimal discriminator suffices for all supported
native routes, nor that retaining any particular binding representation
is safe across commit, rollback and reopen.
