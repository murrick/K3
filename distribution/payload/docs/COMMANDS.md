# KANGER 3.8.0 — Command Processor Manual (development)

This manual describes the canonical command processor in the KANGER 3.8.0 development distribution (integrated DMZ-MVP-004 baseline). It does not announce a release of 3.8.0. Published Core 3.7.2 has its own version-local command surface. It is the reference for command grammar, command-side lifecycle semantics, diagnostics, and the canonical `status` projection.

For installation, update, account provisioning, and host configuration, see `../README.md`. For Browser UI navigation and the TECH panel, see `UI_CONSOLE.md`.

The running command registry and parser are authoritative for accepted syntax. The built-in `help` command is generated from that same registry. Registered compatibility forms may be omitted from help.

**Reading the examples.** Lines beginning with `: ` use the actual Console prompt and are operator input; the lines below are captured standalone Console output (JDK 21, integrated 3.8.0 with the predicate inspection correction). Startup banners, duplicate input echoes and blank lines are omitted. An explicit abbreviation marker denotes omitted output; `<working-directory>` replaces the test root. Runtime IDs, paths, UUIDs, revisions and row order may differ in your own session. Blocks marked as grammar or output schemas are not runnable input. Use disposable storage for examples.

### Choose the correct console

| Surface | Execution and scope |
| --- | --- |
| Standalone Developer Console (`bin/kanger-console -S`) | Core, canonical commands, DUMB2 Context federation, experimental ordered whole-source `dmz` with exact revision pins. |
| Browser Dialogue / Server | Shared canonical grammar and Server-owned execution. Explicit `dmz` has no Server transport binding; syntax recognition does not imply execution support. |
| Native CHECK Console (`bash experiments/dmz-native-check/run.sh`, repository checkout, JDK 21) | Separate in-memory DMZ-MVP-004 witness experiment: block input `an`, `x`, `dmz`, `step`, `run`, `opinions`, `history`, `ask`, `limits`, `options traversal-budget N`. These are **not** canonical product commands. See `experiments/dmz-native-check/README.md` in the source repository. |

A plain `dmz` block and a named-source `dmz Q@1 ...` are different operations. The witness qualification of the native experiment does not upgrade the ordered named-source profile or the Browser transport. Native `LIMIT`/`PENDING` supports continuation in the same session; product DMZ `PARTIAL` requires a fresh explicit invocation.

---

## 1. Command processor model

The Console accepts two kinds of input:

1. **KANGER language expressions** — lines whose first non-space character is one of `!`, `?`, `+`, `-`, or `=`. These are sent to the logical processor as Core language, not parsed as Console commands.
2. **Console commands** — lifecycle, navigation, inspection, persistence, source, and diagnostic operations described in this manual.

The command parser performs lexical and grammar canonicalization. Runtime existence checks, storage/source legality, transaction preconditions, and semantic qualification are enforced by the corresponding runtime boundaries after parsing.

### 1.1 Prefix resolution

Command families and their keywords share a minimum-unique-prefix namespace.

- An exact spelling wins over a prefix interpretation.
- An unambiguous prefix is accepted.
- An ambiguous prefix is rejected rather than guessed.
- Extra arguments are rejected.
- Missing required arguments are rejected.
- Numeric ids and indexes must be non-negative integers.

The spellings `transaction start`, `trans sta` and `start` all identify the canonical transaction-start operation when the abbreviations are unambiguous. Here is a disposable session excerpt:

```text
: trans sta
Transaction level 1 (1)

: rollback
SUCCESS: Transaction rolled back
Transaction level 0 (0)

: start
Transaction level 1 (3)

: rollback
SUCCESS: Transaction rolled back
Transaction level 0 (0)
```

Do not depend on an abbreviation that could become ambiguous when the command surface grows. Customer automation should prefer the complete canonical spelling.

### 1.2 Canonical aliases

The following short top-level aliases are intentionally supported (grammar mapping, not input):

```text
start       -> transaction start
commit      -> transaction commit
rollback    -> transaction rollback
squash      -> transaction squash

use <name>      -> storage use <name>
close           -> storage close
drop <name>     -> storage drop <name>
reindex <name>  -> storage reindex <name>
```

### 1.3 Confirmation boundary

The Console asks for explicit confirmation before these destructive or overwrite operations (and before `ctx publish` collapses open user transactions):

- `erase`;
- `storage drop <name>` / `drop <name>`;
- `delete <source>`;
- `put <source>` when the named source already exists.

Transaction rollback and storage reindex are not routed through this confirmation dialogue; their lifecycle preconditions are enforced directly by the runtime.

---

## 2. Quick command map

| Area | Canonical syntax | Purpose |
| --- | --- | --- |
| Rules | `rule`, `rule <id>`, `rule all`, `rule produced`, `rule base`, `rule level [<n>]`, `rule tree <id>`, `rule structure <id>`, `rule comment ...` | Inspect rule state, provenance, and comments |
| Functions | `functions`, `function <id>`, `function source <id>` | Inspect registered functions and source |
| Predicates | `predicates`, `predicate <id|name>` | List predicates, inspect assertions for a selected predicate |
| Values | `values`, `values order <field> [asc|desc] [, ...]` | Inspect and order the last Values rowset |
| Solutions | `solutions`, `solution <id>`, `solution tree <id>` | Inspect complete solutions and proof trees |
| Hypotheses | `when`, `when accept <index>` | Inspect or accept a hypothesis from the current rowset |
| Transactions | `transaction`, `transaction start|commit|rollback|squash` | Inspect and manage explicit user transaction levels |
| Sources | `get [<source>]`, `put <source>`, `delete [<source>]` | List/load/save/delete server-side source files |
| Storage | `storage`, `storage use|close|drop|reindex ...` | Inspect and manage persistent storage |
| Context federation | `ctx`, `ctx connect|disconnect|switch|publish|fork|rules|version|explain ...`, `ctx ask <locator> <query-or-command...>`, `ctx <locator> <query...>` | Inspect/manage working topology, revision history, fork, query and explain |
| Ordered DMZ (standalone) | `dmz <name>@<revision> <query> [from=<name>@<revision> ...] [<limit>=<value> ...]` | Explicit pinned-source query, not native witness runtime |
| Saved opinions | `ctx opinions [<locator> [tree [<N>]]]`, `ctx values [<locator>]`, `ctx solves [<locator>]`, `ctx when [<locator>]`, `ctx dmz explain` | Inspect saved results, source evidence and diagnostics |
| Status | `status [core [objects|transaction|levels]|storage|session|runtime]` | Cheap canonical product telemetry |
| Session | `options`, `options timezone [<zoneId>]`, `options optimize ...`, `help`, `quit` | Inspect or change session settings and optimizations, show help, or end the session |
| Workspace | `erase` | Clear the current workspace through qualified runtime semantics |

---

## 3. Rules

### `rule`

Shows the current primary rule context. The following RULE examples share the fixture from §20.1; execute the fixture through its first query, before rolling back.

```text
: rule
Rule 001: !@x a(x)->b(x);
Rule 000 B: !a(1);

: rules
Rule 001: !@x a(x)->b(x);
Rule 000 B: !a(1);
```

`rule` and `rules` are synonymous, including the bare form: both list primary rules. Use the explicit modifier `all` to include produced rules.

### `rule <id>`

Shows one rule by runtime rule id.

```text
: rule 2
Rule 002 GB: !b(1.0);
```

