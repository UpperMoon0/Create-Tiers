# Runtime scenarios and transformations

[Build and test](../../TESTING.md) · [All guides](../README.md)

Run commands from the repository root.

## Required runtime scenarios

Both forge-1.20.1 and neoforge-1.21.1 must cover tiered-to-tiered propagation,
high-tier to ordinary Create receivers, overspeed rejection, lowest-tier Max SU,
attached-tier apply/clear and NBT persistence, rebuilt-network behavior after tier changes,
registered tier-upgrade item data surviving placement and drops,
Rotation Speed Controller range, Creative Motor range, default native clutch/gearshift/chain-drive/controller registration, tiered-shaft belt creation/teardown, and tiered-shaft steam-engine powered-shaft conversion/recovery.

`tools/runtime_verification.py` defines the two-target CI matrix and required scenario set.
Each successful GameTest emits a `CREATE_TIERS_SCENARIO_PASS:<scenario>` marker only
after its assertions complete. The runtime harness parses those markers and fails
even after a zero Gradle exit if a required scenario is missing or undeclared
scenario evidence appears. Receipt creation then re-reads that exact run's
`result.json` and refuses to issue a pass receipt unless the observed scenario set
and commit match. Missing, extra, malformed, or stale receipts still fail the final
required runtime gate. Each runtime run also writes
`build/runtime-evidence/<target>/result.json` and `process.log`.

### Mechanical transmission

Both loaders must report `CREATE_TIERS_SCENARIO_PASS:mechanical-transmission`.
The test drives the same automatic cartridge from opposite clutches. A 64 RPM
input must produce 32 RPM in one orientation and 128 RPM in the other.
It also checks replacement, overload recovery and what happens when either
half stops ticking. Look for the marker in each loader's `process.log` after
the simulation boundary checks finish.

### Create-native transformation tier preservation

Runtime GameTests cover ordinary attached tiers across Create transformations that replace block-entity types:

- tier-upgraded vanilla shaft -> belt pulley -> the same vanilla shaft identity;
- tier-upgraded vanilla shaft -> steam powered shaft -> vanilla shaft;
- tier-upgraded vanilla shaft/cogwheel -> standard Create encasing -> the same vanilla decased identity.

Belt pulleys persist the exact source block ID in block-entity NBT. The intrinsic-shaft
belt regression explicitly serializes a pulley block entity, recreates it from that
NBT, emulates legacy saved data that duplicated the intrinsic tier as an attached
tier, clears that legacy attached copy, and then tears the belt down. The pulley must
remain effectively tiered from source provenance and restore the original intrinsic
tiered shaft identity.

The native relay family also verifies that generated clutch, gearshift, chain-drive, adjustable chain gearshift, and rotation-speed-controller variants are both axe- and pickaxe-mineable, matching Create's `axeOrPickaxe()` registrations.

Progression-bypass GameTests start from **untiered** vanilla shafts and verify that neither a belt pulley nor a powered shaft can acquire a tier merely because the state has no item form. Teardown/recovery must return an untiered vanilla shaft. Forged-NBT regressions also verify that unrelated kinetic block entities cannot borrow a registered or intrinsic shaft through `CreateTiersReplacementSourceBlock`, with or without an attached-tier key.

Interaction-path GameTests execute Create's real helpers on both loaders. They verify that recipe-produced upgraded shafts retain their tier through normal shaft-extension `PlacementOffset` placement and direct shaft-on-Steam-Engine placement. They also exercise both registered upgraded and intrinsic tiered shaft items on an existing middle belt, then wrench the resulting pulley back to `MIDDLE` and assert that runtime state **and persisted NBT** contain no stale tier/source provenance while the correct shaft item is returned.

Client-side JVM tests execute the numeric Rotation Speed Controller input validation directly at positive/negative tier limits and invalid values. Loader-specific model tests transform real `BakedQuad` instances through `TierUpgradeTintedItemModel`, asserting that attached-tier tinting uses reserved internal channels while pre-existing addon channels retain their original provider behavior. The healthy native NeoForge fixture installs addon providers at both registration priorities and checks ordinary channels, tier channels and both gearbox item aliases after initial loading and two resource reloads.


### Creative-tab upgrade entries

The Create Tiers creative tab exposes every registered `registerTierUpgrade(item, tier)` pair as a real tier-upgraded item stack using the same item data path as recipe outputs. Runtime GameTests verify the startup fixture's registered `create:shaft` upgrade appears with the expected tier.

Generated encased shaft, encased cogwheel, and encased large-cogwheel items are intentionally omitted from the mod creative tab. Resource-contract coverage prevents those generated encased item lists from being reintroduced there.


### Belt pulley lifecycle refunds

Runtime GameTests cover both registered-upgraded vanilla shafts and intrinsic tiered shafts through the remaining Create belt lifecycle paths:

