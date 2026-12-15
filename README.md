# Create Tiers

A dynamic, customizable tier system for Create transmission components and kinetic machines.

## Supported versions and dependencies

| Minecraft | Loader | Create dependency target | Java | KubeJS scripting baseline |
| --- | --- | --- | --- | --- |
| 1.20.1 | Forge 47.4.16 baseline | Create 6.0.8 | Java 17 | KubeJS `2001.6.5-build.16` |
| 1.21.1 | NeoForge 21.1.228 baseline | Create 6.0.10 | Java 21 | KubeJS `2101.7.2-build.363` |

Create is required. **KubeJS is the supported script configuration route** for pack authors; another mod may instead register tiers during initialization through the Java API. **Jade is optional** and only adds tier information to its existing Create tooltip.

The versions above are the configured dependency targets. See [TESTING.md](TESTING.md) for exact-build Java/Minecraft acceptance and pack compatibility limits; this table does not record completed runtime verification. Do not assume a different Create minor version has identical internal behavior just because the loader accepts it.

## Pack-author quick start

Create Tiers ships without preset tiers. A pack must register them through KubeJS or a Java addon. The three tiers below are examples. They appear only in installations that load the script.

Use the inline scripts below **or** the linked example files. Installing both registers the same tiers twice.

Create Tiers has two startup registries, and their order matters:

```javascript
// kubejs/startup_scripts/create_tiers.js

// 1. Register every tier first.
CreateTiers.registerTiers([
  { name: 'basic', maxRPM: 256, maxSU: 1024, shaftColor: 0xAAAAAA, cogwheelColor: 0x777777, displayName: 'Basic' },
  { name: 'advanced', maxRPM: 512, maxSU: 4096, shaftColor: 0xB87333, cogwheelColor: 0xC88A45, displayName: 'Advanced' },
  { name: 'elite', maxRPM: 1024, maxSU: 16384, shaftColor: 0x00FFBB, cogwheelColor: 0x55FF55, displayName: 'Elite' }
])

// 2. Only after the tiers exist, authorize item+tier upgrade variants.
CreateTiers.registerTierUpgrades([
  { item: 'create:large_water_wheel', tier: 'advanced' },
  { item: 'create:large_water_wheel', tier: 'elite', defaultRecipe: false }
])
```

`registerTier(...)` / `registerTiers(...)` **must run before** `registerTierUpgrade(...)` / `registerTierUpgrades(...)`. Upgrade registration immediately rejects an unknown tier.

Tier and upgrade declarations belong in **`kubejs/startup_scripts`** because they affect registries and generated resources. Changing them requires a **full game/server restart**; `/reload` is not sufficient. Ship the same startup declarations to the modpack client and dedicated server so both sides build the same tier registry and generated block/item set.

Forge 1.20.1 checks the tier IDs, names, limits, specialization, generated components and upgrade declarations during login. A `createtiers:registry` channel rejection means the two sides need compatible builds and matching startup definitions. Compare the client and server startup scripts and addon versions, then restart both. Registration order, colors and client resource packs do not affect this check.

Tiers without the `shafts` component must use `defaultRecipe: false` and a custom recipe. A fallback recipe consumes the generated tier shaft, so registration rejects the entire upgrade batch if that ingredient would be missing.

If `defaultRecipe: false` is used, put the actual crafting or machine recipes in **`kubejs/server_scripts`**. Recipe scripts are separate from startup registration; they do not create tiers or authorize new item+tier variants.

### Craft your first tiered shaft

Save this companion script as `kubejs/server_scripts/create_tiers.js` to give the first two shafts survival recipes.

```javascript
ServerEvents.recipes(event => {
  event.shapeless('createtiers:shaft_basic', ['create:shaft', 'minecraft:copper_ingot'])
  event.shapeless('createtiers:shaft_advanced', ['create:shaft', 'minecraft:iron_ingot'])
})
```

With the inline startup script, craft a Create shaft with an iron ingot, then combine the Advanced shaft with a large water wheel. The fallback recipe consumes the shaft. The Elite wheel still needs a custom recipe because its fallback is disabled.

### Why two shafts can look alike