The id is an infrastructure/runtime id, not a line number in a source file.

### `rule all`

Shows the complete current rule collection.

```text
: rule all
Rule 002 GB: !b(1.0);
Rule 001: !@x a(x)->b(x);
Rule 000 B: !a(1);
```

### `rule produced`

Shows the produced/derived rule collection for the current logical state.

```text
: rule produced
Rule 002 GB: !b(1.0);
```

### `rule base`

Lists visible assertions, including generated assertions, excluding compound declarations. `rules base` is equivalent. This is not just the primary rule list.

```text
: rule base
Rule 2: !b(1.0); 6 GB
Rule 0: !a(1.0); 1 B
```

### `rule structure <id>`

Shows the compiled internal rule structure. Use `rule tree <id>` instead for the saved inference causes.

```text
: rule structure 1
--- Rule 001: !@x a(x)->b(x);
?a(#1);
!b(#1);
```

### `rule level [<n>]`

Groups rules by published user transaction level, or restricts the projection to one level.

```text
: rule level
--- Rules for transaction level 1 (1)
Rule 002 GB: !b(1.0);
Rule 001: !@x a(x)->b(x);
Rule 000 B: !a(1);
 --- Rules for transaction level 0 (0)
No rules selected

: rule level 1
--- Rules for transaction level 1 (1)
Rule 002 GB: !b(1.0);
Rule 001: !@x a(x)->b(x);
Rule 000 B: !a(1);
```

The level is a user transaction level `U0`, `U1`, ...; it is not a storage generation number.

### `rule tree <id>`

Shows provenance/proof structure for a rule.

```text
: rule tree 2
Rule 2: !b(1.0); 6 GB
Rule: !@x a(x)->b(x); 1 
Cause: !a(1.0); 1 B
```

### `rule comment <id>`

Reads the comment associated with one rule.

### `rule comment <id> <text...>`

Sets the rule comment text. This is a state-changing command.

```text
: rule comment 0 demo
Rule 000 comment:
demo

: rule comment 0
Rule 000 comment:
demo
```

---

## 4. Functions

### `functions`

Lists the current function collection. In a workspace without registered functions:

```text
: functions
No functions defined
```

### `function <id>`

Shows one function by id.

### `function source <id>`

Shows the source associated with one function.

`function show ...` is intentionally not canonical syntax.

---

## 5. Predicates

### `predicates`

Lists predicates known in the semantic context.

### `predicate <id|name>`

Shows assertions for one selected predicate, by runtime ID or name. In the §20.1 fixture:

```text
: predicates
Predicate 001: b(1);
Predicate 000: a(1);

: predicate b
Predicate b(1) :
	006 002: !b(1.0); 6 GB
```

### Compatibility only

The retired BASE command group is not part of canonical Help. The parser still accepts historical spellings `base`, `base predicates`, `base predicate <id|name>`, and `base tree <statement-id>` for compatibility; do not use them in new examples, automation or UI actions.

Use `rule base` for assertions, `predicates` / `predicate <id|name>` for predicate inspection, and `rule tree <id>` for provenance.

---

## 6. Values

`Values` is the tabular projection of substitutions produced by the most recently processed logical operation. It is not itself the proof graph and may be empty even when other diagnostic material exists.

### `values`

Shows the complete current Values rowset using its default ordering.

### `values order <field> [asc|desc] [, <field> [asc|desc]]...`

Shows the current rowset using invocation-local multi-key ordering.

Examples:

```text
: !person(John,London,32);
SUCCESS: New rule accepted
	Solution 000:	!person(John,London,32.0); 2 B

: !person(Mary,Paris,25);
SUCCESS: New rule accepted
	Solution 001:	!person(Mary,Paris,25.0); 5 B

: !person(Tom,London,40);
SUCCESS: New rule accepted
	Solution 002:	!person(Tom,London,40.0); 8 B

: ?$name $city $age person(name,city,age);
Result: TRUE
Solutions (3):
	Solution 000: !person(John,London,32.0); 0 BU
	Solution 001: !person(Mary,Paris,25.0); 0 BU
	Solution 002: !person(Tom,London,40.0); 0 BU
Values (3):
	Row 001: age=32.0 city=London name=John
	Row 002: age=25.0 city=Paris name=Mary
	Row 003: age=40.0 city=London name=Tom

: values
000:	age=32.0	city=London	name=John
001:	age=25.0	city=Paris	name=Mary
002:	age=40.0	city=London	name=Tom

: values order name
000:	age=32.0	city=London	name=John
001:	age=25.0	city=Paris	name=Mary
002:	age=40.0	city=London	name=Tom

: values order city asc, age desc
000:	age=40.0	city=London	name=Tom
001:	age=32.0	city=London	name=John
002:	age=25.0	city=Paris	name=Mary
```

Rules:

- at least one field is required;
- keys are separated by commas;
- each key may contain only a field and optional `asc`/`desc` direction;
- default direction is ascending;
- ordering changes presentation of this invocation; it does not change logical semantics.

---

## 7. Solutions

`Solutions` contains the complete current solution set of the last logical operation. Solution ids are actual runtime rule ids.

### `solutions`

Shows the complete current Solutions collection.

### `solution <id>`

Shows one solution by id.

### `solution tree <id>`

Shows the proof/provenance tree of one solution.

`solution` without an id and `solution show ...` are intentionally rejected. In the ground-query fixture from §20.1:

```text
: values
No values found

: solutions
Solution 002: !b(1.0); 6 GB

: solution 2
Solution 002: !b(1.0); 6 GB

: solution tree 2
Solution 002: !b(1.0); 6 GB
		Rule:  !@x a(x)->b(x); 1 
		Cause: !a(1.0); 1 B
```

---

## 8. Hypotheses — `when`

The `when` family operates on the hypothesis rowset of the most recent query.

### `when`

Shows the current hypotheses.

### `when accept <index>`

Accepts one hypothesis using its **zero-based row index** in the current hypothesis rowset and applies the corresponding state-changing operation.

```text
: !@x premise(x)->target(x);
SUCCESS: New rule accepted
	Solution 008:	!@x premise(x)->target(x); 16

: ?target(item);
Result: WHO KNOWS? Hypothesis found
Optimizing hypothesis list...
Hypothesis list (1):
	000:	!premise(item);

: when
Optimizing hypothesis list...
Hypothesis list (1):
	000:	!premise(item);

: when accept 0
Statement: !premise(item);
	Solution 026:	!premise(item); 45 BU
	Produced 027:	!target(item); 45 GB
SUCCESS: New rule accepted

: ?target(item);
Result: TRUE
Solutions (1):
	Solution 027: !target(item); 0 GB
```

A hypothesis is advisory until it is explicitly accepted. Merely displaying `when` does not modify the program.

---

## 9. User transactions

KANGER exposes explicit user transaction levels `U0`, `U1`, ... . A `Mind` represents one concrete logical version; transaction lifecycle and physical storage lifecycle are separate state machines.

### `transaction`

Shows the current transaction level/status.

### `transaction start`

Creates a child user transaction above the current level.

```text
: transaction
Transaction stack: U0 current, storage none
  U0  VALID         id=0  [current]

: transaction start
Transaction level 1 (1)
```

A successful start changes the current level from `Un` to `U(n+1)`.

### `transaction commit [description]`

```text
: transaction commit committed tutorial
SUCCESS: Transaction committed
Transaction level 0 (0)
```

