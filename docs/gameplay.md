# Playing with tiers

[All guides](README.md) · [Project home](../README.md)

## Ponder

Hold the Ponder key (W by default) over a tiered part. Create’s original
lessons use the matching registered tier variants. Encased parts without a
dedicated scene reuse their shaft or cogwheel lesson. An upgraded machine
that keeps its Create item ID uses the tier stored on the hovered stack.

Shafts, both cogwheel sizes and both gearbox orientations also have a
**Speed and stress limits** lesson. It uses your pack’s ratings to show
how a shared network stalls and recovers. When a matching [transmission](transmissions.md)
is available, the lesson demonstrates splitting the line into two networks.
The example load illustrates the limit and does not specify a fan’s stress cost.

![A tiered gearbox and a lower-rated shaft sharing a 256 SU limit](images/tier-ponder.png)

## What it does

Create Tiers provides a generated native tier family for Create's transmission/control infrastructure and can attach the same limits to existing item-backed Create kinetic blocks without replacing their upstream block classes.

Each tier defines **Max RPM**, **Max SU**, and shaft/cogwheel colors. Max RPM is the highest speed that tiered component may receive. Max SU is a hard stress cap for the connected Create kinetic network; if several tiered components are present, the lowest Max SU wins.

Untiered Create components keep Create's normal configured maximum RPM. A high-speed tiered network therefore does **not** make ordinary Create components high-RPM-safe unless they are explicitly tier-upgraded.

## Runtime tier preservation

The resulting upgraded stack keeps the original Create item identity and stores the selected tier in block-entity item data/components. Normal placement transfers it into the Create `KineticBlockEntity`; breaking that upgraded block preserves the registered tier on the matching dropped item.

Create's `PlacementOffset` helpers are tier-aware. Recipe-produced upgraded shafts retain their tier through normal shaft-extension placement and direct shaft-on-Steam-Engine placement. Only the authorized Create Tiers tier payload is replayed after helper placement; arbitrary held-item block-entity data is not copied by that helper path.

Itemless states cannot mint tiers. Belt pulleys and powered shafts may carry a tier only while temporarily replacing a legitimate source block. Persisted source provenance is validated against the live replacement state, preventing unrelated kinetic block entities from claiming a shaft source to borrow its tier.

Native tiered shafts also participate in Create's shaft-only interactions, including shaft-on-middle-belt pulley creation and Steam Engine shaft conversion. Registered upgraded vanilla shafts receive equivalent tier-preserving handling. Wrenching a tiered pulley back into a middle belt clears tier/source state and returns the corresponding intrinsic or upgraded shaft item.

Direct mining of encased, powered and girder forms annotates the legitimate original source item with its authorized tier. Other loot, stack counts and empty-loot conditions keep their normal meaning. Belt extension, merging, splitting, unsuccessful splitting and shortening preserve the exact moved, consumed or refunded pulley identity.

Schematic data and payment use the same tier/source identity. An upgraded blueprint requires a correctly upgraded source item; an ordinary item cannot purchase an upgraded machine. Supported safe schematic serialization retains that identity. A custom schematic requirement that cannot expose a consumed source item is rejected instead of printing an unpaid tier. Survival Schematicannons require full payment for supported tiered belt chains before launching them. Paid pulley identities survive flight serialization, placement and recovery; incompatible or incomplete chains are rejected before charging stock. Written material checklists distinguish ordinary, attached-tier and intrinsic components and count extractable stock.

## Rendering and UI

Upgraded components inherit the tier's custom colors. In-world kinetic rendering keeps Create's casing/base materials intact while coloring the mechanical parts exposed by Create's renderer. Recipe-produced upgraded item models use general `shaftColor` tinting where appropriate, while mixed-material models retain selective shaft/cogwheel tint channels.

Tiered Rotation Speed Controllers keep Create's dedicated large-cog coupling and use a compact signed numeric input from `-Max RPM` through `+Max RPM` (excluding zero), avoiding Create's wide fixed value board at high tier limits. Pending text, cursor, selection and validation survive window resizing.

Native components retain Create's overstress/recovery and supported diagnostic colors in both rendering backends. Attached item tinting uses dedicated internal channels, so an addon's existing ordinary color channels and item-color provider remain available. Tiered encased components reuse their source Create casing's model wrapper and connected-face policy.

## Jade

Jade integration is **optional**. When Jade is installed, Create Tiers appends authoritative server-side tier information to Jade's existing Create tooltip:

- effective tier display name;
- Max RPM;
- Max SU.

Untiered Create blocks receive no extra Create Tiers Jade lines.

## Kinetic network persistence

A [mechanical transmission](transmissions.md) connects two networks. Its output
borrows capacity only while the drive is active. Keep both halves within
simulation distance. A visible but inactive chunk can interrupt transfer.
The output cannot restore borrowed power from a save.

Tiered networks save raw generator capacity separately from Create's effective,
tier-clamped capacity. The dimension's `createtiers_networks` saved data records
the generation UUID, member count, total stress and tier limits for each managed
network. These totals take precedence even if the first chunk to reload was saved
before the first tier was added. A returning member needs a matching network ID
and generation to restore offline power.

Removing a source leaves a persistent record even if no members remain loaded.
An older consumer cannot restore the removed generator's power from Create's
saved capacity. A replacement motor at the same position starts a new source.
Old connections must reconnect through Create before they can transmit rotation.

Chunk unloading suspends a member without forcing its chunk to load. Adding or
removing a member revokes unverified offline power. Unloaded stress and tier
limits still apply until matching members return. If their identity cannot be
verified, the network can remain conservatively capped. Ordinary networks
without tier constraints retain Create's native behavior.

---

[Next guide · World migration](migration.md)
