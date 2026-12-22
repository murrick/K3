# CORE-CAUSE-002b — dynamic guard identity

Core baseline 4b4a252cc311b2d2174ccee75b192036639b4df1.
Parent checkpoint 9242194df2b19f54262001c6a315782e2cd3b74d.
No production edits.

```less
!@x ((r(x) && f(x) = 1) || (r(x) && g(x) = 1)) -> p(1);
!r(1);
```

The functions are installed with the native dynamic Operation API, using the
constant-function fixture pattern from KangerFactorySafetyRunner. Fresh
temporary Minds use the same source rule and donor with different function
definitions. With both guards true, Linker registers both branches with x=1
and the very same donor Solve. Setting f to 0 leaves only the g branch and
setting g to 0 leaves only the f branch. Setting both to 0 yields no production.
Reversing the disjuncts flips branch indices, not guard dependencies.

The trace is inserted in a temporary build immediately after normal production
registration. It does not collect matches as though they were complete
productions. Non-trace output is compared byte-for-byte to the plain build.
The pure logical 002a control remains a valid deduplication case: no additional
calculated premise affects either application.

This is evidence about conditions of validity under native calculation.
It does not qualify existing in-place UDF redefinition/retraction, persistence,
dependent-witness identities or all backward paths. It does not propose that
different branch indices alone must imply different causes. What is lost is the
distinct dependency of each alternative on its executable condition.

Run with JDK 21 and Python 3:
```bash
R=/home/murray/Projects/K3/recovery/DMZ-REV-009-NATIVE-OPINION-EVOLUTION-2026-12-21
bash experiments/core-cause-002b/reproduce.sh "$R/runtime"
```
From the recovery copy pass the local repository path as the second argument.