The transaction examples are excerpts from the nested start/squash/commit sequence in a disposable workspace. At a child level (`U1+`), commit atomically merges the current child delta into its parent after qualification. On failure, the parent must not receive a partial merge.

At root `U0`, the canonical command acts as a qualified root checkpoint. With persistent storage open, that is the durability boundary for the qualified root state.

### `transaction rollback`

```text
: transaction rollback
SUCCESS: Transaction rolled back
Transaction level 0 (0)
```

Discards the current explicit child transaction and returns to its parent. Rollback does not use the Browser destructive-confirmation dialogue.

### `transaction squash`

```text
: transaction squash
SUCCESS: Transaction history squashed
Transaction level 1 (21)
```

Collapses explicit transaction history above `U0` into one `U1` while leaving `U0` unchanged. This is a transaction-topology operation, not a physical-storage compaction command.

### Transaction compatibility and quiescence

The diagnostic compatibility state describes whether the current published transaction topology has been qualified by the relevant lifecycle path. `UNQUALIFIED` is a state description, not by itself an error or corruption signal.

`quiescent=true` is stronger than `level=0`: it also requires the absence of pending child reservations that would make the published root busy.

---

## 10. Server-side sources

Sources are files in the authenticated user's source workspace. Source names are validated and canonicalized by the Server; the Browser does not receive arbitrary filesystem access.

### `get`

Lists available server-side sources. This form is read-only.

### `get <source>`

Loads the named source and compiles it into the current workspace using the canonical source/compile lifecycle.

```text
: get
Source files available:
	sample.kanger.k

: get sample.kanger
SUCCESS: No Collisions in Program
File sample.kanger.k loaded
```

This is state-changing because compilation can replace logical source state.

### `put <source>`

Persists the current canonical source projection to the named server-side source.

```text
: !sample(1);
SUCCESS: New rule accepted
	Solution 000:	!sample(1.0); 2 B

: put sample.kanger
Source file sample.kanger.k saved.
```

Creating a new source does not require overwrite confirmation. Replacing an existing named source does.

### `delete`

Lists available server-side sources. This form is read-only.

### `delete <source>`

Deletes the named source after explicit confirmation.

Source operations are confined to the user's configured `sources.dir`; they are not a general filesystem command interface.

---

## 11. Persistent storage

A storage name identifies a persistent logical database/generation managed by the configured storage backend. Only one storage is current for a user runtime at a time.

### `storage`

Shows available storage and the current selection. Alias family spelling `use` with no name resolves to this status form.

### `storage use <name>`

```text
: storage
No storages available
Current storage: none

: storage use natives
Storages available:
	natives  [current]
Current storage: natives
```

Opens the named storage; when allowed by the backend/lifecycle, a new named storage can be created. Opening storage publishes the canonical schema bases into the root logical context and qualifies the resulting state before it becomes active.

A storage candidate that fails physical or semantic qualification is rejected and must not remain the active generation or published factory binding.

### `storage close`

```text
: storage close
Database natives closed
```

Closes the current physical storage using the canonical rebase/settlement path. Physical close and user transaction topology are distinct concerns; the runtime preserves the qualified logical transaction topology required by the lifecycle contract rather than treating close as an implicit `erase`.

### `storage drop <name>`

```text
: storage use olddb
Storages available:
	natives
	olddb  [current]
Current storage: olddb

: storage drop olddb
Drop storage olddb? [y/N]? Database olddb dropped
```

In this example the disposable storage `olddb` was closed before dropping, and the operator answered `y`. Permanently removes the explicitly named storage after confirmation. The active logical view is detached before physical removal when the target is current.

### `storage reindex <name>`

```text
: storage reindex natives
Processing dictionary...
Processing domains...
Processing functions...
Processing predicates...
Processing rules...
Processing tvariables...
Processing library...
Processing tvalues...
Processing fvalues...
Processing comments...
Database reindexed
```

Rebuilds the explicitly named storage using the storage lifecycle. It requires a legal/quiescent transaction topology. Reindex is not protected by the generic confirmation dialogue, so treat it as an explicit administrative data-maintenance command.

---

## 11A. Context federation (`ctx`)

The `ctx` family is the first operator-visible projection of exact-revision
Context federation. It is available only when the active storage backend
implements the Context federation capability. DUMB2 is the default storage provider in the standard 3.8.0 development distribution; legacy DUMB is a separate provider and does not gain federation support. It is not automatically converted to DUMB2. Inspect `status storage` and `status runtime` before using `ctx`.

### `ctx`

Shows the current Context identity/revision and its direct connections.

The Console projection uses human-readable Context locators/storage names.
Internal `ContextId` UUIDs remain authoritative identity in the semantic
model and structured API, but are not required for normal operator work.

For each connection the projection includes:

- target locator/storage name;
- exact pinned `RevisionId`;
- pin policy `EXACT_REVISION`;
- compatibility/certificate state;
- target `CURRENT` revision when it differs from the pin.

A newer target `CURRENT` is informational only. It never moves the existing
pin automatically.

### `ctx rules [all|produced|base]`

Lists rules in separate Context blocks: live X and all explicitly connected
exact direct pins. The default selects primary rules. `all` includes generated
rules, `produced` selects generated rules, and `base` selects stored assertions.

Use `ctx ask <locator> rules [<id>|tree <id>|structure <id>|comment <id>]`
for one rule. IDs belong only to the selected Context: `facts:3` and `natives:3`
are different rules. `tree` shows inference causes; `structure` shows compiled
rule structure. Inspection is read-only and does not follow source dependencies.
Comment editing and transaction levels remain local `rule comment` and
`rule level [n]` commands.

```text
: ctx rules
Context tutorialQ@2 [live X]
Rule 000: !authority(1);

Context tutorialA@2 [pinned]
Rule 000: !left(2);

: ctx rules all
Context tutorialQ@2 [live X]
Rule 000: !authority(1);

Context tutorialA@2 [pinned]
Rule 000: !left(2);

: ctx ask tutorialA rules all
Context tutorialA@2 [pinned]
Rule 000: !left(2);

: ctx ask tutorialA rules tree 0
Context tutorialA@2 [pinned]
Rule 000: !left(2);
Primary cause: !left(2.0); 0 B

: ctx ask tutorialA rules structure 0
Context tutorialA@2 [pinned]
Rule 000: !left(2);
!left(2.0); 0 B

: ctx ask tutorialA rules comment 0
Context tutorialA@2 [pinned]
Rule 000: !left(2);
```

### `ctx publish [description]`

Publishes the full local content and explicitly selected working direct connections
as one immutable revision. Open user transactions are collapsed to U0 only after
explicit confirmation. Console previews the description and exact pins; API callers
pass `confirmed: true` in the dialogue envelope. The complete candidate is qualified
before the live stack changes. Cancellation or failed qualification preserves all
user levels, descriptions, working pins and CURRENT.

In `commit` and `ctx publish`, the optional description consumes the rest of the
line: `commit исправили вывод` or `ctx publish новая ревизия`. Double quotes
remain supported and decode escapes: `commit "исправили вывод"`. An unquoted
description preserves internal spaces and quote characters.

Console asks for an optional description when none is given: Enter accepts the
pending or automatic proposal. Descriptions are one line, at most 512 Unicode
characters. Ordinary `commit [description]` moves only to the immediate parent;
its proposal follows successful commits, the latest explicit proposal wins, and
rollback drops the child proposal. Squash preserves the latest proposal. Commit
into U0 publishes one revision, but does not save unsaved working connections.
Accepted, deleted and restored authoring at U0 gets an automatic operation description.
Queries and inspection do not publish revisions.

