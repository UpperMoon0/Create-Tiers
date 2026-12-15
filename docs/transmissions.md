# Mechanical transmissions

[All guides](README.md) · [Startup example](../examples/kubejs/transmission.js)

A transmission puts a load on one Create network and drives a separate network.
Use it where a fast trunk feeds a slower workshop. A direct shaft connection
around the transmission defeats the separation.

![A working clutch and cartridge in the NeoForge client](images/transmission-live.png)

## Build and operate

1. Install the [example](../examples/kubejs/transmission.js) in `kubejs/startup_scripts`
   on the client and server and restart both. Existing scripts opt in by calling
   `CreateTiers.registerTransformer` after registering both tiers. Without a profile
   there are no new transmission blocks or recipes.
2. Hold the Ponder key over the transmission clutch or cartridge in inventory.
   Each compatible profile has a walkthrough on the shared clutch.
3. Face along the horizontal drive line toward the load. Place the clutch
   first and the cartridge against its open jaws. Both halves must point the same way.
   Attach shafts only at the two outside ends. Use a wrench to adjust orientation.
4. Wear Engineer's Goggles to read the state, output RPM, available SU and input
   draw. Green means engaged. The raised flag indicates overload or a latched trip.
   Power either half to disengage when redstone control is enabled.
5. Stop the input and sneak-wrench the cartridge to replace it. Keep the clutch
   for any other profile with the same input tier. Each half drops independently.

For **mill_reducer**, use these crafting ingredients in one vertical column, top to bottom.

| Result | Top | Middle | Bottom |
| --- | --- | --- | --- |
| `createtiers:transmission_input_mill_drive` | Create clutch | Brass casing | Mill drive shaft |
| `createtiers:transmission_cartridge_mill_reducer` | Mill drive shaft | Rotation speed controller | Mill tools shaft |

Generated recipes require the referenced shaft items. The first recipe-enabled
profile for each ordered pair gets the cartridge recipe. Use custom recipes for
additional ratios, or when the pack disables those shafts. Set `defaultRecipe: false`
to opt out for a profile. A shared clutch can still get a recipe from another profile.

The walkthrough uses each profile’s own settings. This test cartridge has a 64 RPM
output cap and halves the input speed.

![Ponder showing 64 RPM in and 32 RPM out](images/transmission-ponder.png)

## Configure a cartridge

Use a unique lowercase name with digits or underscores. Tier references accept
short Create Tiers names or namespaced IDs. Keep names stable in existing worlds.

```js
CreateTiers.registerTransformer({
  name: 'mill_reducer',
  inputTier: 'mill_drive', outputTier: 'mill_tools',
  ratio: 0.5, maxTransferSU: 1024, efficiency: 0.8,
  allowReverse: true, redstoneControl: true,
  overloadBehavior: 'trip', autoRestart: false
})
```

| Option | Default | Behavior |
| --- | --- | --- |
| `ratio` | output RPM limit divided by input RPM limit | Positive multiplier. Rotation keeps its sign. The receiving tier caps speed. |
| `maxTransferSU` | smaller tier SU rating | Positive whole output SU, at most the smaller rating. |
| `efficiency` | 1 | Greater than zero and up to 1. Draw equals actual output demand divided by efficiency. |
| `allowReverse` | false | Drive from the cartridge with the reciprocal ratio. Losses still apply. |
| `overloadBehavior` | `'overstress'` | Excess demand stalls the output. Choose `'trip'` to open the clutch. |
| `autoRestart` | true | A tripped clutch retries after 40 ticks. If false, reduce demand and wrench either half. |
| `redstoneControl` | true | A signal at either half disconnects the pair. |
| `defaultRecipe` | true | Generate the crafting recipes above where possible. |

At 64 RPM a 0.5 cartridge produces 32 RPM. A machine using 4 SU per RPM
draws 128 SU there, so the input sees 160 SU at 80% efficiency. An idle output
costs zero. Available output is bounded by spare input capacity times efficiency
and the cartridge rating. Each network still obeys its own lowest SU limit and
the RPM restrictions of its members. A higher ratio cannot create extra SU.

Use a single drive direction at a time. A missing or mismatched half reads
`UNPAIRED`. A stopped input reads `IDLE`. If you see `CONFLICT`, check for a
loop, another source on the output or a drive at the wrong end. Keep the pair
and its upstream generator loaded. The transmission never requests chunk
tickets to keep spinning. Borrowed capacity is excluded from offline saves.

## Customize the assembly

Open Part Finder and look for `createtiers:mechanical_transmission` under moving
parts. Apply styles under `visuals.components['createtiers:mechanical_transmission']`
on the tier that owns the part. See the example for a sleeve band override.

| Tier | Part names |
| --- | --- |
| Input | `input_housing`, `input_shaft`, `input_gear`, `jaw` |
| Output | `output_housing`, `output_shaft`, `output_gear`, `direction`, `ready`, `flag` |

Both housings also accept the fallback name `housing`. Model coordinates run
along positive X with the shaft centered at Y and Z of 8. Preserve that pivot
for rotating replacements. Both inventory assemblies use the same authored
parts. The two hubs use the respective tier shaft colors by default.
