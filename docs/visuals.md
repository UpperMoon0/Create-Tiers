# Textures and models

[All guides](README.md) · [Project home](../README.md)

## Tier-specific visual resources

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

## Generated resources

Create Tiers generates models, blockstates, translations, mining tags, and block loot for registered native tier components at runtime. Forge 1.20.1 and NeoForge 1.21.1 use their version-correct resource/data-pack layouts.

Generated upgrade recipe IDs retain the existing `createtiers:tier_upgrade/<tier namespace>/<tier path>/<item namespace>/<item path>` form when both paths have no slash. If either path contains a slash, the ID is now `createtiers:tier_upgrade_nested/<tier namespace>/<escaped tier path>/<item namespace>/<escaped item path>`, where underscore becomes `_u` and slash becomes `_s`. For example, `pack:alloy/steel` plus `create:shaft` generates `createtiers:tier_upgrade_nested/pack/alloy_ssteel/create/shaft`. Update authored removals and overrides of affected nested-path fallback recipes; ordinary IDs and explicit custom recipes are unchanged.

Generated packs provide defaults below authored resource packs and datapacks. A normal higher-priority pack can replace generated models, textures, names, recipes and loot; replacement mining tags can remove generated entries. Saved pack selections from earlier versions are normalized without reordering the authored packs.

Default shaft and gear textures use the brightest visible pixel in each source image as white before applying the tier color. This keeps highlights close to the configured RGB while retaining shadows. Animated frames share the same brightness scale. Explicit tier texture replacements bypass this step. World lighting and face shading still affect the result.

Grayscale textures retain the effective source animation/texture metadata. Parent-only source models inherit their geometry and texture aliases before tier colors are applied; authored non-mechanical material faces remain unchanged. Tier names containing valid resource-path separators use Minecraft's corresponding translation keys.

Standard Create encasings are discovered from Create's own encasing registry rather than maintained as an andesite/brass-only list. Special non-registry encasings such as the metal-girder shaft are handled explicitly when their interaction/loot semantics differ.

---

[Next guide · Java addon adapters](addons.md)