Reopening restores the published exact pins. Unsaved session topology is discarded
on close. Nested rollback restores its topology boundary. Published dependencies
of a pinned target are advisory recommendations: they never automatically connect,
open missing targets, or cause cascaded disconnection. Missing knowledge limits the
proof domain. `ctx publish` replaces `ctx save` and does not send anything to a server.

### `ctx connect <locator> [trust <group>]`

Qualifies the current Context against the target at its current exact revision
and adds that exact pin to the **session working topology** only if qualification
succeeds.

An explicit `trust <group>` places the pin in a named trust commune. Members of
one commune contribute their rules, facts and private connection initialization
to one jointly qualified native working layer. This allows a rule in one Context
to use a fact from another member. In a separate disposable fixture, natives and facts have been published at revision 2 and tutorial is open:

```text
: ctx connect natives trust own
Context connected: natives@2 [trust own]
Context tutorial@0
Connections: working changes [not saved; use ctx publish]
Direct connections:
  natives@2  QUALIFIED   EXACT_REVISION
    Trust commune: own

: ctx connect facts trust own
Context connected: facts@2 [trust own]
Context tutorial@0
Connections: working changes [not saved; use ctx publish]
Direct connections:
  natives@2  QUALIFIED   EXACT_REVISION
    Trust commune: own
  facts@2  QUALIFIED   EXACT_REVISION
    Trust commune: own

: ctx rules all
Context tutorial@0 [live X]
No rules selected

Commune own [technical layer]
  facts@2
  natives@2
Rule 001: !native(1);
Rule 000: !fact(1);
```

Independent connections keep their autonomous opinions. Changing commune members
prepares and qualifies a replacement joint layer before installing it. Transaction
rollback restores the previous membership and working state. Publication saves the
exact pins and trust configuration; the joint derived productions do not overwrite
the published members. In `ctx rules all`, Console shows the commune's technical
layer once, with its members named below the header. Inspect an individual member
explicitly with `ctx ask natives rules all` when needed.


The already published source revision is immutable: `ctx connect` does not
rewrite its ConnectionVector and does not publish a new source revision. For
local DUMB2 operation, a logical storage name may be used as the locator.

### `ctx disconnect <locator>`

Removes one direct connection from the session working topology. The published
source revision remains unchanged. Disconnecting does not rewrite local
knowledge and does not require cleanup of previously queried foreign evidence
because such evidence is operation-local.

### `ctx switch <locator> <RevisionId|current>`

`current` (also a unique prefix such as `cur`) selects the target's published
CURRENT once, then qualifies and pins that exact revision. It does not follow
subsequent publications. Example: `ctx switch natives current`.

Deliberately attempts to repin one existing working connection to the requested
exact target revision. The requested target is pair-qualified against the
source Context. Direct-composition collision witnesses are then compared before
and after the proposed repin: any newly introduced composition conflict rejects
the switch.

An already-existing conflict between autonomous direct Contexts does not freeze
an unrelated working repin; such foreign truth conflicts remain observable as
`CONFLICT` through the ordinary federated query path (and can be traced with
`ctx explain`). Existing conflicts may disappear, but a repin may not add a
new collision witness. If qualification fails, the old
working pin remains authoritative. There is no `FOLLOW_HEAD` mode.

Durable topology publication is a separate revision/publication boundary; these
operator commands do not bypass that boundary.

### `ctx version [<locator>]`

Shows immutable revision history. Without a locator it shows the initiating
Context. With a locator it reads any existing named Context without adding a connection.
The output includes its UUID and published revisions for explicit DMZ pins.

For a connected Context the projection shows both the exact `PINNED` revision
and its informational `CURRENT` revision. Revision descriptions come from the
immutable revision manifest. The command is read-only: it does not notify,
follow HEAD, switch pins or publish anything.

### `dmz <name>@<revision> <query> [from=<name>@<revision> ...] [<limit>=<value> ...]`

DMZ uses a settled physical Q with no active child transaction/reservation.
Direct TRUST-tagged connections form one protected Q authority; untagged
connections are autonomous external sources for ordinary Console queries. Inspect names and published revisions without
connecting them:

```text
: ctx version tutorialQ
Context tutorialQ
UUID: d8c3dbf8-fdc3-41c0-a6aa-a1eb418f7d12
Current: 2

Revision   Description
2          tutorial Q [CURRENT]
1          Committed transaction

: ctx version tutorialA
Context tutorialA
UUID: 88cfa857-2f42-499e-9196-8899b5591ca8
Current: 2

Revision   Description
2          tutorial A [CURRENT]
1          Committed transaction

: ctx version tutorialB
Context tutorialB
UUID: 6b03d837-afe2-44c8-ba2a-3c61656dfca5
Current: 2

Revision   Description
2          tutorial B [CURRENT]
1          Committed transaction
```

History output includes `UUID:` and the published revision list. Select the exact
Q revision currently open and an explicit published revision of every source:

Grammar template (replace locators and revisions):

```text
dmz Q@<revision> "?left(2);" from=A@<revision> from=B@<revision>
```

Actual command and response are shown in §20.2.

Replace each placeholder using the displayed history. `dmz` is an exact keyword.
Use `ctx dis A` for disconnect; `ctx d` is ambiguous. A source name containing spaces uses
one quoted token, for example `"from=Named Context@<revision>"`. Names and
pins are supplied separately for every source; omitting sources queries only Q.
There is no implicit CURRENT/HEAD selection or automatic trust connection.

Append named limits when needed, for example `visits=2 work=1000`. Accepted limits
are rows, preparation, audit, lookup, recognition, projection, application, query,
depth, nodes, work and visits. Defaults are 10000 for rows and each phase, depth=8,
nodes=128, work=1000000 and visits=1000. Phase/rows/nodes/visits values must be
1..10000, depth 1..16, work 1..1000000. Unknown/repeated limits, duplicate Context
pins, Q as an external source, noncanonical UUIDs and missing pins are refused.
Use `ctx dmz explain` to inspect the saved profile, authority pins and source inventories.

The explicit policy admits all fixed unit implications before grounds, then
orders source grounds by Context UUID string and source-local rule ID. Supported
external primaries are signed unary integer grounds and signed unary implications
sharing one quantified variable. Every primary must be supported, with at most
16 grounds and 64 units; no unsupported input or capacity overflow is silently
skipped. Source generated caches are reported and excluded. Arbitrary productions,
order-independent/maximal theory enumeration and production alternatives remain
outside this experimental operation.

Smoke fixtures: Q contains `!authority(1);`, A contains `!left(2);`, B contains
`!~left(2); !~authority(1);`. Query `?left(2);` and expect separate TRUE/FALSE
opinions, per-input decisions including DECLINED_Q, and unchanged Q. A source with
`!source(3); !@x source(x) -> result(x);` answers `?result(3);` only inside DMZ.
A production-only source `!@x authority(x) -> more(x);` can answer `?more(1);`
from Q; it does not add more(1) to Q. Named empty sources retain an inventory.

