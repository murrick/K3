# CORE-CAUSE-002 — storage boundary

Baseline: 4b4a252cc311b2d2174ccee75b192036639b4df1.
Status: stopped for architecture approval before changing the persistent contract.
The experimental checkout contains diagnostic code only.

Use JDK 21. From the experimental checkout:
```bash
R=/home/murray/Projects/K3/recovery/DMZ-REV-009-NATIVE-OPINION-EVOLUTION-2026-12-21
bash experiments/core-cause-002/reproduce.sh "$R/runtime"
bash /home/murray/Projects/K3/recovery/CORE-CAUSE-001/reproduce.sh "$R"
```

The first probe builds exact Core and the exact DUMB2 Rule/Cause adapters.
It uses the original codec to round-trip a native same-rule grouped fixture and
demonstrates identical encodings for two explicit, distinct donor partitions.
This is a codec test in an isolated Mind. It does not claim a database reopen test
or that Linker schedules the two artificial partitions as exclusive histories.
It also checks an existing recursive public projection and records the result
for a dependent production.

History: b65e2ad9 (2020-08-28) had a recursive next set copied from the donor's
causes. Its pack/apply omitted next. d92cd428 (2020-10-06) replaced copied
recursion with lookup of the donor and traversal of its own causes.
Neither mechanism records the boundary of one joint application.

Rule-v2 persists a flat list of Cause-v1, each with rule and donor.
The legacy byte stream also persists only those edge fields. Repeated detection
can be represented exactly only if the existing Cause contract records the
compatible group boundary. Representing it in runtime only cannot meet the
requested storage round trip. A versioned change to the existing Rule/Cause
representation and explicit legacy semantics need design approval.