The generated `createtiers:shaft_advanced` and a `create:shaft` carrying the Advanced tier are distinct items. Registering `registerTierUpgrade('create:shaft', 'advanced')` alongside the generated shaft can show both in the creative tab. Press **F3 + H** and hover over each to compare item IDs. For a single entry, keep the generated shaft and omit the extra upgrade registration when designing the pack. The fallback recipe requires the generated shaft.

The checked-in examples mirror this layout:

- [Startup example](kubejs/startup_scripts/example.js) registers four tiers and enables the Advanced **regular** water wheel fallback.
- [Recipe example](kubejs/server_scripts/example_recipes.js) supplies the starter shafts and a custom Advanced **large** water wheel recipe.

## What it does

Create Tiers provides a generated native tier family for Create's transmission/control infrastructure and can attach the same limits to existing item-backed Create kinetic blocks without replacing their upstream block classes.

Each tier defines **Max RPM**, **Max SU**, and shaft/cogwheel colors. Max RPM is the highest speed that tiered component may receive. Max SU is a hard stress cap for the connected Create kinetic network; if several tiered components are present, the lowest Max SU wins.

Untiered Create components keep Create's normal configured maximum RPM. A high-speed tiered network therefore does **not** make ordinary Create components high-RPM-safe unless they are explicitly tier-upgraded.

## Registering tiers

Tiers must exist before Minecraft freezes the block/item registries. Register them in KubeJS `startup_scripts` or from another mod during initialization. Runtime datapacks cannot create new tier block registry entries.

By default, each `registerTier` creates the canonical native transmission/control family for that tier: shafts and powered-shaft runtime state, cogwheels, large cogwheels, standard Create encasings discovered from the running Create version, gearbox/vertical gearbox, clutch, gearshift, encased chain drive, adjustable chain gearshift, Rotation Speed Controller, and the metal-girder encased shaft.

Pack authors may select independent native groups through the batch `components` list or
`Tier.builder().components(Set<TierComponentFamily>)`. Omit it for all four groups (the
legacy behavior), or pass an empty list for an attached-upgrade-only tier.

| Group | Generated native components |
| --- | --- |
| `shafts` | Shaft, powered-shaft state, shaft encasings, metal-girder encased shaft |
| `cogwheels` | Small/large cogwheels and their encasings |
| `gearboxes` | Gearbox and vertical gearbox item |
| `controls` | Clutch, gearshift, chain drive, adjustable chain gearshift and RPM controller |

For example, `{ name: 'fast', maxRPM: 2048, maxSU: 4096, specialized: true, components: ['shafts', 'controls'] }`
generates only those two groups. Each selected group includes its required conversion variants;
attached upgrades and their visual templates remain available independently. Disabled groups
do not register native blocks/items or generate their loot or block tags. Removing a previously
generated group is an intrinsic registry-ID removal and requires an explicit backed-up world
migration; the world manifest prevents silently loading missing IDs.

These are intrinsic tier components. Functional machines and generators are **not** generated automatically; eligible ordinary Create blocks must be explicitly authorized with `registerTierUpgrade`.

Example direct registration:

```javascript
// kubejs/startup_scripts/create_tiers.js
CreateTiers.registerTier('basic', 256, 1024)
CreateTiers.registerTierStyled('advanced', 512, 4096, 0xC88A45, 'Advanced')
CreateTiers.registerTierStyled('elite', 1024, 16384, 0x00FFBB, 0x55FF55, 'Elite')
```

Batch registration is atomic:

```javascript
CreateTiers.registerTiers([
  {
    name: 'basic',
    maxRPM: 256,
    maxSU: 1024,
    shaftColor: 0xAAAAAA,
    cogwheelColor: 0x777777,
    displayName: 'Basic'
  },
  {
    name: 'advanced',
    maxRPM: 512,
    maxSU: 4096,
    shaftColor: 0xB87333,
    displayName: 'Advanced'
  }
])
```

Ordinary tier progression remains capability-derived; there is no numeric level. Ordinary tiers must have non-decreasing Max SU as Max RPM increases. Equal-capability tiers are allowed. For independent RPM/SU specializations, opt in per tier using `specialized: true` in the batch API (or `Tier.builder().specialized(true)` in Java). A specialized tier may have more speed but less stress capacity than another tier, without relaxing the validation of ordinary tiers. All tiers retain their explicit runtime limits, deterministic display order (RPM, SU, ID), and separately registered recipe authorizations.