The default Console output lists compact TRUE/FALSE/UNKNOWN opinions with their
actual source Contexts and primary causes. `ctx tree <N>` shows all
retained inference alternatives with applied productions, primary premises and
exact source identities; `ctx dmz explain` shows the technical traversal report.
Both commands read the saved last DMZ result without inference. New/failed query
attempts clear old history. Source advancement does not change saved trees.
The Console distinguishes COMPLETE under the displayed ordered policy from
PARTIAL. A visit stop shows the interrupted input/prefix; conditional stops show
their event/frontier reasons. Completed leaves before a stop are explicitly
partial historical observations. Retry by issuing a fresh complete command with
explicit pins and suitable limits. There is no resume/replay command for a saved
history. Hypotheses are diagnostic and are never accepted automatically.

Planning refuses unsupported primary origins with a typed reason and exact
Context/rule identity, or reports GROUND_LIMIT/PRODUCTION_LIMIT. Revision/name,
acquisition, fixed-unit, audit and query failures display a DMZ refusal and return
to the prompt. Follow any refusal with a valid query, close/reopen Q, and verify
its declarations and topology. Existing connections are not modified by this
operation. The shared canonical processor carries a detached SDK result; Server
has no DMZ transport binding yet and explicitly refuses the new intent.

### `ctx tree <N>`

Compatibility command for global saved-opinion numbers. Canonical commands
use `ctx opinions <locator> tree [<N>]`; `opinion` and `opinions` are spellings
of one keyword, so `ctx op` is unambiguous.

Read the selected last DMZ opinion's detached inference alternatives. N is a
positive number displayed by that query. Trees retain Context UUIDs/revisions,
source-local rules and configured-by-Q view provenance. UNKNOWN has no resolved
tree. Partial opinions remain labelled partial.

### `ctx dmz explain`

Read the last DMZ query's technical report, including exact authority components,
inputs, ordering, budgets, decisions and conditional events. No inference runs.

Ordinary Console `?predicate(integer);` queries with direct connections select
their current pinned views automatically: Q and all TRUST-tagged members are
authority, untagged members supply external opinions. Explicit `ctx dmz ...`
still selects its external physical pins for debugging. Existing connection
creation, publication and repin qualification boundaries remain in force.
Unsupported connected DMZ grammar is refused; bare `?` program checks and
assertion/mutation commands retain their Core lifecycle.

### `ctx explain <query...>`

Runs the **normal `Mind.query()` path** and adds a semantic trace around that
same execution. It is not a second query engine.

The trace reports the initiating Context, exact working pins, the local result,
the historical FALSE/TRUE federation passes actually entered, frontier waves,
per-Context `TRUE`/`FALSE`/`UNKNOWN`/`CONFLICT` observations, semantic
lift substitutions, evidence injected into the initiating operation, subsequent
continuation in X, and final Values/Solutions.

Example:

```text
ctx explain ?$x son(John, x);
```

The projection is deliberately semantic. Storage-local ids, hash buckets,
factories, caches and other runtime implementation details are not part of this
surface.

### `ctx fork <locator>`

Create an independent Context from the selected published revision without switching
away from the source. `use X@7` followed by `ctx fork Y` forks exactly X revision 7,
even when X CURRENT is newer. The fork gets a new Context identity, its own revision
history and the exact source identity/revision as origin. Published direct pins and
private initialization commands are copied and qualified for the new source.
The original Context and its connected sources remain unchanged.

Fork requires U0 and saved connections: commit or publish pending work first.
The target must be a new logical name, without a path or `@revision`; an existing
Context is rejected before mutation. Open the result explicitly with `use Y`.

### `ctx opinions [<locator> [tree [<N>]]]`

For a saved DMZ query, read its opinions, optionally filtered by source and
inference variant. No inference is executed for this saved result.
The pre-DMZ compatibility path collects meaningful isolated opinions for the last
ordinary query from live X and its exact direct pins, or the selected source. TRUE/FALSE opinions retain their
Solutions and Values; UNKNOWN opinions contain locally qualified hypotheses only.
UNKNOWN without hypotheses is omitted. Collection does not change X knowledge,
connections or revisions. Repeating the same selection reuses the cached result.

### `ctx values [<locator>]`, `ctx solves [<locator>]`, `ctx when [<locator>]`

Read the pre-DMZ ordinary-query opinion collection when available. They are **not** readers for the saved explicit ordered DMZ result. In the qualified ordered-DMZ session, attempting them after an explicit DMZ query gives:

```text
: ctx values tutorialA
Command syntax error: Run a query in the current Context before collecting opinions

: ctx solves tutorialA
Command syntax error: Run a query in the current Context before collecting opinions

: ctx when tutorialA
Command syntax error: Run a query in the current Context before collecting opinions
```

Use `ctx opinions <locator> tree [<N>]` and `ctx dmz explain` in that profile. A new query or state change may invalidate saved results.

### `ctx ask <locator> <query-or-command...>`

Run an isolated query in the selected live X, exact directly connected Context, or named TRUST commune. Commune views are read-only; use `./name` to select a physical Context when its name collides with a commune. Names matching commands are accepted literally. For a foreign context, !/+/-
commands change only its private view owned by X. Original target knowledge and
history remain unchanged. Ordered initialization commands are saved with X's
connections on publication and replayed when X is reopened. X rollback restores
the private view with its corresponding transaction layer.

### `ctx <locator> <query...>`

Runs one isolated local-only KANGER query in the selected Context.
The locator may name the initiating Context itself or one of its explicit direct
connections. A foreign locator is resolved only through the initiating
Context's exact-pinned ConnectionVector; there is no global lookup, implicit
connect, or recursive traversal of the target Context's own connections.

Examples:

```text
: ctx tutorialQ ?authority(1);
Result: TRUE

: ctx tutorialA ?left(2);
Result: TRUE
```

The projection reports the selected exact revision, final truth, user-readable
Values and provisional hypotheses. The query is diagnostic: it does not mutate
the initiating Context or publish foreign state.

Ordinary bare `?...` is the canonical query surface: with no direct
connections it preserves historical local-only behavior; with a non-empty
ConnectionVector it continues unresolved FALSE/TRUE passes through exact-pinned
direct Contexts. Use `ctx explain ?...` when the same normal federated query
needs a semantic trace. Foreign evidence remains operation-local and is not
published into the source Context.

---

## 12. Canonical `status`

`status` is the canonical read-only product telemetry command. It is deliberately designed to be cheap and non-invasive.

Hard invariants of STATUS:

- read-only;
- no logical hydration merely to count or display objects;
- no semantic qualification triggered for observation;
- no full graph/database scan;
- no lazy materialization;
- no transaction mutation;
- no storage lifecycle mutation;
- no namespace enumeration merely for telemetry;
- when a safe metric is unavailable, report `unavailable` rather than invent `0`.

### 12.1 Grammar

Canonical forms (syntax list, not a session):

```text
status
status core
status core objects
status core transaction
status core levels
status storage
status session
status runtime
```

Unique prefixes are accepted by the parser, but complete spelling is recommended in automation.

### 12.2 `status` — root projection

The root form is intentionally compact:

```text
: status
core.transaction.level=0
core.transaction.compatibility=UNQUALIFIED
storage.current=none
session.user=1
session.timezone=Europe/Amsterdam
runtime.version=3.8.0
runtime.java=21.0.13.1
```

### 12.3 `status core`

```text
: status core
transaction.level=0
transaction.compatibility=UNQUALIFIED
transaction.quiescent=true
transaction.current.pending.children=0
transaction.root.pending.children=0
objects=unavailable
```

Fields:

