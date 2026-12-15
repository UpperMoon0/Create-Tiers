package com.createtiers.client;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierComponentAdapters;
import com.createtiers.api.TieredNativeKineticBlock;
import com.createtiers.mixin.KineticBlockEntityAccessor;
import com.createtiers.mixin.KineticEffectHandlerAccessor;
import com.simibubi.create.content.kinetics.KineticDebugger;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticEffectHandler;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import net.createmod.catnip.theme.Color;

/** Client-side color policy for ordinary Create kinetics with an attached tier. */
public final class AttachedTierVisuals {

    private AttachedTierVisuals() {
    }

    /** Returns only an attached runtime tier; intrinsic Create Tiers blocks are left to their own renderer. */
    public static Tier getAttachedTier(KineticBlockEntity blockEntity) {
        if (blockEntity instanceof IAttachedTierBlockEntity attached) {
            return attached.getAttachedTier();
        }
        return null;
    }

    /** Returns an attached tier or the intrinsic tier of a native relay/control block. */
    public static Tier getVisualTier(KineticBlockEntity blockEntity) {
        if (blockEntity.getBlockState().getBlock() instanceof TieredNativeKineticBlock nativeBlock) {
            return nativeBlock.getTier();
        }
        return getAttachedTier(blockEntity);
    }

    /**
     * Create cogwheel blocks, including encased cogs, use the tier's cogwheel color. All other
     * tier-aware Create kinetic components use the shaft/mechanical color so casing and machine
     * identity remain readable.
     */
    public static Color getBaseColor(KineticBlockEntity blockEntity) {
        Tier tier = getVisualTier(blockEntity);
        if (tier == null) {
            return null;
        }

        var block = blockEntity.getBlockState().getBlock();
        var adapter = TierComponentAdapters.get(block);
        if (adapter != null && adapter.visuals() == TierComponentAdapters.VisualPolicy.PRESERVE) return null;
        if (PartRendering.customMachine(blockEntity, tier)) return Color.WHITE;
        boolean cogwheel = adapter != null
                ? adapter.visuals() == TierComponentAdapters.VisualPolicy.COGWHEEL
                : block instanceof ICogWheel;
        return new Color(cogwheel ? tier.getRenderedCogwheelColor() : tier.getRenderedShaftColor());
    }

    /**
     * Color for rotating models that are safe to tint as one material.
     *
     * Create's belt pulley is a mixed-material model: the shaft uses Create axis textures while
     * the pulley body uses dark-oak textures. Tinting its single RotatingInstance recolors the
     * wooden pulley into a solid tier-colored block, so belts deliberately keep the vanilla
     * rotating pulley materials. The scrolling belt itself still uses getRenderedColor() through
     * RotatingInstance.colorFromBE().
     */
    public static Color getWholeRotatingModelColor(KineticBlockEntity blockEntity) {
        if (blockEntity instanceof BeltBlockEntity) {
            return null;
        }
        return getRenderedColor(blockEntity);
    }

    /** Apply Create's diagnostic override and red/green stress feedback to a tiered component. */
    public static Color getRenderedColor(KineticBlockEntity blockEntity) {
        Color base = getBaseColor(blockEntity);
        if (base == null) {
            return null;
        }

        return getRenderedColor(blockEntity, base.getRGB());
    }

    /** Shared by fallback buffers and every intrinsic Flywheel material instance. */
    public static Color getRenderedColor(KineticBlockEntity blockEntity, int baseColor) {
        if (KineticDebugger.isActive()) {
            return blockEntity.hasNetwork() ? Color.generateFromLong(blockEntity.network) : Color.WHITE;
        }

        KineticEffectHandler effects = ((KineticBlockEntityAccessor) blockEntity).getEffects();
        float effect = effects == null ? 0 : ((KineticEffectHandlerAccessor) effects).getOverStressedEffect();
        return withStress(baseColor, effect);
    }

    static Color withStress(int baseColor, float effect) {
        Color base = new Color(baseColor);
        if (effect == 0) {
            return base;
        }

        boolean overstressed = effect > 0;
        Color effectColor = overstressed ? Color.RED : Color.SPRING_GREEN;
        float weight = overstressed ? effect : -effect;
        return base.mixWith(effectColor, weight);
    }
}
