package com.createtiers.client;

import com.createtiers.api.Tier;
import com.createtiers.api.TierComponentAdapters;
import com.simibubi.create.content.kinetics.chainDrive.ChainDriveBlock;
import com.simibubi.create.content.kinetics.gearbox.GearboxBlock;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import com.simibubi.create.content.kinetics.simpleRelays.encased.EncasedShaftBlock;
import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlock;
import com.simibubi.create.content.kinetics.transmission.ClutchBlock;
import com.simibubi.create.content.kinetics.transmission.GearshiftBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/**
 * Item-model tint policy for recipe-produced tier upgrades.
 *
 * <p>Most Create machines have no Create Tiers-specific item tint contract, so
 * their whole baked item model receives the tier's mechanical color. Families
 * whose item model deliberately separates shaft/cogwheel material keep that
 * separation instead of recoloring their casing.</p>
 */
public final class TierUpgradeItemTintPolicy {

    /** Private channels added only by our baked-model wrapper; addon channels remain untouched. */
    public static final int SHAFT_TINT = 0x43540000;
    public static final int COGWHEEL_TINT = 0x43540001;

    public enum Mode {
        PRESERVE,
        FULL,
        SHAFT_ONLY,
        COGWHEEL
    }

    private TierUpgradeItemTintPolicy() {
    }

    public static Mode forBlock(Block block) {
        var adapter = TierComponentAdapters.get(block);
        if (adapter != null) return Mode.valueOf(adapter.visuals().name());
        if (block instanceof ICogWheel) {
            return Mode.COGWHEEL;
        }
        if (block instanceof GearboxBlock
                || block instanceof EncasedShaftBlock
                || block instanceof ClutchBlock
                || block instanceof GearshiftBlock
                || block instanceof ChainDriveBlock
                || block instanceof SpeedControllerBlock) {
            return Mode.SHAFT_ONLY;
        }
        return Mode.FULL;
    }

    /**
     * Resolve the tint channel for an otherwise-untinted quad.
     *
     * <p>The reserved channels select tier mechanical/shaft and cogwheel color.
     * Existing addon tint indices are never converted to these channels. A negative result preserves the original quad unchanged.</p>
     */
    public static int tintIndex(Mode mode, ResourceLocation sprite) {
        if (mode == Mode.PRESERVE) return -1;
        if (mode == Mode.FULL) {
            return SHAFT_TINT;
        }

        String namespace = sprite.getNamespace();
        String path = sprite.getPath();
        if (!"create".equals(namespace)) {
            return -1;
        }

        if (isShaftTexture(path)) {
            return SHAFT_TINT;
        }
        if (mode == Mode.COGWHEEL && isCogwheelTexture(path)) {
            return COGWHEEL_TINT;
        }
        return -1;
    }

    public static boolean isTierTint(int tintIndex) {
        return tintIndex == SHAFT_TINT || tintIndex == COGWHEEL_TINT;
    }

    /** Only the model wrapper's reserved channels belong to Create Tiers. */
    public static int color(Tier tier, int tintIndex) {
        if (tier == null) return -1;
        if (tintIndex == SHAFT_TINT) return tier.getRenderedShaftColor();
        if (tintIndex == COGWHEEL_TINT) return tier.getRenderedCogwheelColor();
        return -1;
    }

    private static boolean isShaftTexture(String path) {
        return "block/axis".equals(path)
                || "block/axis_top".equals(path)
                || "block/cogwheel_axis".equals(path);
    }

    private static boolean isCogwheelTexture(String path) {
        return "block/cogwheel".equals(path)
                || "block/large_cogwheel".equals(path);
    }
}