```js
CreateTiers.registerTiers([
  { name: 'torque', maxRPM: 256, maxSU: 8192, specialized: true },
  { name: 'speed', maxRPM: 1024, maxSU: 1024, specialized: true }
])
```

Neither specialization is automatically an upgrade of the other. Pack authors control recipes independently; an explicit capability dominance check is available in Java via `Tier.dominatesOrEquals(other)`. This opt-in does not rename existing registry entries or alter saved tier identity.

Tier IDs and generated names must be unique. Generated names must be valid lowercase Minecraft resource paths. `maxRPM` and `maxSU` must be positive whole 32-bit integers. Colors must be 24-bit RGB values from `0x000000` through `0xFFFFFF`. Batch numeric parsing rejects fractional and overflowing values instead of truncating them. In `registerTiers`, a supplied `displayName` must be a non-empty string; custom namespaces must also be valid Minecraft namespaces.

Registration also rejects tiers whose generated names differ only by slash versus dot (for example alloy/steel and alloy.steel), because Minecraft normalizes both to the same language key. Either name remains valid by itself. Existing registry IDs and authored translations are unchanged; if a pack already declares both, resolve the conflict with a deliberate world migration before removing or renaming either tier.

Batch declarations reject unknown keys before committing any entries. Check the entry index and field name in the startup error; for instance, shaftColour and defaultRecipie are not aliases for the documented keys.

`registerCustomTier(namespace, name, ...)` creates a custom lookup ID for integrations. Generated Create Tiers block/item IDs still use `name`, so generated names remain globally unique across namespaces.

### Tier-specific visual resources

The optional `visuals` object is a per-tier startup declaration; existing color-only tiers keep their
appearance. Resource IDs use ordinary Minecraft texture/model paths (no `assets/` prefix or extension).
For example:

```js
CreateTiers.registerTiers([
  {
    name: 'polished', maxRPM: 1024, maxSU: 8192,
    visuals: {
      textures: {
        shaft_side: 'mypack:block/polished_steel',
        shaft_end: 'mypack:block/polished_steel_end'
      },
      modelTextures: {
        'block/shaft_half': { shaft_side: 'mypack:block/short_steel' }
      },
      models: { 'block/cogwheel_shaftless': 'mypack:block/polished_gear' },
      tintShaft: false
    }
  }
])
```

To discover the roles in your pack, add the client JVM option
`-Dcreatetiers.dumpVisualRoles=true` and reload resources with F3+T.
Open `createtiers_dump/visual-roles.json` in the game directory. Under each
tier name, each model role lists the generated resource, its parent when
present and the materials it declares directly before visual overrides.
For an inherited texture, follow the parent model. An empty list means
the model has no directly replaceable grayscale slots. Remove the option
to stop rewriting the catalog on reload.

Semantic material roles are `shaft_side`, `shaft_end`, `cogwheel_shaft`, `small_gear` and
`large_gear`. They replace only the generated mechanical grayscale materials, including particle
references, never unrelated authored casing textures. Model-specific replacements win over the
tier-wide material replacement. Full model overrides select a normal resource-pack model as
the parent; that model owns its own textures, geometry and tint indices. Resource packs can still
override generated models by their existing resource IDs because the dynamic pack is below
ordinary packs. Custom texture animation metadata is handled by Minecraft's normal resource system.

Generated model roles include `block/shaft`, `block/shaft_half`, `block/powered_shaft`,
`block/cogwheel_shaft`, `block/cogwheel`, `block/cogwheel_shaftless`,
`block/large_cogwheel`, `block/large_cogwheel_shaftless`, `block/gearbox`,
encased model names (e.g. `block/andesite_encased_shaft`), and `item/<component>`
(e.g. `item/vertical_gearbox`). For additional encasing roles, the client log lists the
available generated roles when custom visual overrides are declared. Missing models/textures
fall back to their generated versions with a diagnostic; unsupported model roles are reported.
Resource reload re-resolves the assets. Changing the declaration itself requires a restart.

`tintShaft` and `tintCogwheel` default to true. Setting either false uses neutral white for
that material's base tint in item, block, standard rotating and Flywheel paths; network debugging
and stress feedback remain active. Ordinary attached-upgrade components retain their native
authored model and texture layout, except where Create Tiers already renders a generated
partial (such as a tiered belt-pulley shaft). A declaration does not replace arbitrary third-party
model slots or native machine geometry. Java integrations use the immutable
`TierVisuals` declaration via `Tier.builder().visuals(...)`.

