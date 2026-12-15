# Upgrades and recipes

[All guides](README.md) · [Project home](../README.md)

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

For strict progression, use `defaultRecipe: false` in a batch or pass `false` as the third argument to each registration.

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

---

[Next guide · Textures and models](visuals.md)
