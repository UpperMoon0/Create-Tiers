# Tier configuration and KubeJS API

[All guides](README.md) · [Project home](../README.md)

Ordinary tiers with shafts get reversible [mechanical transmissions](transmissions.md)
automatically. Use `CreateTiers.configureTransformers({automatic: false})` to opt out,
or `CreateTiers.registerTransformer({...})` after registering the two tiers to override a pair.
Choose these settings [before opening a world](migration.md#transmissions-in-034).

## Registering tiers

Tiers must exist before Minecraft freezes the block/item registries. Register them in KubeJS `startup_scripts` or from another mod during initialization. Runtime datapacks cannot create new tier block registry entries.

By default, each `registerTier` creates the canonical native transmission/control family for that tier: shafts and powered-shaft runtime state, cogwheels, large cogwheels, standard Create encasings discovered from the running Create version, gearbox/vertical gearbox, clutch, gearshift, encased chain drive, adjustable chain gearshift, Rotation Speed Controller, and the metal-girder encased shaft.

### Component families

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

### Direct registration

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

### Migrating startup scripts with `level`

In `kubejs/startup_scripts`, remove only the obsolete `level` property from each
`registerTiers` entry. Keep the name, limits, colors and other settings unchanged.
For example, replace `{name: 'basic', level: 1, maxRPM: 64, maxSU: 2048}` with
`{name: 'basic', maxRPM: 64, maxSU: 2048}`. Both resolve to `createtiers:basic`
with 64 RPM and 2048 SU under the compatibility reader.

If you pass through 0.3.2 or 0.3.3, migrate the scripts **before** launching
those versions. The compatibility reader in 0.3.4 accepts a legacy
whole 32-bit number alongside modern entries, logs the entry index and name, and
retains the number only for legacy lookup. It never sets rank or overrides limits.
Strings such as `"1"`, fractions, unknown keys and invalid limits reject the whole
batch. Upgrade entries still reject `level`.

Older positional calls also work without editing the script. For example,
`CreateTiers.registerTier('basic', 1, 64, 2048, 0xff6600, 'Basic')` keeps 64 RPM
and 2048 SU. To migrate, use
`CreateTiers.registerTierStyled('basic', 64, 2048, 0xff6600, 'Basic')`.
Use `registerCustomTierStyled` for namespaced calls. Keep the old arguments
intact until you change methods. Scripts using `getTierByLevel(1)` should switch
to a named lookup before removing the number. Only explicitly supplied levels
are searchable. Duplicate levels return the first tier in registry order and
missing levels return null. Startup never rewrites your files.

The following signatures remain available for older scripts.

- `registerTier(name, level, maxRPM, maxSU)`
- `registerTier(name, level, maxRPM, maxSU, color)`
- `registerTier(name, level, maxRPM, maxSU, color, displayName)`
- `registerTier(name, level, maxRPM, maxSU, shaftColor, cogwheelColor)`
- `registerTier(name, level, maxRPM, maxSU, shaftColor, cogwheelColor, displayName)`
- `registerCustomTier(namespace, name, level, maxRPM, maxSU, color)`
- `registerCustomTier(namespace, name, level, maxRPM, maxSU, shaftColor, cogwheelColor)`
- `getTierByLevel(level)`

Update every client and the dedicated server together. Fully restart them so the
startup registry is rebuilt. `/reload` cannot re-register tiers. Check the startup
log for any remaining legacy warnings before opening an existing world.

### Naming and limits

Tier IDs and generated names must be unique. Generated names must be valid lowercase Minecraft resource paths. `maxRPM` and `maxSU` must be positive whole 32-bit integers. Colors must be 24-bit RGB values from `0x000000` through `0xFFFFFF`. Batch numeric parsing rejects fractional and overflowing values instead of truncating them. In `registerTiers`, a supplied `displayName` must be a non-empty string; custom namespaces must also be valid Minecraft namespaces.

Registration also rejects tiers whose generated names differ only by slash versus dot (for example alloy/steel and alloy.steel), because Minecraft normalizes both to the same language key. Either name remains valid by itself. Existing registry IDs and authored translations are unchanged; if a pack already declares both, resolve the conflict with a deliberate world migration before removing or renaming either tier.

Batch declarations reject unknown keys before committing any entries. Check the entry index and field name in the startup error; for instance, shaftColour and defaultRecipie are not aliases for the documented keys.

`registerCustomTier(namespace, name, ...)` creates a custom lookup ID for integrations. Generated Create Tiers block/item IDs still use `name`, so generated names remain globally unique across namespaces.

## KubeJS API reference

| API | Purpose / constraints |
| --- | --- |
| `configureTransformers({ automatic?, includeSpecialized?, excludePairs? })` | Set [automatic pairing rules](transmissions.md#automatic-pairs) after registering tiers. Each call replaces all previous options. Omitted options revert to defaults. |
| `registerTransformer({ name, inputTier, outputTier, ... })` | Register a [cartridge profile](transmissions.md#configure-a-cartridge) after both tiers exist. An explicit profile suppresses automatic pairing in both directions. |
| `getTierByLevel(level)` | Legacy lookup for tiers registered with an explicit numeric level. [Migrate to named lookups](#migrating-startup-scripts-with-level) before removing levels. |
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

---

[Next guide · Upgrades and recipes](upgrades.md)
