# Java addon adapters

[All guides](README.md) · [Project home](../README.md)

## Build against the development API

Use Create Tiers 0.4.0 for this API. Version 0.3.5 lacks `CreateTiersAPI`. Run `./gradlew addonApiJar compileAddonExample` and
use the matching loader's `build/addon-api/` JAR as a **compileOnly** dependency
alongside Minecraft and Create in named development mappings. Keep the full Create Tiers
mod in the runtime. Never bundle or install the API JAR as a mod.

For local Maven use, run `./gradlew publishAddonApiPublicationToMavenLocal` and add
`mavenLocal()` to your development repositories. The default coordinates are
`com.createtiers:create-tiers-api-<target>:<mod_version>-dev-SNAPSHOT`, where
`<target>` is `forge-1.20.1` or `neoforge-1.21.1`. For example, use
`compileOnly "com.createtiers:create-tiers-api-forge-1.20.1:0.4.0-dev-SNAPSHOT"`.
Pass `-PaddonApiVersion=...` to override the development version. No public repository is required.
For an optional dependency, isolate these calls in a compatibility class and load it
only when the matching Create Tiers version is present.

## Support pack-defined tiers

Call these methods once from your mod constructor on both physical sides. Pass registry
IDs so registration does not depend on when your deferred blocks become available.

```java
CreateTiersAPI.registerComponent(ResourceLocation.tryParse("myaddon:relay"));
CreateTiersAPI.registerComponent(ResourceLocation.tryParse("myaddon:press"),
        entry -> entry.tier().getMaxRPM() >= 256, false);
CreateTiersAPI.onTiersReady(ResourceLocation.tryParse("myaddon:catalog"),
        entries -> entries.forEach(entry -> LOGGER.info("Available tier {}", entry.id())));
```

The first declaration authorizes the relay for every startup tier, including specialized
tiers. The second filters the press by RPM. These rules add upgrades to eligible kinetic
block items. They do not remove any explicit pack upgrades. Existing item/tier pairs
keep their recipe settings. Leave the last argument false for pack-owned recipes.
For the default recipe, pass true and filter to tiers that generate
`TierComponentFamily.SHAFTS`. A missing shaft fails startup.

At block registration, Create Tiers freezes the tier list, calls listeners in key order
with an immutable snapshot sorted by RPM, SU and ID, then resolves filters and freezes
upgrades. An empty pack gives listeners an empty list. Use deterministic filters on
both sides. Do not register more components or tiers inside the callback. For explicit
upgrade registration from a callback, check `TierUpgradeRegistry.isRegistered` first.

Read the current tier from an addon machine when calculating its own behavior.
For example, a press can take half as many ticks at high tiers.

```java
int ticks = CreateTiersAPI.behavior(blockEntity,
        tier -> tier.getMaxRPM() >= 512 ? 20 : 40, 40);
```

The last value applies when there is no tier. `CreateTiersAPI.tierOf(blockEntity)`
returns an optional for other uses. Your machine applies the result. This does not
change network limits or tick other machines.

## Generate an addon family

Use a family when each tier needs a distinct registered block and item. The
[example relay](../common/src/adapterAcceptance/java/com/createtiers/adapterfixture/GeneratedRelay.java)
compiles against the API JAR and runs in both loader GameTest fixtures.

```java
CreateTiersAPI.registerFamily(ResourceLocation.tryParse("myaddon:fixed_relay"),
        entry -> true, entry -> new GeneratedRelay(entry.tier(), TYPE::get));
```

For a tier named `steel`, this registers `myaddon:fixed_relay_steel` as a block and
a block item. Return a fresh kinetic block implementing `TieredNativeKineticBlock`
with the exact supplied tier. Resolve its expected block entity type lazily.
Override `Family.createItem` to supply a custom BlockItem for that block. Your addon
owns its models, translations, loot, recipes and creative tab entries. Keep generated
names stable across updates because changing them changes saved registry IDs.
The built-in KubeJS component names remain unchanged.

## Placement, transformations and visuals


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
variants, or change loot. Register the source item/tier variant through the API above or a pack script.
Item aliases that place the same block retain the existing block-alias authorization.

Addon-owned custom placement calls `TierAddonIntegration.placed(serverLevel, pos, sourceStack)`
after successful placement. Wrap a same-position block transformation with
`TierAddonIntegration.transform(serverLevel, pos, () -> ...)` on the server thread. The hook
captures live authorized tier/source identity and transfers it only to a declared legal
destination; it never manufactures items. Normal loot can return the validated source and
the existing tier-preservation path annotates only legitimate drops. Existing generic
explicit upgrades without an adapter retain ordinary attached-tier behavior, not a guarantee
of transformation or visual compatibility. No addon is a required dependency.

## Create: Additional Logistics 1.4.5

