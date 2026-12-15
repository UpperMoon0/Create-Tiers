# Textures and models

[All guides](README.md) Â· [Project home](../README.md)

## Change one part

Copy the [working example](../examples/kubejs/part_customization.js) into
`kubejs/startup_scripts/` or add just the following to a tier in `registerTiers`.
Authorize the mixer with `registerTierUpgrade` and restart. This turns the blade
orange while keeping its center, pole and casing in their original colors.

```js
visuals: {
  components: {
    'create:mechanical_mixer': {
      blade: { color: 0xff6600, materials: { MixerCenter: { tint: false } } }
    }
  }
}
```

For a different silhouette, use `blade: { model: 'mypack:block/whisk' }`.
Put the model at `assets/mypack/models/block/whisk.json` in your resource pack.
Match the original pivot and scale so Create's animation still fits. To change
just one group inside the head, use
`blade: { materials: { MixerCenter: { model: 'mypack:block/hub' } } }`.
That replaces all matching elements once with the hub's JSON elements in the
same coordinate system. The other blades stay in place.

| Where | Keys |
| --- | --- |
| `visuals.parts` | `shaft`, `shaft_half`, `powered_shaft`, `cogwheel_shaft`, `cogwheel` (small rim), `large_cogwheel` (large rim) |
| `visuals.components['create:mechanical_mixer']` | `blade`, `pole`, `cogwheel`, `body`, `inventory` |
| `visuals.components['create:water_wheel']` | `wheel` for the rotor, e.g. `{ model: 'mypack:block/paddle_wheel' }` |
| `visuals.components['create:large_water_wheel']` | `wheel`, `extension` for the separate extension partial |
| Other upgraded blocks | `body` for static geometry, `inventory` for the item, shared keys or an exact partial ID such as `'addon:block/press/ram'` |

Use `parts` once to share a finish across machines using that partial. For
example, `parts: { cogwheel: { color: 0xff6600 } }` also colors the mixer's gear.
Set `cogwheel: { tint: false }` inside the mixer to keep the original RGB there.
Local properties override shared ones individually, including material settings.
A shaft supplies the cog axle if unspecified. Half and powered shafts inherit
its finish and keep their own shape. The tier's top-level `components` list
still controls which block families exist.

- `texture` selects a sprite, for example `'minecraft:block/iron_block'`.
  `model` selects geometry. Neither requires a tint.
- `color` applies a specific RGB tint. `tint: true` uses the tier color when
  no color is given. `tint: false` keeps the selected texture's RGB.
- `materials` targets case-sensitive texture slots or named JSON elements.
  Element styles take priority on their faces. Use `model` on named elements
  only. F3+T reloads assets. Changing startup declarations requires a restart.
- With the dump option below, inspect `movingParts` under your tier,
  `$components` for authorized blocks and `$createPartials` for Create's
  partial IDs. Check `materials` and `elements` against the active pack.
  Unknown names and missing source assets log a warning. Check this first
  if a part retains its original appearance.

### Find a part in your pack

In a world, run **`/createtiers visuals open`**. The client exports the
current models and asks your operating system to open Part Finder. Both commands
run locally without operator permissions or a separate download.

1. Press F3+H and hover an item to find its ID, for example `create:hose_pulley`.
2. Search for `hose_pulley`, select `create:block/hose_pulley/hose_coil`,
   and choose a slot or named element. Verify the block ID or enter it if blank.
3. Pick a color and copy the snippet into your tier’s `visuals.components`.
   If the block already has an entry, merge the part into that entry.
   Restart after editing the startup script.

Use **`/createtiers visuals export`** to write the same two files without
opening the browser. Both commands replace the following files in your game directory.

- `createtiers/part-finder.html` works offline and includes the catalog.
  Open it manually if the system browser does not launch.
- `createtiers/visual-roles.json` is the raw catalog. Under `$createPartials`,
  use the full model ID as the part key. Material keys on the left, including
  numeric strings, identify the slots. Values on the right identify the textures.
  Exact names from `elements` also work.
  Check `$components` for authorized blocks’ `inventory` and `body` entries,
  and `$movingParts.parts` for shared shafts and gears.

After changing resource packs, press F3+T and let the reload finish.
Run either command again to refresh the snapshot. Part Finder never edits scripts.

[Crushing wheel and hose example](../examples/kubejs/crusher_and_hose.js)

| Block | Moving model | Material keys |
| --- | --- | --- |
| Crushing wheel | `create:block/crushing_wheel/block` | `plates`, `insert`, `axis`, `axis_top`, `spruce_log_top` |
| Hose pulley | `create:block/hose_pulley/hose_coil` | `'2'` |
| Hanging hose | `create:block/hose_pulley/rope` and `create:block/hose_pulley/rope_half` | `'5'` or element `rope` |
| Hose end | `create:block/hose_pulley/pulley_magnet` and `create:block/hose_pulley/rope_half_magnet` | `'0'` |

Search by texture name if a model ID doesn't resemble the item ID. The catalog
cannot infer which block calls every partial. A missing entry may be a shared
model, an addon asset, or geometry drawn by custom code.

### Coverage

Substitutions use Create's cached buffers and Flywheel partial models. The
catalog lists assets, including ones a renderer might never request. Custom
renderers that bypass these paths need [addon integration](addons.md).
Fused meshes need named slots or a replacement model. Editing appearance
does not change collision, kinetics or recipes.

Shafts, cogwheels, mixers and wheels have dedicated inventory handling.
For separately authored item models use `inventory`. Static `body` uses
the block model path by default. Supply an explicit model for nonstandard
paths and check each orientation for state-dependent geometry. The older
generated-model settings below continue to work without a script rewrite.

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

For the previous automatic JSON dump on every resource reload, add the client JVM option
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
and stress feedback remain active. Without part overrides, ordinary attached-upgrade components retain their native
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

[Next guide Â· Java addon adapters](addons.md)
