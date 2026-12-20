## About

**Create Tiers** is a customizable extension for the [Create mod](https://www.curseforge.com/minecraft/mc-mods/create) that adds configurable progression tiers to Create's kinetic system.

Define your own **Max RPM**, **Max Stress Units (SU)**, colors, and progression, then let Create Tiers generate the matching transmission and control components automatically. It is designed for modpacks that want deeper Create progression without tying the pack to a specific technology tree.

Create Tiers was inspired by the tiered kinetic progression found in [Greate](https://github.com/GreateBeyondTheHorizon/Greate), while keeping the system standalone and pack-author controlled.

**Getting started** — The mod ships without preset tiers. Pack authors can use the [KubeJS quick start](https://github.com/UpperMoon0/Create-Tiers/blob/main/docs/getting-started.md) to register tiers and add survival recipes for the shafts used by upgrades. Install matching startup scripts on the client and server, then restart both.

## Key Features

* **Mechanical transmissions** — Bridge two kinetic networks with a clutch and a replaceable cartridge. Ordinary tiers with shafts get reversible pairings by default. [Choose your pairings before opening a world](https://github.com/UpperMoon0/Create-Tiers/blob/main/docs/migration.md#transmissions-in-035). Removing registered parts later can prevent the world from loading.
* **Ponder lessons** — Explore tier limits, transmission assembly and overload recovery in game.
* **Part Finder** — Run `/createtiers visuals open` in a world to inspect active models and copy KubeJS snippets for individual parts.
* **Dynamic Tier Registration** — Register custom tiers during startup with unique names, limits and colors.
* **Custom RPM and Stress Limits** — Give every tier its own Max RPM and Max SU. Max RPM limits the speed a tiered component may receive; the lowest participating tier's Max SU caps the connected kinetic network.
* **Custom Visuals** — Configure shaft and cogwheel colors independently, or use semantic per-tier texture and model overrides with optional tint controls.
* **Generated Create Components** — By default each tier receives its own shafts, small and large cogwheels, gearboxes (including vertical gearboxes), clutches, gearshifts, encased chain drives, adjustable chain gearshifts, Rotation Speed Controllers, and supported encased variants, including metal-girder encased shafts. Select individual native families, or define an attached-upgrade-only tier.
* **Independent Specializations** — Opt in to crossed RPM/SU capabilities without changing ordinary progression rules.
* **Tier Existing Create Machines** — Pack authors can authorize tiered variants of eligible existing Create kinetic blocks with `registerTierUpgrade`, without replacing their normal Create implementation.
* **Create Compatibility** — Tiered shafts retain their tier and source identity through supported belt, Steam Engine shaft and encasing transformations, including belt editing and recovery.
* **Survival and Schematics** — Supported placement and drops retain the tier. Schematicannon material requirements distinguish ordinary, attached-tier and intrinsic components; tiered belts require complete material payment before launch.
* **Rendering and Controls** — Tier colors preserve Create's casing materials and diagnostic feedback. Tiered Rotation Speed Controllers and upgraded creative motors offer signed numeric RPM input.
* **Automatic Resource Generation** — Models, blockstates, translations, mining tags, loot, and other required resources are generated at runtime. Authored resource packs and datapacks can override generated defaults.
* **Addon Integration API** — Java addons can declare exact supported kinetic components, legal transformation sources and visual policies. Generic attachment does not establish compatibility with every addon.
* **Optional Jade Integration** — When Jade is installed, tiered components can show their tier, Max RPM, and Max SU directly in the tooltip.
* **Dependencies** — Create is required. KubeJS is the supported scripting route for pack configuration; other mods can register tiers through the Java API. Jade is optional.

## World and pack configuration

Ordinary tiers and existing registry IDs remain unchanged by default. For advanced pack configuration, the optional startup fields `specialized`, `components`, and `visuals` provide independent RPM/SU choices, native component-family selection, and tier-scoped textures/models. Refer to the [visual resource guide](https://github.com/UpperMoon0/Create-Tiers/blob/main/docs/visuals.md) for semantic roles and examples.

Back up existing worlds before changing tier names or generated component families. The registry manifest protects against missing intrinsic IDs. Schematic payment recovery quarantines ambiguous transactions after an unclean shutdown instead of risking duplicate refunds; use the documented operator inspection and reconciliation commands.

## Supported Versions

Current dependency targets:

* **Minecraft 1.20.1** — Forge 47.4.16 baseline — Create 6.0.8 — Java 17 — KubeJS 2001.6.5-build.16
* **Minecraft 1.21.1** — NeoForge 21.1.228 baseline — Create 6.0.10 — Java 21 — KubeJS 2101.7.2-build.363

These are configured dependency targets, not a guarantee of compatibility with every Create version or full modpack. See the [verification and pack compatibility notes](https://github.com/UpperMoon0/Create-Tiers/blob/main/TESTING.md) for the scope of verification.

## KubeJS Integration

Tier definitions belong in `kubejs/startup_scripts`. Register tiers before registering upgrade variants.

```javascript
// kubejs/startup_scripts/create_tiers.js

CreateTiers.registerTiers([
    {
        name: 'crude',
        maxRPM: 128,
        maxSU: 512,
        shaftColor: 0x707572,
        cogwheelColor: 0x6B4E2C,
        displayName: 'Crude'
    },
    {
        name: 'basic',
        maxRPM: 256,
        maxSU: 2048,
        shaftColor: 0x936C3D,
        cogwheelColor: 0xBCBCBC,
        displayName: 'Basic'
    },
    {
        name: 'refined',
        maxRPM: 512,
        maxSU: 8192,
        shaftColor: 0xA995BB,
        cogwheelColor: 0x49EAD6,
        displayName: 'Refined'
    }
])

// Optional: allow an existing Create kinetic block to carry a tier.
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'refined')
```

Changing tier or upgrade registrations requires a **full client/server restart**. `/reload` is not sufficient. Ship identical startup definitions to clients and dedicated servers.

Tier names must be unique valid lowercase Minecraft resource paths. RPM and SU must be positive whole 32-bit integers. Colors are 24-bit RGB. Among ordinary tiers, higher RPM requires equal or higher Max SU. Use `specialized: true` for independent limits. Legacy integer levels remain available for lookup in 0.4.0 and have no effect on progression.

### Upgrade recipes and progression

Registration authorizes an item+tier pair; it does not define a mandatory progression chain. The default shapeless recipe consumes the base item and the target tier's shaft, and preserves the base item's existing data apart from the replaced tier field. To enforce your own progression, disable the fallback recipe in the startup script:

```javascript
// Alternative to the default upgrade registration above (do not register twice).
CreateTiers.registerTierUpgrade('create:large_water_wheel', 'refined', false)
```

Then define a custom recipe in `kubejs/server_scripts`:

```javascript
ServerEvents.recipes(event => {
    const wheel = CreateTiers.tieredItem('create:large_water_wheel', 'refined')
    event.shaped(wheel, [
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

`tieredItem` creates a fresh output stack for an already-authorized pair. Custom recipes must explicitly transfer input NBT/components if needed; the helper does not copy that data automatically.

### Eligible components

Generated transmission components have intrinsic tiers. Machines and generators are not automatically generated: authorize eligible existing block items backed by Create's `KineticBlockEntity`. Speedometers, stressometers and already-intrinsic tier blocks are excluded. Belt segments and Steam Engine blocks are not direct upgrade targets; their supported shaft transformations retain the source tier. Gearbox item aliases share block-level authorization.

### Addon compatibility in 0.4.0

With Create: Additional Logistics 1.4.5 installed, all configured tiers are available for Lazy Shafts, Flexible Shafts (including all dyes), small and large Lazy Cogwheels and Package Accelerators. Upgrade the uncased item. Supply recipes in your pack. The five supported casings retain the original source item.

Addon developers can use the [Java API](https://github.com/UpperMoon0/Create-Tiers/blob/main/docs/addons.md) to generate families and register upgrades. Review [world migration](https://github.com/UpperMoon0/Create-Tiers/blob/main/docs/migration.md#addon-families-in-040) before removing or renaming families.

## For Modpack Authors

Create Tiers is intended to be progression-friendly without forcing a specific pack design:

* Use only the generated tiered transmission family.
* Add tier limits to selected existing Create machines.
* Build strict Basic → Advanced → Elite style progression with custom recipes.
* Use completely custom tier names, limits, colors, and balancing.
* Keep ordinary untiered Create components at Create's normal configured RPM limits; connecting them to a higher-tier network does not raise their limits.
* Override generated assets, loot, tags and recipes using higher-priority authored packs.

## Documentation and Support

* [Pack-author guide and KubeJS API reference](https://github.com/UpperMoon0/Create-Tiers/blob/main/docs/README.md)
* [Changelog](https://github.com/UpperMoon0/Create-Tiers/blob/main/CHANGELOG.md)
* [Report a bug or request a feature](https://github.com/UpperMoon0/Create-Tiers/issues)
* [Join the NsTut Discord](https://discord.gg/4vD9WuT2As)

## Credits

Thanks to [@MoonScenty](https://github.com/MoonScenty) for creating [CreateTiersEngineCompat](https://github.com/MoonScenty/CreateTiersEngineCompat), sharing the tiered-shaft belt/Steam-Engine compatibility work, and permitting that work to be integrated or adapted into Create Tiers. The final implementation in Create Tiers is native and independently maintained.

## License

Create Tiers is released under the [MIT License](https://opensource.org/license/mit/).