### Third-party addon adapters (Java)

Native Create blocks keep their existing exact transformation rules. Addons may register a
`TierComponentAdapters.Adapter` during their mod constructor, before common setup, to opt
into declared compatibility. An adapter identifies an exact third-party registered block ID,
its item/rotating visual policy (`PRESERVE`, `SHAFT_ONLY`, `COGWHEEL` or `FULL`),
and explicit legal source blocks for its replacement states. For example:

```java
TierComponentAdapters.register(new TierComponentAdapters.Adapter(
    ResourceLocation.tryParse("myaddon:encased_relay"),
    TierComponentAdapters.VisualPolicy.PRESERVE,
    List.of(new TierComponentAdapters.Replacement(
        ResourceLocation.tryParse("myaddon:relay")))));
```

A replacement can also supply a state predicate (e.g. for only the supported orientation).
Common setup validates registered block identity, actual ordinary Create kinetic block-entity
type and native state compatibility; invalid or missing IDs fail with an actionable diagnostic.
An adapter does not automatically authorize an upgrade, create recipes, register intrinsic
variants, or change loot. Pack authors still explicitly register the source item/tier variant.
Item aliases that place the same block retain the existing block-alias authorization.

Addon-owned custom placement calls `TierAddonIntegration.placed(serverLevel, pos, sourceStack)`
after successful placement. Wrap a same-position block transformation with
`TierAddonIntegration.transform(serverLevel, pos, () -> ...)` on the server thread. The hook
captures live authorized tier/source identity and transfers it only to a declared legal
destination; it never manufactures items. Normal loot can return the validated source and
the existing tier-preservation path annotates only legitimate drops. Existing generic
explicit upgrades without an adapter retain ordinary attached-tier behavior, not a guarantee
of transformation or visual compatibility. No addon is a required dependency. Addon-specific
encasing/shaft implementations must opt in and verify their own APIs; this is not a claim that
Lazy Shafts or another untested addon is already supported.

## KubeJS API reference

| API | Purpose / constraints |
| --- | --- |
| `registerTier(name, maxRPM, maxSU)` | Register a `createtiers:<name>` tier with white default colors. |
| `registerTierStyled(name, maxRPM, maxSU, color, displayName)` | Register one tier using the same RGB color for shaft and cogwheel. |
| `registerTierStyled(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName)` | Register one tier with separate 24-bit RGB colors. |
| `registerCustomTier(namespace, name, maxRPM, maxSU)` | Register a custom namespaced tier ID. Generated component names still use `name`. |
| `registerCustomTierStyled(namespace, name, maxRPM, maxSU, color, displayName)` | Custom-ID styled form with one shared color. |
| `registerCustomTierStyled(namespace, name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName)` | Custom-ID styled form with separate colors. |
| `registerTiers([{ name, maxRPM, maxSU, shaftColor?, cogwheelColor?, displayName?, specialized?, components?, visuals? }, ...])` | Atomic batch tier registration. `shaftColor` defaults to white; `cogwheelColor` defaults to the shaft color; `displayName` defaults to `name`; `specialized` defaults to false; `components` defaults to all families; `visuals` is optional. |
| `registerTierUpgrade(item, tier)` | Authorize one item+tier pair and enable the default fallback recipe. The tier must already exist. |
| `registerTierUpgrade(item, tier, defaultRecipe)` | Same, with explicit fallback-recipe control. |
| `registerTierUpgrades([{ item, tier, defaultRecipe? }, ...])` | Atomic batch authorization; `defaultRecipe` defaults to `true`. All referenced tiers must already exist. |
| `tieredItem(item, tier)` | Return a **fresh** tiered output stack for an already-registered item+tier pair. Intended for `server_scripts` recipe outputs. |
| `getTier(name)` | Return a tier from the default `createtiers` namespace. |
| `getAllTiers()` | Return all registered tiers in capability order. |
| `tierExists(name)` | Check the default `createtiers` namespace. |

Bare tier names in upgrade APIs, such as `'advanced'`, resolve to `createtiers:advanced`; a full namespaced tier ID may also be used. Use full namespaced item IDs such as `create:large_water_wheel`.