Both loader targets detect [Create: Additional Logistics](https://modrinth.com/mod/create-additional-logistics)
automatically. The integration runs only for version 1.4.5. No addon JAR is bundled.
When it is present, every configured tier is available for the following items.

| Item | Supported variants |
| --- | --- |
| Lazy Shaft | Bare and all five casings |
| Lazy Cogwheel | Small and large, bare and all five casings |
| Flexible Lazy Shaft | Undyed and all 16 dyes, bare and all five casings |
| Package Accelerator | Ordinary attached kinetic tier |

The five casings are andesite, brass, copper, industrial iron and weathered iron.
Casings keep the source item's identity. Apply upgrades to the **uncased** item.
For example, use `createadditionallogistics:red_flexible_shaft` for the red variant.
Pack authors supply recipes. A pack's explicit recipe setting takes priority.
The integration leaves the addon's native visuals, dye connectivity, port controls,
rotation direction and package logic in charge. It does not tier non-kinetic logistics
devices or add new recipes for recoloring tiered items.

### Why lazy segments have separate storage

The [Forge implementation](https://github.com/KhloeLeclair/CreateAdditionalLogistics/tree/32cfb841378b7bd5b7e55726b3de8c7e907bffad/src/main/java/dev/khloeleclair/create/additionallogistics/common/content/kinetics/lazy)
and [NeoForge implementation](https://github.com/KhloeLeclair/CreateAdditionalLogistics/tree/b96c27a72c51dd2e41b75d8945863774a68a0f6a/src/main/java/dev/khloeleclair/create/additionallogistics/common/content/kinetics/lazy)
can omit the block entity in a shaft's middle or when a flexible shaft has no active ports.
Create Tiers saves paid segment positions, source IDs and tier IDs per dimension in
`createtiers_lazy_segments`. Keep this data with its world. Each full CAL graph walk
reconciles the loaded segments. Inactive segments contribute the lowest RPM and SU
limits to the active endpoints without granting the endpoints tiered drops. A
reactivated segment recovers its own tier. Endpoints retain their last known limits
across incomplete walks and recheck chunk availability every ten ticks when a
network spans a boundary. No chunk is force-loaded. Missing tier IDs remain inactive
on the matching dropped item until a compatible registration is available again. Native loot must return the correct
source item before it receives the corresponding tier.

### Reproduce the optional server tests

Put the original 1.4.5 releases for [Forge](https://modrinth.com/mod/create-additional-logistics/version/j5Gbthe0)
and [NeoForge](https://modrinth.com/mod/create-additional-logistics/version/soesZiME)
in one directory. Keep the original filenames.

```sh
./gradlew --no-parallel gameTestAllTargets -PcalTestDir=/absolute/path/to/jars
```

Check for `CT_CAL_PASS:120-states-and-lazy-reactivation` on each loader. The test
covers the 120 bare and encased block IDs, native loot and wrench decasing, ordinary
red flexible shaft placement and port cycling, replacement cleanup, Package Accelerator
attachment, and a three-shaft line that becomes inactive in the middle and reactivates.
Run again without the property to check addon-absent startup. Without the property the test returns early if the addon is absent.
When the property is set, a missing JAR or unloaded addon fails the run.

The Package Accelerator's custom body follows its six facings on both loaders.
Other client visuals, full chunk unload cycles, contraption movement, schematic
reconstruction, world restarts and multiplayer still need separate validation. In particular,
position-based data for inactive segments does not follow arbitrary world edits.


## Capacity values

The legacy Java `Tier.getMaxCapacity()` helper saturates at `Integer.MAX_VALUE` instead of overflowing. It remains a derived compatibility helper; `getMaxSU()` is the actual network cap and keeps the full supported positive integer range.

## Migrating renderer mixins for 0.3.2

Remove redirects of `CachedBuffers.partial(PartialModel, BlockState)` in
`TieredKineticBlockEntityRenderer.renderShaft`, `renderPoweredShaft`,
`renderCogwheel` and `renderEncasedShaft`. Both loaders already used
`partialFacingVertical` in v0.3.1, following [the orientation fix](https://github.com/UpperMoon0/Create-Tiers/commit/2f0c3427044977bc207d32611d720f925c334d24).
A required redirect with zero matching calls can abort renderer registration
before the title screen.

For a multi-version addon, keep the old redirect in a separate client mixin.
In `IMixinConfigPlugin.shouldApplyMixin`, allow that mixin only for loader and
Create Tiers builds whose bytecode you verified still calls the old descriptor.
Skip it for unknown builds and when the mod is absent. Read loader metadata
without loading the target renderer. Setting `require = 0` alone can still apply
a stale transform if a matching call reappears.

Let Create Tiers orient vertical partials toward positive X, Y or Z (east, up or
south) based on the block axis. Signed speed controls spin. Applying a second
axis transform or flipping the facing for negative RPM can invert the model.
Gearboxes use face-oriented half shafts, skip the casing axis and derive each
port's signed rotation from the source face. Flywheel uses separate visuals and
skips the fallback renderer when visualization is active.

See the [client probes](testing/neoforge.md#renderer-migration-probes) for the
failure signature and reload checks.

## Expose a moving part to pack makers

Register aliases during initialization before the first resource load. Use the
block ID and the model location passed to Create or Flywheel.

```java
com.createtiers.api.VisualPartRegistry.register(blockId, "ram", ramPartial.modelLocation());
```

This exposes `visuals.components['addon:press'].ram` for a block named
`addon:press`. Shared names, `body` and `inventory` are reserved. Aliases
describe existing partials. For a bespoke renderer, call
`PartRendering.find(kineticBlockEntity, ramPartial.modelLocation())` in client
code and use the returned partial when non-null. Keep your native transforms
and lighting, and avoid a second color multiply on a precolored model.

---

[Next guide · Playing with tiers](gameplay.md)
