# Java addon adapters

[All guides](README.md) · [Project home](../README.md)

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

[Next guide · Playing with tiers](gameplay.md)