`getTier(name)` and `tierExists(name)` are convenience helpers for the default `createtiers` namespace. `getAllTiers()` includes custom-namespaced tiers as well.

## Tiering ordinary Create components

`registerTierUpgrade` authorizes an existing Create block item to carry a selected tier while keeping the original Create block and block-entity implementation.

A direct upgrade target must satisfy all of these runtime checks:

1. the item exists and is a `BlockItem`;
2. the block creates a block entity;
3. that block entity is a Create `KineticBlockEntity`;
4. the block is not a speedometer/stressometer gauge;
5. the block is not already an intrinsic Create Tiers tier block.

Rather than relying on a static "supported blocks" list, treat those five checks as authoritative for the installed Create version. `create:large_water_wheel` is a verified example of a direct target; other item-backed Create blocks are accepted only when their live implementation passes the same validation.

Block-item aliases for the same block share upgrade authorization. For example, authorizing either `create:gearbox` or `create:vertical_gearbox` permits that block to retain the tier through placement, wrench rotation and the orientation-specific dropped item. Fallback recipes remain attached to the item registrations you declare.

### Direct upgrade targets vs compatibility states

Not every Create state that participates in tier behavior is a valid `registerTierUpgrade` target.

| Category | Examples | How it is handled |
| --- | --- | --- |
| Direct upgrade target | `create:large_water_wheel`, other item-backed `KineticBlockEntity` blocks | Register the item+tier pair with `registerTierUpgrade`. |
| Intrinsic generated block | Create Tiers shaft/cogwheel/gearbox/clutch/etc. | Created by `registerTier`; do not register it again as an attached upgrade. |
| Temporary transformation state | belt pulley segments, powered shafts created for Steam Engines | Tier/source data is inherited only from a legitimate source block during the Create transformation. These states are not independently upgradeable. |
| Compatibility mechanism | Steam Engine block interacting with its shaft | The Steam Engine itself is **not** a valid upgrade target because its block entity is not a `KineticBlockEntity`; Create Tiers supports the shaft/powered-shaft transformation around it. |
| Observation device | speedometer, stressometer | Explicitly excluded so Create Tiers' unlimited-RPM observation behavior remains intact. |
Belts should therefore not appear in a pack's `registerTierUpgrade` list: belt segments do not have a normal block item to authorize. Their tier behavior exists only while they replace/contain a supported shaft source.

## Upgrade recipes and progression

Upgrade authorization and recipe choice are separate. Registering a legal item+tier pair answers **what may exist**; recipe scripts decide **how players obtain it**.

With the default behavior:

```javascript
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'advanced')
```

Create Tiers generates a shapeless fallback recipe using the **base item plus the target tier's shaft**. The tiered shaft is consumed.

The default fallback recipe does **not** enforce a Basic -> Advanced -> Elite chain. If both Advanced and Elite are registered with default recipes, the player can craft either target directly from the base item using that target tier's shaft.

For strict pack progression, disable fallback recipes and define the intended path yourself:

```javascript
// kubejs/startup_scripts/create_tiers.js
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'advanced', false)
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'elite', false)
```

Then put the custom recipes in `kubejs/server_scripts`.

### Custom recipe output

`tieredItem(item, tier)` can be used as the output of shaped crafting, Create Mechanical Crafting, or another KubeJS-compatible recipe type:

```javascript
// kubejs/server_scripts/create_tiers_recipes.js
ServerEvents.recipes(event => {
  const advancedWheel = CreateTiers.tieredItem('create:large_water_wheel', 'advanced')

  event.shaped(advancedWheel, [
    'ABA',
    'BCB',
    'ABA'
  ], {
    A: 'minecraft:diamond',
    B: 'create:precision_mechanism',
    C: 'create:large_water_wheel'
  })
})
```

`tieredItem` rejects item+tier pairs that were never registered.

### Item-data preservation

The built-in Create Tiers fallback recipe finds the actual base input stack, copies it, sets the output count to one, and then adds/replaces the Create Tiers tier field. Existing item NBT/components on that input are therefore preserved unless the tier field itself is being replaced.

`CreateTiers.tieredItem(item, tier)` is different: it starts from a **new `ItemStack` of the requested item** and applies the tier. A normal custom recipe whose output is `tieredItem(...)` therefore does **not** automatically copy arbitrary NBT/components, custom names, or other data from the recipe input.