- direct mining of a pulley must drop the exact source shaft item, not a plain `create:shaft`;
- BeltSlicer shortening must preserve endpoint tier/source provenance and refund the exact source shaft.

These scenarios run on Forge 1.20.1 and NeoForge 1.21.1 and are part of the required exact-head runtime evidence.

### Paid identity and resource semantics

The required scenario catalog also covers schematic payment and safe tier data, transformed source-item drops/re-placement, gearbox aliases on every axis, belt extension in both endpoint directions, merge, successful split and failed split. Each case emits its own pass marker only after the assertions complete; both loader receipts must include all seven markers. The schematic scenario includes a deployed blueprint and ticking survival cannon with two adjacent chests: ordinary and wrong-tier stock must not satisfy upgraded shafts; the correct tier and gearbox alias must pay exactly; book and clipboard rows must report the same identities and extractable quantities; a mixed belt must wait for full payment, preserve all paid pulleys through flight serialization, and drop the same sources after placement. Incomplete or incompatible tiered belt plans are rejected before payment. The marker remains unchanged and is emitted only after the live cannon assertions finish.

Focused JVM tests cover effective source-texture metadata (including replacement PNG precedence, duplicate pack IDs, the kinetic source directory and reload), inherited geometry and texture-alias tint roles, saved generated-pack ordering and integer-capacity boundaries. The resource-order policy changes only this mod's generated defaults and preserves authored pack ordering. Runtime visual parity and the complete FTB/ATM/Craftoria profiles still require their own pack acceptance; unit/source conformance is not a screenshot comparison.

### Schematic payment failure and addon allocation

The shared survival cannon scenario additionally exercises overlapping addon consume/damage predicates in both requirement orders, checks book and clipboard allocation, rejects an underfunded shot without mutation, and verifies rollback when simulated extraction succeeds but real extraction fails. It round-trips a paid belt while its destination is unloaded, resumes placement at the original loaded target, and changes a second paid flight's destination to bedrock before arrival. The failed flight must leave the destination intact and recover the actual extracted shaft/connector identities once. Tiered belt replacement over pre-existing block entities and belt-specific durability costs are explicitly refused before payment because they cannot be safely rolled back as physical belt escrow. Ordinary Create shots retain consume/damage support.

### Bounded allocation and cannon removal recovery

The same native survival scenario now checks the reviewer's 32 nearly worn tool / 17 consume / 34 durability-use case (one interchangeable group, exact partial maximum of 49, bounded search work), then proves a sufficient 34-tool inventory prints with the same material checklist. It also checks an over-budget input fails closed. Paid belt removal tests exercise both an unloaded pending flight and an already refused refund, including actual canceled entity spawns, refused inventory rollback insertion, breaking/replacing the cannon, compressed SavedData save/reload, and replacement of the cannon at the same position before recovery. Exact original receipts are delivered once, and a second save/reload cannot replay them. Detached partial construction remains pending until rollback is possible. The work budget is deterministic and exhausted allocation is explicitly reported by both the checklist and cannon; it is not treated as ordinary missing stock.

### Deferred rollback ownership and checklist preparation

The survival schematic scenario now constructs the native MaterialChecklist with 50,000 freshly created arbitrary addon predicates, checking warning-only book/clipboard output and bounded preparation. It also checks 50,000 equivalent ordinary requirements aggregate into one row, and strict metadata variants remain separate. Known predicates use indexed semantic identities; the shared work budget includes preparation, and distinct output is limited by the native written-book page capacity.

A fully paid native cannon flight is partially staged with the production segment primitive, then a second write is refused by an existing block entity. The original staged pulley is serialized/recreated through block-entity NBT; breaking the cannon defers rollback into dimension SavedData. The owned case restores before a deliberately denied refund and proves the restored journal survives reload. Separate cases replace the staged segment with a same-state unrelated connected belt, remove it to its original air state, or replace it with stone. Recovery must leave external blocks intact, issue no additional refund, and retain a persistent conflict record across reload. A conflict is quarantined in createtiers_schematic_recovery's Conflicts list with its position, reason and original receipts; it requires operator reconciliation rather than automatic deletion or payout. Ownership is saved only with the actual staged block entity, not in schematic-safe data.

### Staged belt lifecycle

The same native survival scenario now stages two paid pulley block entities, rejects the following segment, round-trips both leases, and detaches the failed flight. The fixture temporarily substitutes an unloaded coordinate for the second serialized recovery position to exercise the real rollback WAIT branch while leaving the native test chunk ticking; this is fault injection, not a real chunk unload/reload test. Eight ordinary server ticks must preserve both leases, zero belt length, the pending escrow and exact drop counts. Restoring the actual journal coordinate permits rollback, followed by a deliberately denied refund, compressed save/reload and exactly-once full repayment. Committed complete belts must still have their native length and no lease after subsequent normal ticks. Both loaders use the same assertions.
