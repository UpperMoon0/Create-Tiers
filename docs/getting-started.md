# Pack-author quick start

[All guides](README.md) · [Project home](../README.md)

Create Tiers ships without preset tiers. A pack must register them through KubeJS or a Java addon. The three tiers below are examples. They appear only in installations that load the script.

Use the inline scripts below **or** the linked example files. Installing both registers the same tiers twice.

## Register tiers before upgrades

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

The three tiers above also generate three transmission clutches and three reversible cartridges. Configure [automatic pairs](transmissions.md#automatic-pairs) before [opening the world](migration.md#transmissions-in-035) if you want different pairings.

Forge 1.20.1 checks the tier IDs, names, limits, specialization, generated components, upgrade declarations and resolved transmission profiles during login. A `createtiers:registry` channel rejection means the two sides need compatible builds and matching startup definitions. Compare the client and server startup scripts and addon versions, then restart both. Registration order, colors and client resource packs do not affect this check.

Tiers without the `shafts` component must use `defaultRecipe: false` and a custom recipe. A fallback recipe consumes the generated tier shaft, so registration rejects the entire upgrade batch if that ingredient would be missing.

If `defaultRecipe: false` is used, put the actual crafting or machine recipes in **`kubejs/server_scripts`**. Recipe scripts are separate from startup registration; they do not create tiers or authorize new item+tier variants.

## Craft your first tiered shaft

Save this companion script as `kubejs/server_scripts/create_tiers.js` to give the first two shafts survival recipes.

```javascript
ServerEvents.recipes(event => {
  event.shapeless('createtiers:shaft_basic', ['create:shaft', 'minecraft:copper_ingot'])
  event.shapeless('createtiers:shaft_advanced', ['create:shaft', 'minecraft:iron_ingot'])
})
```

With the inline startup script, craft a Create shaft with an iron ingot, then combine the Advanced shaft with a large water wheel. The fallback recipe consumes the shaft. The Elite wheel still needs a custom recipe because its fallback is disabled.

## Why two shafts can look alike

The generated `createtiers:shaft_advanced` and a `create:shaft` carrying the Advanced tier are distinct items. Registering `registerTierUpgrade('create:shaft', 'advanced')` alongside the generated shaft can show both in the creative tab. Press **F3 + H** and hover over each to compare item IDs. For a single entry, keep the generated shaft and omit the extra upgrade registration when designing the pack. The fallback recipe requires the generated shaft.

## Example files

To use the four-tier example instead, copy [the example kubejs folder](../examples/kubejs) into your instance and restart. The scripts have different roles.

- [Startup example](../examples/kubejs/startup_scripts/example.js) registers four tiers and enables the Advanced **regular** water wheel fallback.
- [Recipe example](../examples/kubejs/server_scripts/example_recipes.js) supplies the starter shafts and a custom Advanced **large** water wheel recipe.

---

[Next guide · Tier configuration and KubeJS API](tiers.md)