If a custom progression recipe must preserve arbitrary input data, its recipe logic must explicitly copy/transfer the desired data from the input stack. `tieredItem(...)` alone only creates the registered tiered output.

## Runtime tier preservation

The resulting upgraded stack keeps the original Create item identity and stores the selected tier in block-entity item data/components. Normal placement transfers it into the Create `KineticBlockEntity`; breaking that upgraded block preserves the registered tier on the matching dropped item.

Create's `PlacementOffset` helpers are tier-aware. Recipe-produced upgraded shafts retain their tier through normal shaft-extension placement and direct shaft-on-Steam-Engine placement. Only the authorized Create Tiers tier payload is replayed after helper placement; arbitrary held-item block-entity data is not copied by that helper path.

Itemless states cannot mint tiers. Belt pulleys and powered shafts may carry a tier only while temporarily replacing a legitimate source block. Persisted source provenance is validated against the live replacement state, preventing unrelated kinetic block entities from claiming a shaft source to borrow its tier.

Native tiered shafts also participate in Create's shaft-only interactions, including shaft-on-middle-belt pulley creation and Steam Engine shaft conversion. Registered upgraded vanilla shafts receive equivalent tier-preserving handling. Wrenching a tiered pulley back into a middle belt clears tier/source state and returns the corresponding intrinsic or upgraded shaft item.

Direct mining of encased, powered and girder forms annotates the legitimate original source item with its authorized tier. Other loot, stack counts and empty-loot conditions keep their normal meaning. Belt extension, merging, splitting, unsuccessful splitting and shortening preserve the exact moved, consumed or refunded pulley identity.

Schematic data and payment use the same tier/source identity. An upgraded blueprint requires a correctly upgraded source item; an ordinary item cannot purchase an upgraded machine. Supported safe schematic serialization retains that identity. A custom schematic requirement that cannot expose a consumed source item is rejected instead of printing an unpaid tier. Survival Schematicannons require full payment for supported tiered belt chains before launching them. Paid pulley identities survive flight serialization, placement and recovery; incompatible or incomplete chains are rejected before charging stock. Written material checklists distinguish ordinary, attached-tier and intrinsic components and count extractable stock.

## Rendering and UI

Upgraded components inherit the tier's custom colors. In-world kinetic rendering keeps Create's casing/base materials intact while coloring the mechanical parts exposed by Create's renderer. Recipe-produced upgraded item models use general `shaftColor` tinting where appropriate, while mixed-material models retain selective shaft/cogwheel tint channels.

Tiered Rotation Speed Controllers keep Create's dedicated large-cog coupling and use a compact signed numeric input from `-Max RPM` through `+Max RPM` (excluding zero), avoiding Create's wide fixed value board at high tier limits. Pending text, cursor, selection and validation survive window resizing.

Native components retain Create's overstress/recovery and supported diagnostic colors in both rendering backends. Attached item tinting uses dedicated internal channels, so an addon's existing ordinary color channels and item-color provider remain available. Tiered encased components reuse their source Create casing's model wrapper and connected-face policy.

## Jade

Jade integration is **optional**. When Jade is installed, Create Tiers appends authoritative server-side tier information to Jade's existing Create tooltip:

- effective tier display name;
- Max RPM;
- Max SU.

Untiered Create blocks receive no extra Create Tiers Jade lines.

## Generated resources

Create Tiers generates models, blockstates, translations, mining tags, and block loot for registered native tier components at runtime. Forge 1.20.1 and NeoForge 1.21.1 use their version-correct resource/data-pack layouts.

Generated upgrade recipe IDs retain the existing `createtiers:tier_upgrade/<tier namespace>/<tier path>/<item namespace>/<item path>` form when both paths have no slash. If either path contains a slash, the ID is now `createtiers:tier_upgrade_nested/<tier namespace>/<escaped tier path>/<item namespace>/<escaped item path>`, where underscore becomes `_u` and slash becomes `_s`. For example, `pack:alloy/steel` plus `create:shaft` generates `createtiers:tier_upgrade_nested/pack/alloy_ssteel/create/shaft`. Update authored removals and overrides of affected nested-path fallback recipes; ordinary IDs and explicit custom recipes are unchanged.

Generated packs provide defaults below authored resource packs and datapacks. A normal higher-priority pack can replace generated models, textures, names, recipes and loot; replacement mining tags can remove generated entries. Saved pack selections from earlier versions are normalized without reordering the authored packs.