| Field | Meaning |
| --- | --- |
| `transaction.level` | Current published user transaction level (`0` = `U0`) |
| `transaction.compatibility` | Current transaction-compatibility observation; `UNQUALIFIED` is not by itself a failure |
| `transaction.quiescent` | True only when the current/root topology has no outstanding child reservations and is otherwise quiescent |
| `transaction.current.pending.children` | Pending child reservations owned by the current Mind |
| `transaction.root.pending.children` | Pending child reservations owned by the root Mind |
| `objects` | `unavailable` in STATUS schema v1; object counting would violate the cheap/non-hydrating telemetry contract |

### 12.4 `status core transaction`

Focused transaction projection:

```text
: status core transaction
level=1
compatibility=VALID
quiescent=false
current.pending.children=0
root.pending.children=1
```

### 12.5 `status core levels`

```text
: status core levels
current=0
mind=0
root.mind=0
```

`current` is a transaction depth. `mind` and `root.mind` are runtime Mind identities; they are different dimensions and should not be compared as if they were the same counter.

### 12.6 `status core objects`

STATUS schema v1 returns:

```text
: status core objects
count=unavailable
```

This is intentional. It means the canonical cheap telemetry layer does not expose a safe constant-time object count, not that the workspace contains zero objects.

### 12.7 `status storage`

Fields:

| Field | Meaning |
| --- | --- |
| `current` | Current storage name, or `none` |
| `state` | `open` or `closed` |
| `backend` | Active storage backend description, when available |
| `bases` | Number of persistent **schema bases** opened by KANGER; not a count of customer databases |
| `records` | Total persistent records across the schema bases exposed by the storage telemetry |
| `physical.bytes` | Cheap physical generation-size metric in bytes |
| `wal.pending.bases` | Number of schema bases with pending recovery/WAL work reported by the backend |
| `cache.used.bytes` | Current storage-cache memory in use |
| `cache.max.bytes` | Configured maximum storage-cache memory |
| `cache.entries` | Number of cached entries |
| `cache.hits` | Cache hit counter |
| `cache.misses` | Cache miss counter |
| `cache.evictions` | Cache eviction counter |

The legacy DUMB schema opens ten persistent schema bases: dictionary/terms, domains, functions, function values, predicates, rules, comments, term values, term variables, and library data. Consequently a healthy open database commonly reports `bases=10`; that does **not** mean ten user databases exist.

Current default DUMB2 example (open storage; unavailable is not zero):

```text
: status storage
current=natives
state=open
backend=DUMB 2.0 data model
bases=unavailable
records=unavailable
physical.bytes=unavailable
wal.pending.bases=unavailable
cache.used.bytes=unavailable
cache.max.bytes=unavailable
cache.entries=unavailable
cache.hits=unavailable
cache.misses=unavailable
cache.evictions=unavailable
```

When storage is closed, storage-specific metrics may legitimately be `unavailable`.

### 12.8 `status session`

```text
: status session
user=1
mind=0
timezone=Europe/Amsterdam
user.dir=<working-directory>/homes/extra/KANGER/1/
database.dir=<working-directory>/homes/extra/KANGER/1/DB/
sources.dir=<working-directory>/homes/extra/KANGER/1/SRC/
```

In the standard installed Server topology, the default user workspace is under:

```text
/var/lib/kanger/KANGER/<user-id>/
```

with default subdirectories `DB/` and `SRC/` unless overridden by the per-user configuration.

### 12.9 `status runtime`

```text
: status runtime
version=3.8.0
source.branch=unknown
build.date=unavailable
java=21.0.13.1
jvm=OpenJDK 64-Bit Server VM
uptime.ms=2641
heap.used.bytes=16479088
heap.committed.bytes=165675008
heap.max.bytes=2613051392
os=Linux
arch=amd64
```

Fields:

| Field | Meaning |
| --- | --- |
| `version` | KANGER product/core version |
| `source.branch` | Build source branch metadata, when present |
| `build.date` | Build timestamp metadata, when present |
| `java` | Java runtime version |
| `jvm` | JVM implementation/name |
| `uptime.ms` | Server JVM uptime in milliseconds |
| `heap.used.bytes` | Current used heap |
| `heap.committed.bytes` | Heap committed to the JVM |
| `heap.max.bytes` | Maximum heap reported by the JVM |
| `os` | Operating-system name |
| `arch` | Runtime architecture |

The Browser TECH panel formats some of these raw values for readability (KiB/MiB, uptime text, badges) but the canonical semantics are defined here.

---

## 13. Session options

### `options [help|debug|values|log|timezone|optimize [<optimization>]] [<value>]`

```text
: options
debug: yes
values: yes
log: no
timezone: Europe/Amsterdam
optimize: yes
  versionedSolveSync: yes
  residentBaseComparison: yes
  singleTValueLookup: yes
  resolvedCauseWeights: yes
  compactCauseWeights: yes
  candidateMembershipFilter: yes
  compactFindSnapshots: yes
  preserveTValueIndex: yes

: options debug no
debug: no

: options values yes
values: yes

: options log no
log: no

: options optimize no
optimize: no
  versionedSolveSync: no
  residentBaseComparison: no
  singleTValueLookup: no
  resolvedCauseWeights: no
  compactCauseWeights: no
  candidateMembershipFilter: no
  compactFindSnapshots: no
  preserveTValueIndex: no

: options optimize yes
optimize: yes
  versionedSolveSync: yes
  residentBaseComparison: yes
  singleTValueLookup: yes
  resolvedCauseWeights: yes
  compactCauseWeights: yes
  candidateMembershipFilter: yes
  compactFindSnapshots: yes
  preserveTValueIndex: yes

: options optimize singleTValueLookup no
optimize singleTValueLookup: no
```

`options` (shortened to `opt`) shows the current session settings. A switch without
`yes` or `no` reports its state. `debug`, `values` and `log` control debug rendering,
variable/function values in logs, and runtime analysis logging respectively.
Canonical `status` remains a separate read-only command.

`opt optimize yes/no` switches all eight qualified acceleration paths together.
An individual setting belongs under `optimize`; the aggregate reports `mixed`
when some switches are enabled and others disabled. The list is indented under
the group heading. These settings apply immediately to the current User/session,
including child transactions and subsequent storage switches, without changing
other sessions or JVM properties. `options traversal-budget` belongs only to the separate Native CHECK Console and is not accepted here. Existing `kanger.experiment.*` properties remain
defaults until overridden. Verification and profiling properties are unaffected.

| Optimization | Purpose |
| --- | --- |
| versionedSolveSync | Reuse unchanged solve synchronization |
| residentBaseComparison | Compare resident arguments without repeated lookup |
| singleTValueLookup | Resolve a variable's current value with one lookup |
| resolvedCauseWeights | Reuse resolved argument IDs for cause weights |
| compactCauseWeights | Use compact primitive IDs for cause weights |
| candidateMembershipFilter | Filter rule candidates by argument membership |
| compactFindSnapshots | Use compact candidate snapshots |
| preserveTValueIndex | Retain an unchanged TValue index across release |

### `options timezone [<zoneId>]`

```text
: options timezone
Session timezone: Europe/Amsterdam

: options timezone Europe/Moscow
Session timezone: Europe/Moscow
```

Without an argument, shows the current session time zone. With an IANA time-zone
id, changes it immediately. It does not change the JVM default or server-wide
configuration. The previous standalone `timezone [<zoneId>]` spelling remains
accepted for compatibility and formats canonically as `options timezone`.

---

## 14. `erase`

```text
: erase
Erase workspace? [y/N]?
```

