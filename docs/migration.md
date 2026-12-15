# World migration

[All guides](README.md) · [Project home](../README.md)

Back up a world and retain its original startup scripts before updating the tier registry.
Create Tiers records the intrinsic block/item IDs in a world-local registry manifest before
opening the world. A later removal or rename is rejected before normal chunk loading rather
than silently replacing an existing intrinsic component. Forge also rejects missing
Create Tiers block/item mappings in the native missing-mapping event. The manifest cannot
retroactively identify lost registry IDs in a legacy world that was opened without its
original declarations; restore those declarations before the first update.

## Transmissions in 0.3.4

Before opening a world with 0.3.4, decide which [automatic pairs](transmissions.md#automatic-pairs)
the pack should offer. Configure the same startup scripts on the client and server,
restart both and test on a copy. To use only explicit profiles, add
`CreateTiers.configureTransformers({automatic: false})` after tier registration.

The world’s `createtiers-registry-manifest.txt` records **all registered block and
item IDs**, including clutches and cartridges that nobody has crafted or placed.
Disabling automatic generation, excluding a pair, changing eligibility or replacing
an automatic pair with a differently named explicit profile can remove recorded IDs.
The next world load will fail if any recorded ID is missing. Restore the original
declarations to reopen the world. To restrict crafting without removing IDs, keep
the registrations and remove the recipes with a server script.

If older startup scripts use numeric levels, see [legacy script migration](tiers.md#migrating-startup-scripts-with-level).

## Existing tier identities

Unknown or unauthorized attached-tier/source IDs are stored as inactive, versioned
CreateTiersUnresolvedIdentity metadata associated with the original block ID. They grant
no tier, replacement provenance, recipe or schematic authorization while unresolved.
Restoring a compatible registration can reactivate the identity only after current
authorization and source validation. Replacing the upgrade explicitly clears its previous
inactive tier. Matching legitimate item drops retain inactive metadata; authored empty
or unrelated loot does not create replacement items. Resolve inactive provenance before
transforming or destroying the affected component. Schematic material collection rejects
unresolved identities rather than treating them as ordinary paid components.

A deliberate intrinsic-ID rename/removal requires migration of actual world chunks,
inventories, schematics and datapacks on a backup. Do not delete the registry manifest
as a substitute for migration. Ordinary capability changes with unchanged IDs are allowed.

---

[Next guide · Schematicannon recovery](recovery.md)
