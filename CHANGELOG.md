# Changelog

## Unreleased

## 0.4.0

### Before opening a world

Keep matching addon builds and startup scripts on both sides. Back up your world before changing generated families. The [world manifest](docs/migration.md#addon-families-in-040) now records addon-generated block and item IDs and their tier assignments.

### Added

- [Java addon API](docs/addons.md) with startup callbacks, filtered upgrades, generated kinetic families, behavior queries and compile-only development JARs for both loaders.
- Optional support for Create: Additional Logistics 1.4.5. Apply pack tiers to Lazy Shafts, Flexible Shafts in all colors, both Lazy Cogwheel sizes and Package Accelerators. Existing recipe declarations take priority. No recipes are enabled automatically.

### Fixed

- Keep customized Package Accelerator bodies aligned with their gears in all six directions.

## 0.3.5

### Before opening a world

Back up the world and startup scripts. Ordinary tiers with shafts now generate reversible transmission pairs and recipes by default. To keep only manually declared profiles, add `CreateTiers.configureTransformers({automatic: false})` to the startup script on both sides before the first launch. Removing generated IDs later can block world loading even if nobody placed the parts. See [world migration](docs/migration.md#transmissions-in-035).

### Added

- Connect separate kinetic networks with [mechanical transmissions](docs/transmissions.md). Configure ratios, SU limits, efficiency, reverse drive, redstone control and overload recovery.
- Explore tiered parts, mixed-network limits and transmission assembly with [Ponder](docs/gameplay.md#ponder).
- Customize individual moving parts, static bodies and inventory models. Use [Part Finder](docs/visuals.md#find-a-part-in-your-pack) to inspect the active resource pack and copy KubeJS snippets.

### Fixed

- Keep transmission outputs and downstream shafts stopped across server restarts until the drive resumes ticking. This also covers unpowered receivers saved by earlier drafts.
- Respect downstream tier limits when billing or tripping. Stop transfer when either half stops ticking, even at zero load.
- Accept [legacy KubeJS levels and positional registrations](docs/tiers.md#migrating-startup-scripts-with-level) again. Level lookups remain available while RPM and SU determine progression.
- Preserve brighter highlights on default shaft and cogwheel tints. Explicit texture overrides retain their own colors.
- Defer server configuration access when validating Create hose pulley upgrades on the client.

## 0.3.4

This release includes the changes prepared for 0.3.2 and 0.3.3. Neither version was published.

### Added

- Optional client visual role catalog for pack authors via `-Dcreatetiers.dumpVisualRoles=true` (#16).
- Opt-in independent RPM and SU specialization; ordinary monotonic tier progression remains the default (#17).
- Selectable shaft, cogwheel, gearbox and control component families, including attached-upgrade-only tiers (#17).
- Per-tier semantic texture, generated model and partial overrides, with per-model material choices and independent shaft/cogwheel tint controls (#16).
- Validated Java addon adapters for explicit kinetic components, placement, replacement provenance, authored loot and visual policies (#18).
- Dedicated-world crash/restart, migration, physical network chunk eviction, client handshake, modpack smoke and benchmark fixtures; independent acceptance sharding and revision-bound evidence (#19).

### Fixed

- Restore transparent faceplates on tiered clutches and gearshifts on both loaders.
- Wait for kinetic networks and saved refund items to load in dedicated-server restart tests. Verify fully saved refunds against the resources recorded at the crash.
- Include the shared Create Tiers logo in the NeoForge JAR.
- Split the documentation into player, pack author, operator and testing guides. Find the sample scripts under `examples/kubejs`.
- Forge now rejects mismatched tier and upgrade definitions during login, before the player enters the world (#19).
- Validate the native rotation speed controller and adapter source without reading Create server configuration during NeoForge client startup (#18, #27).
- Prevent a single-player crash when loading generated speed controller recipes before Create's server configuration is ready (#18, #27).
- Keep the RPM editor title and hint sharp when menu background blur is enabled (#27).
- Restore stress, member counts and unloaded tier limits even when the first chunk to load predates the network's first tier. Prevent stale power and rotation after removing or replacing a generator at the same position (#11).
- Resume Schematicannon printing when another player completes a target while the cannon waits for materials (#24â€“26).
- Preserve inactive tier/source identity and prevent unintentional removal of generated registry IDs from existing worlds (#12).
- Index finalized tier and block alias lookups, reject unknown KubeJS fields atomically, and avoid generated recipe/translation key collisions (#13â€“15, #28).
- Preserve authorized attached item identity in state-level and contraption loot, honor authored powered-shaft loot, and normalize powered shafts during capture (#20â€“23).
- Bound schematic inventory discovery, allocation, compensation and fuel lookups; add durable payment intent, unclean-shutdown quarantine and audited operator acknowledgement (#24â€“26).
- Use a compact signed RPM editor for tier-upgraded creative motors as well as controllers (#27).
- Protect journal frame headers independently from payloads; preserve the original journal on corrupt or untrusted legacy data. Release completed payment evidence and futures while retaining replay identities and pending escrow (#25â€“26).
- Show copyable escrow entry/parent UUIDs and quarantine state, document fingerprint-based operator recovery, and test acknowledged stale flight/refund replay after a real restart (#19, #26).

### Compatibility notes

- Preserve existing tier and generated registry IDs during migration. The world manifest detects removed native component families; back up and explicitly migrate a world before changing those IDs.
- Optional visual declarations fall back to generated assets when resources are missing. Addon adapters require exact declared compatibility; generic attached upgrades do not guarantee addon-specific transformations.
- Ambiguous schematic crash transactions are quarantined for operator reconciliation, never speculatively refunded.

## 0.3.1

### Fixed

- Share Create's native encased-cogwheel shaft properties to prevent connected-texture crashes during client resource reloads on both loaders.

- Preserve the original mod-loading error when Create registrations are incomplete; retry dynamic models when registration becomes available (#4).
- Restore Create's signed gearbox output directions on both loaders. Existing contraptions relying on the incorrect signs may require adjustment (#7).
- Restore and validate the Forge production mixin reference map for both block-drop overloads (#9).
- Include the MIT license text in source and packaged JARs, matching the declared mod license.
- Align build dependencies and their companions with stable Create 6.0.8 on Forge 1.20.1 and 6.0.10 on NeoForge 1.21.1; retain the released 6.0.10 graphical regression controls.

- Bind schematic tier/source serialization to the correctly paid upgraded source item; preserve valid block-item aliases such as both gearbox orientations.
- Preserve attached tiers on legitimate transformed-block source drops and exact pulley identities through extension, merge, split, failed split and shortening.
- Align fallback partial geometry on all axes and match Create's negative-facing gearbox animation signs.
- Preserve stress/debug feedback and addon item-color providers while applying intrinsic and attached tier colors.
- Put generated packs below authored overrides, including previously saved pack selections; retain effective animated-texture metadata and inherited model geometry/material tint semantics.
- Reuse Create's casing-connected model/face behavior for native tiered encased components and gearboxes.
- Correct slash-containing translation IDs, retain unfinished RPM edits on resize, use the runtime's Forge data-pack format and saturate the legacy integer capacity helper.
- Make compile-only Flywheel APIs available when compiling NeoForge unit tests and enable JUnit Platform discovery.
- Correct Forge Schematicannon payment using sanitized data from the original schematic block entity.
- Pay for complete tiered belts before launch and retain paid endpoint/intermediate pulley identities through flight save/load, placement and drops.
- Count exact extractable material quantities and distinguish ordinary, attached-tier and intrinsic components in written checklists.

### Verification

- Require independent schematic/payment, transformed-drop, gearbox-alias and belt-editing GameTest evidence on both loaders. Exercise deployed survival Schematicannons with wrong-tier stock, mixed-tier belts, split inventories, persisted flights and written checklists.
- Add packaged Forge 47.4.29 boot/join/survival-drop acceptance against the reported production environment, with the published broken binary as a required negative control.
- Check addon item-color providers at both registration priorities and gearbox aliases in the healthy native NeoForge client through resource reloads.

## 0.3.0

### Compatibility

- Accept Create 6.0 or newer on Forge 1.20.1 without the previous arbitrary `<7.0` ceiling, matching NeoForge's minimum-only version policy.
- Keep loader and Minecraft requirements unchanged and retain the existing kinetic tier and upgrade behavior.
- Future Create major versions remain subject to real compatibility checks; accepting a version in metadata does not certify its API.

### Verification

- Require both target builds and isolated Runtime GameTests to pass following restoration of trusted HTTPS access to Create Maven. No TLS verification bypass is permitted.


## 0.2.4

### Added

- Support attached tier upgrades on every Create `KineticBlockEntity`-backed component across Forge 1.20.1 and NeoForge 1.21.1 without cloning upstream machine classes.
- Add startup `registerTierUpgrade` / `registerTierUpgrades` APIs that register legal item+tier variants independently from recipe choice.
- Add `CreateTiers.tieredItem(item, tier)` for KubeJS recipes, allowing the same registered output to be used by crafting tables, Create Mechanical Crafting, or third-party machine recipe types.
- Generate an optional default `createtiers:tier_upgrade` shapeless recipe for each registration; it consumes the base item plus the matching tiered shaft and can be disabled per registration.
- Preserve tier-upgrade item data through vanilla item placement and matching block drops on both supported loaders.
- Persist attached tiers in block-entity NBT and rebuild the kinetic connection when the applied tier changes.
- Apply attached-tier custom colors to ordinary Create kinetics: dedicated cogwheels use `cogwheelColor`, other rotating/mechanical parts use `shaftColor`, and specialized machines receive a subtle tier-colored accent when their renderer has no suitable tintable part.
- Keep attached-tier visuals consistent across Flywheel and fallback block-entity rendering while preserving Create's overstress and kinetic-debugger feedback.
- Add optional Jade integration for intrinsic and upgraded tiers, showing the tier name, Max RPM, and Max SU from authoritative server data.
- Keep speedometers and stressometers intentionally exempt from tier upgrades.
- Expand each registered tier's native default family with clutch, gearshift, encased chain drive, adjustable chain gearshift, rotation speed controller, and metal-girder encased shaft.
- Discover standard Create shaft/cogwheel encasing variants from the installed Create version instead of maintaining an andesite/brass-only registration list.
- Reuse Create's upstream block-entity implementations and client models for native relay/control variants while applying intrinsic tier RPM/SU and colors.

### Fixed

- Preserve Create's configured RPM limit for untiered kinetic components in mixed tiered networks.
- Keep per-tier RPM limits scoped to tiered receiving components instead of globally raising vanilla Create limits.
- Remove the redundant numeric tier level from the Java/KubeJS tier model; tier progression and deterministic ordering are now derived from Max RPM and Max SU. Styled direct registration uses `registerTierStyled` / `registerCustomTierStyled` so old level-based overloads cannot silently map their arguments onto the new API.
- Reject duplicate tier IDs, generated names, invalid limits, invalid generated resource paths, and invalid RGB colors during startup.
- Reject incomparable crossed capability definitions where higher Max RPM comes with lower Max SU; equal-capability tiers remain valid and batch registration stays atomic.
- Validate tier-upgrade targets in the registry-stable common-setup phase so unknown items, non-block items, non-kinetic blocks, gauges, and native Create Tiers components fail startup without forcing Minecraft registry bootstrap from KubeJS startup scripts.
- Make KubeJS batch tier registration atomic so one invalid/conflicting entry cannot leave earlier entries partially registered.
- Reject fractional and overflowing KubeJS numeric fields instead of silently truncating or wrapping them to `int`.
- Generate pickaxe mining tags and loot for tiered gearboxes.
- Use Minecraft 1.21.1 data-pack format 48 and the 1.21 singular `tags/block` / `loot_table` resource paths on NeoForge.
- Show tier RPM/SU tooltips on normal and vertical tiered gearboxes.
- Add the documented KubeJS registration overloads and descriptive validation for malformed batch tier definitions.
- Correct GitHub issue tracker metadata.
- Make native tiered shafts work as Create belt pulleys and steam-engine shafts while preserving the tier through belt/powered-shaft replacement and restoring the same tiered shaft on teardown (fixes #2).
- Fix Jade provider configuration localization so the Forge 1.20.1 development client no longer crashes at the title screen, and ensure the shared language resource is packaged on NeoForge.
- Preserve Create's vanilla belt pulley body on tiered belts, remove the generic square accent from belt endpoints, and render the surviving source shaft separately in its tier color.
- Preserve a tiered shaft through metal-girder encasing, wrench recovery, schematic requirements, and block loot instead of downgrading it to a vanilla shaft.
- Mirror Create's `safe_nbt` block tag for generated tiered Rotation Speed Controllers so schematic/configurable block-entity data keeps upstream behavior.
- Preserve attached tiers and source block identity across Create-native block-entity replacement paths, including vanilla shaft-to-belt round trips, steam powered-shaft round trips, and standard shaft/cog encasing/decasing. Belt pulleys persist their exact source block ID so tier-upgraded vanilla shafts do not restore as intrinsic tiered shafts.
- Treat intrinsic tiered-shaft belt provenance as authoritative tier state instead of mutable attached tier data, so clearing legacy attached-tier data cannot temporarily untier the pulley or make teardown restore a vanilla shaft.
- Mirror Create's `axeOrPickaxe()` mining tags for generated cogwheel, gearbox, encased, clutch, gearshift, chain-drive, and speed-controller variants.
- Keep the generic attached-tier renderer accent off intrinsic native tier blocks, removing the floating square/ring above tiered Rotation Speed Controllers.
- Tint the shaft in tiered clutch, gearshift, encased/adjustable chain-drive, and Rotation Speed Controller item models while preserving Create's original casing textures.
- Tint registered tier-upgrade item models generically when they have no specialized tint contract, while preserving selective shaft/cogwheel tint channels for mixed-material kinetic models.
- Replace the tiered Rotation Speed Controller's width-scaling value board with a compact signed numeric input, so high-RPM tiers remain usable at any GUI size.
- Restore Create's dedicated large-cog coupling and placement alignment for native tiered Rotation Speed Controllers, so the upper cog actually receives the configured output speed.
- Isolate GameTest KubeJS startup fixtures in a dedicated run directory so the synthetic GameTest vanilla-shaft upgrade cannot leak into the normal Create Tiers creative tab.
- Remove the implementation-detail Tier Source line from Jade; only the tier and authoritative RPM/SU limits are shown.
- Preserve registered tier data when Create/Catnip `PlacementOffset` helpers place upgraded shafts through normal shaft extension or directly onto Steam Engines.
- Validate persisted replacement-source provenance against the live Create replacement state, preventing unrelated kinetic block entities from borrowing registered or intrinsic shaft tiers through forged NBT.
- Clear tier/source state when a tiered belt pulley is wrenched back to a middle belt and return the correct intrinsic or registered-upgrade shaft item.
- Let native tiered shaft items use Create's normal middle-belt pulley interaction, with the same parity for registered upgraded vanilla shaft items.
- Preserve exact shaft provenance through direct mining of `START`/`END`/`PULLEY` belt parts and BeltSlicer shortening: the old endpoint source moves inward, while only an overwritten adjacent pulley source is refunded.

### Changed

- Replace universal reusable-shaft upgrading with registered item+tier variants. Packs can disable the default consumed-shaft recipe and define progression with any KubeJS recipe type. Itemless Create replacement states can only inherit a tier from registered source provenance; they cannot mint tiers through an in-world interaction.
- Clarify that tier definitions must be registered during startup (for example with KubeJS `startup_scripts`). Runtime datapacks cannot register new tier blocks after Minecraft freezes registries.
- Clarify Max SU semantics: the lowest tier Max SU is the hard cap for the connected Create kinetic network.
- Expose every registered tier-upgrade output in the Create Tiers creative tab while keeping generated encased shaft/cogwheel variants out of the tab to avoid duplicate transmission entries.
- Run shared/core verification plus required Forge 1.20.1 and NeoForge 1.21.1 GameTest matrices on pull requests, with exact-head runtime receipts gating the final result; release publication now runs only when `mod_version` changes on `main`.
- Rework the pack-author documentation around the actual startup lifecycle: tiers before upgrades, full-restart/client+server deployment rules, supported version baselines, direct upgrade-target validation vs belt/Steam-Engine compatibility states, fallback-progression semantics, item-data preservation, and a complete KubeJS API reference.

### Tests

- Added regression coverage for tier registry invariants, freeze behavior, valid/invalid atomic batches, KubeJS defaults and exact numeric parsing, and NeoForge 1.21 dynamic pack `getResource`/`listResources` behavior.
- Added Forge and NeoForge GameTests for receiver-scoped tiered/untiered RPM enforcement, lowest-tier connected-network Max SU/overspeed behavior, generic tier attachment on ordinary Create kinetic block entities, tier-upgraded item placement/drop round-tripping, adjustable kinetic components, native relay/control default registration, and native tiered-shaft belt/steam-engine interoperability.
- Add Forge and NeoForge regression coverage for ordinary attached-tier belt/steam/encasing round trips, intrinsic belt block-entity NBT serialize/recreate/reload, legacy attached-tier belt data, and generated mining-tag parity.
- Make runtime receipts evidence-backed: every required scenario must be emitted by a successfully completed GameTest in the current run before an exact-head pass receipt can be written.
- Add executable client/JVM coverage for signed high-RPM controller input and generic baked-item tint insertion/preservation, alongside resource contracts.
- Add Forge and NeoForge regressions proving itemless belt/powered-shaft states cannot mint tiers and unregistered tier data cannot survive onto item drops.
- Add Forge and NeoForge runtime coverage for `PlacementOffset` shaft/Steam-Engine placement, forged replacement-source NBT, and registered/intrinsic middle-belt pulley add/wrench round trips.
- Add documentation-contract tests that pin supported-version guidance, startup ordering/deployment rules, target-vs-compatibility distinctions, progression/data semantics, checked-in KubeJS examples, and the public KubeJS binding signatures.

- Add Forge and NeoForge belt-lifecycle regressions covering source-aware direct mining for `START`/`END`/`PULLEY` and BeltSlicer shortening with distinct endpoint/adjacent source identities, preventing silent downgrade or duplication.

### Credits

- Thanks to [@MoonScenty](https://github.com/MoonScenty) for creating [CreateTiersEngineCompat](https://github.com/MoonScenty/CreateTiersEngineCompat), sharing the belt/Steam-Engine compatibility work, and explicitly permitting integration/adaptation into Create Tiers. The final implementation is native and independently maintained.
