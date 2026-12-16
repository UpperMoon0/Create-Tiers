# Mechanical transmissions

[All guides](README.md) · [Startup example](../examples/kubejs/transmission.js)

A transmission puts a load on one Create network and drives a separate network.
Use it where a fast trunk feeds a slower workshop. A direct shaft connection
around the transmission defeats the separation.

![A working clutch and cartridge in the NeoForge client](images/transmission-live.png)

## Automatic pairs

Every pair of ordinary tiers with shafts gets one reversible cartridge by default.
Each participating tier gets one shared clutch. The [four-tier example](../examples/kubejs/automatic_transmissions.js)
creates four clutches, six cartridges and twelve conversion directions. With fewer
than two eligible tiers there are no automatic parts.

Fit the cartridge to either matching clutch. The opposite tier supplies the
output rating and appearance. For example, Basic (64 RPM) and Advanced (128 RPM)
give 32 → 64 RPM on a Basic clutch and 32 → 16 RPM on an Advanced clutch.
You can also drive an installed pair from the opposite end. Automatic profiles
use the lower SU rating, 100% efficiency, redstone disconnect, and automatic
overstress recovery. The speed ratio never increases available SU.

Existing scripts gain these items and recipes on restart. Choose settings
[before opening the world](migration.md#transmissions-in-035). Removing registered
parts later can block loading even if nobody placed them. For manual-only
progression, use `CreateTiers.configureTransformers({automatic: false})`.
Otherwise, call the following once after tier registration to adjust defaults.

```js
CreateTiers.configureTransformers({
  automatic: true,
  includeSpecialized: false,
  excludePairs: [['basic', 'ultimate']]
})
```

An excluded pair loses its automatic connection in both directions. Indirect
routes via intermediate tiers remain possible. Explicit profiles always win and
suppress automatic generation for that entire pair, even for one-way profiles
or disabled recipes. A tier without shafts requires an explicit profile and
custom recipes. Restart both sides with matching definitions and keep registry
IDs stable when changing a pack with existing worlds.

## Build and operate

1. Install the [example](../examples/kubejs/transmission.js) in `kubejs/startup_scripts`
   on the client and server and restart both. This example overrides its pair
   with a named, manually reset cartridge.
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

Automatic cartridges have one vertical recipe per pair. Put the shaft with the
alphabetically earlier tier name above the controller and the other below.
Either clutch accepts that item. Explicit recipes use the declared order.

Generated recipes require the referenced shaft items. The first recipe-enabled
profile for each ordered pair gets the cartridge recipe. Use custom recipes for
additional ratios, or when the pack disables those shafts. Set `defaultRecipe: false`
to opt out for a profile. A shared clutch can still get a recipe from another profile.

The walkthrough uses each profile’s own settings. The test cartridge shown below
has a 64 RPM output cap. The linked `mill_reducer` example caps output at 128 RPM.
Both halve the input speed.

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
For example, if a downstream shaft caps the network at 256 SU, a 512 SU load
stalls even with a 1,024 SU cartridge. The stalled output draws zero SU from the
input. A trip profile opens the clutch instead. Replacing a tripped cartridge
with a different profile clears the old trip, even during an immediate swap.

Use a single drive direction at a time. A missing or mismatched half reads
`UNPAIRED`. A stopped input reads `IDLE`. If you see `CONFLICT`, check for a
loop, another source on the output or a drive at the wrong end. Keep the upstream
generator loaded and **both halves within block-ticking range**. A chunk can
remain loaded outside simulation distance. If either or both halves stop
ticking, the pair stops transferring power. After a server restart, downstream shafts
stay stopped until the drive is active again, even at zero load. The world
retains the accounting needed to restore network limits and demand. A saved
speed alone cannot restart a transmission. See the [dedicated restart
test](testing/worlds.md#dedicated-transmission-restart-regression).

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
