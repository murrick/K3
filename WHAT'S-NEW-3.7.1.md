# KANGER Core 3.7.1

This maintenance version corrects Rule binding identity, CHECK closure, witness
scope, and the attribution of native productions to their actual donors.

- Rule deduplication distinguishes different bindings and preserves alpha-equivalent assertions.
- CHECK rebuilds conjunction projections and preserves the transactional distinction between primary and generated rules.
- A dependent existential witness is identified by its compiled declaration and ordered environment. The same environment supports joins across rules, while separate environments do not establish a common witness.
- Native Cause retains the matching donor even when a production and its donor share no arguments. Independent supports survive CHECK and can be withdrawn separately.
- A DUMB semantic integrity failure reports `STORAGE_SEMANTIC_CORRUPTION` and leaves the workspace usable.

DUMB uses format `0x0104`. Earlier experimental databases receive
`STORAGE_FORMAT_INCOMPATIBLE`. Recreate them from their primary assertions.

Unpack the Core distribution and run `java -jar kanger-core-3.7.1.jar -S`.
The distribution includes Console, memory mode, DUMB and the bundled UDF
runtime. `SOURCE_COMMIT` identifies the build source and `SHA256SUMS`
verifies the package contents.