Grayscale textures retain the effective source animation/texture metadata. Parent-only source models inherit their geometry and texture aliases before tier colors are applied; authored non-mechanical material faces remain unchanged. Tier names containing valid resource-path separators use Minecraft's corresponding translation keys.

Standard Create encasings are discovered from Create's own encasing registry rather than maintained as an andesite/brass-only list. Special non-registry encasings such as the metal-girder shaft are handled explicitly when their interaction/loot semantics differ.

The legacy Java `Tier.getMaxCapacity()` helper saturates at `Integer.MAX_VALUE` instead of overflowing. It remains a derived compatibility helper; `getMaxSU()` is the actual network cap and keeps the full supported positive integer range.

## World registry and tier migration

Back up a world and retain its original startup scripts before updating the tier registry.
Create Tiers records the intrinsic block/item IDs in a world-local registry manifest before
opening the world. A later removal or rename is rejected before normal chunk loading rather
than silently replacing an existing intrinsic component. Forge also rejects missing
Create Tiers block/item mappings in the native missing-mapping event. The manifest cannot
retroactively identify lost registry IDs in a legacy world that was opened without its
original declarations; restore those declarations before the first update.

Unknown or unauthorized attached-tier/source IDs are stored as inactive, versioned
CreateTiersUnresolvedIdentity metadata associated with the original block ID. They grant
no tier, replacement provenance, recipe or schematic authorization while unresolved.
Restoring a compatible registration can reactivate the identity only after current
authorization and source validation. Replacing the upgrade explicitly clears its previous
inactive tier. Matching legitimate item drops retain inactive metadata; authored empty
or unrelated loot does not create replacement items. Resolve inactive provenance before
transforming or destroying the affected component. Schematic material collection rejects
unresolved identities rather than treating them as ordinary paid components.

A deliberate intrinsic-ID rename/removal requires migration of actual world chunks,
inventories, schematics and datapacks on a backup. Do not delete the registry manifest
as a substitute for migration. Ordinary capability changes with unchanged IDs are allowed.

## Kinetic network persistence

Tiered networks save raw generator capacity separately from Create's effective,
tier-clamped capacity. The dimension's `createtiers_networks` saved data records
the generation UUID, member count, total stress and tier limits for each managed
network. These totals take precedence even if the first chunk to reload was saved
before the first tier was added. A returning member needs a matching network ID
and generation to restore offline power.

Removing a source leaves a persistent record even if no members remain loaded.
An older consumer cannot restore the removed generator's power from Create's
saved capacity. A replacement motor at the same position starts a new source.
Old connections must reconnect through Create before they can transmit rotation.

Chunk unloading suspends a member without forcing its chunk to load. Adding or
removing a member revokes unverified offline power. Unloaded stress and tier
limits still apply until matching members return. If their identity cannot be
verified, the network can remain conservatively capped. Ordinary networks
without tier constraints retain Create's native behavior.

## Schematic transaction recovery

Paid schematicannon placement and detached refund delivery use a world-local,
checksummed transaction journal. Extraction starts only after its intent has
been durably admitted. The printer checks the target again before extraction.
If another builder has finished it, the cannon abandons the prepared payment
and advances without consuming stock. Placement and refunds retain transaction identities;
refund receipts also have individual identities. Journal writes are batched
off the server tick thread. A failed admission does not authorize extraction.

Minecraft saves chunks, inventories, block entities, dimension data and
entities separately. The journal does not make those stores atomic. After an
unclean shutdown, unresolved transactions are quarantined instead of
automatically replayed or refunded. The affected cannon origin remains blocked
until an operator reviews its actual persisted state. A clean, completed
server shutdown checkpoints the journal.

Recovery inspection requires operator permission level 2; acknowledgement
requires level 4. Both lists accept an optional zero-based page (20 records per
page). The transaction journal is world-wide; escrow listing, inspection and
acknowledgement are scoped to the current dimension.

- `/createtiers recovery list [page]`
- `/createtiers recovery escrow [page]`
- `/createtiers recovery inspect <transaction>`
- `/createtiers recovery acknowledge <transaction> <fingerprint>`
- `/createtiers recovery inspect_escrow <entry>`
- `/createtiers recovery acknowledge_escrow <entry> <fingerprint>`

