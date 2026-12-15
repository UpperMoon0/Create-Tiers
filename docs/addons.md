# Java addon adapters

[All guides](README.md) Â· [Project home](../README.md)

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

## Capacity values

The legacy Java `Tier.getMaxCapacity()` helper saturates at `Integer.MAX_VALUE` instead of overflowing. It remains a derived compatibility helper; `getMaxSU()` is the actual network cap and keeps the full supported positive integer range.

---

[Next guide Â· Playing with tiers](gameplay.md)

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