The captured example answers `n` to the confirmation, leaving the workspace unchanged. An affirmative confirmation clears the current workspace through the qualified runtime semantics after explicit confirmation. When persistent storage is active, the confirmation explicitly warns that current database contents are also affected.

`erase` is not equivalent to deleting a source file, dropping a named storage, or rolling back one child transaction.

---

## 15. `help`

```text
: help
RULE:
  rule
      Show current primary rule context. The rule/rules family spellings are synonymous.
  rule <id>
      Show one rule by runtime ID.
      <id> — Rule runtime identifier.
  rule all
      Show rules and produced statements.
  rule produced
      Show produced/generated rules.
  rule base
      List base assertions.
  rule structure <id>
      Show the rule's internal structure.
      <id> — Rule identity.
  rule level [<n>]
      Show rules grouped by published user transaction level, or one level when n is supplied.
      <n> — Optional transaction level.
  rule tree <id>
      Show the saved inference tree of one rule.
      <id> — Rule runtime identifier.
  rule comment <id>
      Show a rule comment.
      <id> — Rule runtime identifier.
  rule comment <id> <text...>
      Set or clear a rule comment.
      <id> — Rule runtime identifier.
      <text> — Free comment text; explicit empty text clears it.

FUNCTION:
  functions
      Show defined functions.
[... output abbreviated ...]
```

Renders canonical command help directly from the live command registry. This is the fastest way to verify syntax for the exact installed build.

The built-in help is syntax-oriented; this manual supplies the longer lifecycle and operational semantics.

---

## 16. `quit`

```text
: quit
KANGER III Session closed
```

Terminates the current authenticated KANGER session through the canonical session lifecycle. It is not a Server shutdown command.

---

## 17. Errors and rejected operations

A rejected command should be interpreted at the boundary that rejected it:

- **parse/grammar error** — command spelling, ambiguity, missing/extra argument, invalid id/index shape;
- **lifecycle rejection** — command is syntactically valid but illegal in the current transaction/storage/source state;
- **semantic rejection** — compilation/query/storage qualification found inconsistent or corrupt semantic state;
- **storage error** — physical storage operation failed or the named generation does not exist;
- **confirmation cancellation** — destructive operation was not authorized.

Canonical failures are contained at the Server boundary; a failed operation must not be assumed to have partially succeeded. In particular, rejected storage publication and rejected transaction settlement are designed to preserve the previously published usable state.

When diagnosing a failure, use `status`, the Browser TECH panel, and the operation error/diagnostic output together. Do not infer corruption from one neutral state label such as `UNQUALIFIED` or from one `unavailable` metric.

---

## 18. Automation guidance

For scripts and support procedures:

- use full canonical spellings rather than shortest prefixes;
- do not parse Browser presentation text when a structured API/SDK surface exists;
- treat ids as runtime/infrastructure ids unless the command explicitly defines another identity;
- do not infer object counts from `lastId`-style values;
- treat `unavailable` as an explicit absence of a safe metric;
- expect destructive commands to require interactive confirmation unless the surrounding supported interface defines a separate explicit automation contract;
- verify `status` after lifecycle work when operational evidence is required.

---

## 19. Related documentation

- `../README.md` — installation, update, Server configuration, account provisioning, backup boundary, host troubleshooting.
- `UI_CONSOLE.md` — Browser UI, workspace panels, operation model, and TECH presentation.

This document defines the KANGER 3.8.0 development distribution command surface. If a future release changes command grammar or command lifecycle semantics, the distribution reference for that release must change with it.
### Exact historical storage (DUMB2)

`use X@7` (or `storage use X@7`) opens immutable revision 7 of X. It never creates a storage named `X@7`. The view uses that revision's published direct connections and remains at the selected revision across queries. `ctx`, `ctx rules`, and `ctx version` expose the exact view; `use X` returns to CURRENT.

Open an exact historical revision from U0. A missing revision or an open user transaction rejects the operation before changing the active storage or stack. Authoring, compilation, rule comment changes, publication, and topology changes are rejected in a historical view.

### Conflicts in free federated queries

Free query candidates are checked independently through native ground queries before becoming evidence. A conflict for John does not remove independently proved Mary from `?$x r(x);`. The result contains Mary and a separate conflict diagnostic with exact supporting source revisions. Conflicted candidates never become evidence; a query with only conflicted candidates reports CONFLICT without a hypothesis.


## Command dialogue: source names and saved inference

`ctx rules [all|produced|base]`
inspects all participating Contexts. A Context name never occupies a modifier
slot. Use `ctx ask <locator> rules ...` to inspect one exact direct pin or live X.
For example, `ctx ask all rules` selects the Context named **all**, whereas
`ctx rules all` selects all visible rules. `ctx ask tree rules base` is also valid.
The source's own connections are not followed; private working initialization is
retained and inspection does not change the active Mind or publish a revision.

`dmz <name>@<revision> <query> [from=<name>@<revision> ...] [<limit>=<value> ...]`
resolves names to UUIDs and exact published revisions at execution. For example:
`dmz Q@1 ?left(2); from=A@1 from=B@1`. Names containing spaces are quoted.
Queries containing spaces are quoted as one argument. Missing names/revisions
are refused; neither CURRENT nor HEAD is substituted. Captured results and
proofs keep their exact UUID/revision identities after source HEAD advances.
The older UUID syntax `ctx dmz ...` remains available for technical compatibility.
The currently qualified DMZ declaration/query surface remains unary integer
facts and signed shared-variable unit productions. Naming does not widen inference.

`ctx opinions [<locator> [tree [<N>]]]` reads the saved last DMZ query.
`opinion` and `opinions` are spellings of one keyword; `ctx op` is unambiguous.
The four forms list all opinions, list those supported by one source, show all
inference variants for that source, or show its selected opinion variant:

```text
: ctx opinions
Opinion 1: TRUE from tutorialA
  Cause: left(2)
Opinion 2: FALSE from tutorialB
  Cause: ~left(2)
Use "ctx opinions <locator> tree [<N>]" for inference tree.

: ctx opinions tutorialA tree
Opinion 1: TRUE; query ?left(2);
Inference 1:
  left(2) from tutorialA@2 [88cfa857-2f42-499e-9196-8899b5591ca8@2:0]

: ctx opinions tutorialA tree 1
Opinion 1: TRUE; query ?left(2);
Inference 1:
  left(2) from tutorialA@2 [88cfa857-2f42-499e-9196-8899b5591ca8@2:0]
```

The number is one-based within the source-filtered opinion list. A multi-source
opinion belongs to every supporting source; its full proof is retained. The
filter reads names and identities from the saved acquisition, without resolving
a current Context or executing inference. Unknown source names and unavailable
variant numbers are refused. A failed new DMZ request clears the previous history;
`ctx dmz explain` (also `dmz explain`) reads the saved technical report.
The previous global `ctx tree N` remains a compatibility spelling. Without a
saved DMZ result, the pre-DMZ local opinion collection remains a legacy diagnostic
path; source trees require a saved DMZ result.

`rule base` (also `rules base`) lists visible assertions, including generated
assertions; it excludes compound declarations. `rule tree <id>` displays actual
inference causes. `rule structure <id>` displays the internal rule structure for
debugging. These modifiers also work through `ctx rules` and `ctx ask`.
The historical `base` command is kept for compatibility and omitted from
canonical help; predicate inspection uses `predicates` and `predicate <id|name>`.

## 20. Operator practicum