The escrow list prints a copyable entry UUID, parent transaction UUID and
`PENDING` or `QUARANTINED` before the bounded payload. Only quarantined entries
can be inspected or acknowledged. For example, copy the UUID printed after
`entry=` (not `parent=`) from `/createtiers recovery escrow 0`, run
`/createtiers recovery inspect_escrow <entry>`, and use its exact 64-character
dry-run fingerprint in `/createtiers recovery acknowledge_escrow <entry> <fingerprint>`
after manually reconciling that entry. A mismatch or insufficient permission
leaves the evidence untouched. Acknowledging the parent transaction is a
different, broader operation. Entry acknowledgements match the dimension,
entry UUID and exact evidence fingerprint across restarts. Changed evidence
or a legacy entry acknowledgement without a valid fingerprint requires fresh
inspection. If ownership changes during a refund, check the dispute snapshot
against the remaining receipts and delivered items before reconciling.

Live escrow claims that share a receipt ID are quarantined before payment.
The escrow list and inspection commands show the shared receipt ID, origin,
dimension and a short item summary before the full evidence preview. Check
both claims before acknowledging either one. Attached belt refunds check every
receipt against detached escrow in the same dimension. A collision blocks
both claims. Before spawning the first item, recovery decodes every unpaid
stack, including those beyond the current batch of 16. An unreadable stack
leaves the payment intact for inspection. A nonempty list of the wrong
element type is quarantined. A genuinely empty payment can complete.

The dimension saves unpaid receipt reservations across batches, denied
spawns and reloads. Each reservation records the parent transaction, origin
and receipt fingerprint. The cannon retains the items until delivery or
handoff to detached escrow. A competing claim blocks delivery even before
the cannon loads again. Resolving the competing escrow entry alone does
not clear the attached parent's reservation.

A retry or handoff must match the full set of outstanding reservations.
Only exact receipts already recorded as paid may appear in addition to that
set. Recovery skips those receipts without spawning another item. Loading
identical reservation rows keeps one copy. Divergent rows for the same
receipt and malformed rows appear as escrow conflicts with their original
data under `CreateTiersReservationEvidence`. Inspect each entry and the
affected parent transactions before acknowledging a conflict.

A completed entry can be suppressed automatically only when its dimension,
parent transaction, entry ID and original evidence match. The server retains
the most recent 4,096 completion fingerprints for the session. A completed ID
whose proof has expired requires operator review if it reappears.

Acknowledgement records an explicit operator decision and never creates an
item refund. Back up the world, inspect the transaction and its evidence,
and reconcile the actual inventory, placed blocks, and retained receipts
before acknowledging. Legacy flights and retained receipts that predate write-ahead admission are
quarantined with stable, dimension-scoped identities. Unknown item data is
retained rather than decoded and discarded. Individual escrow conflicts expose
a dry-run fingerprint, so an operator can reconcile one entry without discarding
other receipts from the same paid shot. Acknowledgement is durable and audited,
and does not perform extraction, placement or refund. On startup, large journal
files are compacted through atomic replacement while retaining unresolved
evidence and acknowledgement tombstones. Completed flights and refund
entries release live payment records and futures after their last dependent
escrow retires; compact replay identities and the original durable journal
remain until a safe checkpoint.

New frames use CTJ2 framing with an independently checksummed header and
payload. Complete CTJ1 frames remain readable. A corrupt complete header or
payload, or an incomplete legacy frame whose length cannot be trusted, fails
closed without rewriting or truncating the original journal. Only a verified
incomplete CTJ2 trailing append can be discarded automatically. Do not delete
the journal to bypass recovery or downgrade a world containing CTJ2 frames;
back up the complete world and preserve the damaged file for recovery. A
checksum failure or unsuccessful journal write never authorizes extraction.

## Compatibility credit

Thanks to [@MoonScenty](https://github.com/MoonScenty) for creating [CreateTiersEngineCompat](https://github.com/MoonScenty/CreateTiersEngineCompat), sharing the tiered-shaft belt/Steam-Engine compatibility work, and explicitly giving permission for that work to be integrated or adapted into Create Tiers. The final compatibility implementation in Create Tiers is native and independently maintained; this credit acknowledges the reference work and permission rather than implying the current code is a direct copy.

## License

MIT. See [LICENSE](LICENSE) for the full text.
