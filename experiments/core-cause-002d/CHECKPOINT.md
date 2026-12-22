# CORE-CAUSE-002d — canonical logical donors

Baseline 4b4a252cc311b2d2174ccee75b192036639b4df1.
Parent checkpoint 881faa933d1c59549de07745223378c467f23e3d.

A new Cause associates one basis Rule and an unordered, idempotent group of
canonical donor Rule references. Donors resolve through the current Mind.
Ordinary reductions resolve the closed literals while the concrete rotation is
still live. Partial reductions use their existing BranchApplication donor
Rules. The receiving production remains canonical and merges alternative
causes through the existing transaction-local inference view. Duplicate support
registration does not enqueue a new production. Retraction still performs
native recomputation, and cleanup tests every donor of each group.

DUMB2 Rule-v3 writes native groups as Cause-v2. Rule-v1 and Rule-v2 remain
readable. Their legacy Solve edges remain distinguishable in the new schema,
with no attempt to infer former joint groups. Explicit native CHECK can
rebuild current support where the existing CHECK contract publishes its
working state. Reopen-round-trip tests use a newly created disposable DUMB2
continuum. There is no automatic conversion of user databases.
The legacy binary Cause stream uses a negative marker for native groups and
still reads ordinary legacy edges.

Public Console, JSON and native proof projections retain grouped donors.
Singleton JSON causes retain the existing donor/causes fields. A joint cause
exposes a donors array. The compatibility single-donor accessor returns null
if the group is not a singleton.

Qualification uses org.kanger.GroupedCauseRunner and GroupedCauseTest. Run
offline Maven with JDK 21:
```bash
mvn -o -Dtest=GroupedCauseTest,RuleAdapterTest,ContextRuntimeLifecycleTest,MixedLayoutContextTest -Dsurefire.failIfNoSpecifiedTests=false -Dexec.skip=true test
```

CauseBenchmark uses the C05 alternative-conjunction fixture. Run its main on
the baseline and candidate classpaths with the same JVM settings:
`java -Xms128m -Xmx512m ... org.kanger.CauseBenchmark 32`.
Heap deltas are rough post-GC estimates. They are not peak or retained-size
measurements. RestoreBaselineProbe separately compares native reassertion of a
removed quantified declaration with the same initial storage fixture.

Known baseline behavior: dropping and restoring a concrete gate reconstructs
the dependent chain. Reasserting the quantified declaration itself after
deletion is accepted in the comparison fixture but does not restore the
chain in that operation. This experiment does not redesign the assertion
working set or the UDF invalidation lifecycle.