Use a new local single-user session and new disposable storage names, not an existing database. Lines are entered one at a time; revision IDs, rule IDs and opinion numbers come from actual output, not from example numbering.

### 20.1 Core and transaction inspection

```text
: status
core.transaction.level=0
core.transaction.compatibility=UNQUALIFIED
storage.current=none
session.user=1
session.timezone=Europe/Amsterdam
runtime.version=3.8.0
runtime.java=21.0.13.1

: transaction start
Transaction level 1 (1)

: !a(1);
SUCCESS: New rule accepted
	Solution 000:	!a(1.0); 3 B

: !@x a(x)->b(x);
SUCCESS: New rule accepted
	Solution 001:	!@x a(x)->b(x); 6 
	Produced 002:	!b(1.0); 6 GB

: ?b(1);
Result: TRUE
Solutions (1):
	Solution 002: !b(1.0); 6 GB

: rule all
Rule 002 GB: !b(1.0);
Rule 001: !@x a(x)->b(x);
Rule 000 B: !a(1);

: rule base
Rule 2: !b(1.0); 6 GB
Rule 0: !a(1.0); 1 B

: values
No values found

: solutions
Solution 002: !b(1.0); 6 GB

: status core transaction
level=1
compatibility=VALID
quiescent=false
current.pending.children=0
root.pending.children=1

: transaction rollback
SUCCESS: Transaction rolled back
Transaction level 0 (0)

: ?b(1);
Result: WHO KNOWS? No Hypothesis.
No hypothesis found
```

The first query is TRUE; after rollback, in a previously empty workspace, it is UNKNOWN (the standalone Console renders this as `WHO KNOWS? No Hypothesis.`). A ground query can succeed with empty Values. For provenance use `rule tree <id>` with the actual produced rule ID; `rule structure <id>` is a different inspection.

### 20.2 Exact revisions and working connections (standalone DUMB2)

Create separate, unused logical names in a disposable local workspace. Use `ctx version` after publication; record actual revision IDs.

```text
: storage use tutorialA
Storages available:
	tutorialA  [current]
Current storage: tutorialA

: !left(2);
SUCCESS: New rule accepted
	Solution 000:	!left(2.0); 3 B

: ctx publish tutorial A
Context published: tutorialA@2: tutorial A
Context tutorialA@2
Connections: saved
Direct connections: none

: ctx version
Context tutorialA
UUID: 88cfa857-2f42-499e-9196-8899b5591ca8
Current: 2

Revision   Description
2          tutorial A [CURRENT]
1          Committed transaction

: storage close
Database tutorialA closed

: storage use tutorialB
Storages available:
	tutorialA
	tutorialB  [current]
Current storage: tutorialB

: !~left(2);
SUCCESS: New rule accepted
	Solution 000:	?left(2.0); 10 B

: ctx publish tutorial B
Context published: tutorialB@2: tutorial B
Context tutorialB@2
Connections: saved
Direct connections: none

: ctx version
Context tutorialB
UUID: 6b03d837-afe2-44c8-ba2a-3c61656dfca5
Current: 2

Revision   Description
2          tutorial B [CURRENT]
1          Committed transaction

: storage close
Database tutorialB closed

: storage use tutorialQ
Storages available:
	tutorialA
	tutorialB
	tutorialQ  [current]
Current storage: tutorialQ

: !authority(1);
SUCCESS: New rule accepted
	Solution 000:	!authority(1.0); 17 B

: ctx publish tutorial Q
Context published: tutorialQ@2: tutorial Q
Context tutorialQ@2
Connections: saved
Direct connections: none

: ctx version
Context tutorialQ
UUID: d8c3dbf8-fdc3-41c0-a6aa-a1eb418f7d12
Current: 2

Revision   Description
2          tutorial Q [CURRENT]
1          Committed transaction

: ctx connect tutorialA
Context connected: tutorialA@2
Context tutorialQ@2
Connections: working changes [not saved; use ctx publish]
Direct connections:
  tutorialA@2  QUALIFIED   EXACT_REVISION

: ctx
Context tutorialQ@2
Connections: working changes [not saved; use ctx publish]
Direct connections:
  tutorialA@2  QUALIFIED   EXACT_REVISION

: ctx ask tutorialA ?left(2);
Result: TRUE

: ctx ask tutorialA rules all
Context tutorialA@2 [pinned]
Rule 000: !left(2);

: ctx disconnect tutorialA
Context disconnected: tutorialA
Context tutorialQ@2
Connections: saved
Direct connections: none

: ctx
Context tutorialQ@2
Connections: saved
Direct connections: none
```

The private connection targets the published exact revision. Connecting/disconnecting changes the working topology, not the previously published revision; publish explicitly to persist it. The isolated query reads the exact selected view. The following ordered DMZ diagnostic does not require either source to be connected. The recorded session used revision 2 for each Context. Substitute your actual revision numbers printed by `ctx version tutorialQ`, `ctx version tutorialA`, and `ctx version tutorialB`:

```text
: dmz tutorialQ@2 "?left(2);" from=tutorialA@2 from=tutorialB@2
Opinion 1: TRUE from tutorialA
  Cause: left(2)
Opinion 2: FALSE from tutorialB
  Cause: ~left(2)
Use "ctx opinions <locator> tree [<N>]" for inference tree.

: ctx opinions
Opinion 1: TRUE from tutorialA
  Cause: left(2)
Opinion 2: FALSE from tutorialB
  Cause: ~left(2)
Use "ctx opinions <locator> tree [<N>]" for inference tree.

: ctx dmz explain
DMZ policy: FIXED_UNITS_THEN_ORDERED_GROUNDS_CONTEXT_UUID_RULE_ID
Q: tutorialQ d8c3dbf8-fdc3-41c0-a6aa-a1eb418f7d12@2
Query: ?left(2);
Limits: rows=10000, preparation=10000, audit=10000, lookup=10000, recognition=10000, projection=10000, application=10000, query=10000, depth=8, nodes=128, work=1000000, visits=1000
Source: tutorialB 6b03d837-afe2-44c8-ba2a-3c61656dfca5@2, primaries=1, inspected=1, excluded caches=0, digest=69ebdbfbba0f22913f713cf2951bd3761a4bd5aa8cbccfa51e51011b93ccc0a1
Source: tutorialA 88cfa857-2f42-499e-9196-8899b5591ca8@2, primaries=1, inspected=1, excluded caches=0, digest=6426724b68a8524dbb17ef565f5c9842753215251f7629a574bda3a481ece854
Fixed productions: 0
Ordered grounds: 2
  [0] tutorialB@2:0 !~left(2);
  [1] tutorialA@2:0 !left(2);
DMZ traversal: COMPLETE under the displayed ordered policy
Visits: 4/1000, visit limit=false
[... output abbreviated ...]

: ctx opinions tutorialA tree
Opinion 1: TRUE; query ?left(2);
Inference 1:
  left(2) from tutorialA@2 [88cfa857-2f42-499e-9196-8899b5591ca8@2:0]
```

Expect separate positive and negative opinions in the supported unary-integer profile. Inspect saved provenance before a new query invalidates it. If the operation is PARTIAL, reissue the complete command with explicit pins and appropriate named limits; do not type `run` or `step` in this console. End the disposable session with `storage close`, then `quit`. No destructive cleanup is required to complete the exercise.

For the native witness workflow (including a reproducible pause/resume exercise), follow the separate source-tree experiment README rather than substituting commands in this practicum.
