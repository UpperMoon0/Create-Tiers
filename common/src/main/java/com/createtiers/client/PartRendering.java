package com.createtiers.client;

import com.createtiers.Compat;
import com.createtiers.api.Tier;
import com.createtiers.api.TieredNativeKineticBlock;
import com.createtiers.content.kinetics.TieredGearboxBlock;
import com.createtiers.content.kinetics.TieredPoweredShaftBlock;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Scope substitutions to one renderer or visual factory, including nested renders. */
public final class PartRendering {
    private static final ThreadLocal<KineticBlockEntity> CURRENT = new ThreadLocal<>();

    private PartRendering() {}

    public static boolean active() { return PartModels.active(); }

    public static KineticBlockEntity enter(BlockEntity entity) {
        var previous = CURRENT.get();
        CURRENT.set(entity instanceof KineticBlockEntity kinetic ? kinetic : null);
        return previous;
    }

    public static void exit(KineticBlockEntity previous) {
        if (previous == null) CURRENT.remove();
        else CURRENT.set(previous);
    }

    private static Tier tier(KineticBlockEntity be) {
        var state = be.getBlockState();
        if (state.getBlock() instanceof TieredGearboxBlock gearbox) return gearbox.getTier();
        if (state.getBlock() instanceof TieredPoweredShaftBlock powered) return powered.getTier();
        var intrinsic = ModClient.resolveTier(state);
        return intrinsic != null ? intrinsic : AttachedTierVisuals.getVisualTier(be);
    }

    private static ResourceLocation owner(KineticBlockEntity be, Tier tier) {
        var block = be.getBlockState().getBlock();
        if (block instanceof TieredNativeKineticBlock nativeBlock) return nativeBlock.getBaseBlockId();
        var id = BuiltInRegistries.BLOCK.getKey(block);
        String suffix = "_" + tier.getName();
        if (id.getNamespace().equals("createtiers") && id.getPath().endsWith(suffix))
            return Compat.rl("create", id.getPath().substring(0, id.getPath().length() - suffix.length()));
        return id;
    }

    // Create's fallback renderer requests these axis-aligned models by blockstate.
    public static PartialModel axisModel(net.minecraft.world.level.block.state.BlockState state) {
        if (!active()) return null;
        var be = CURRENT.get();
        if (be == null) return null;
        if (com.simibubi.create.AllBlocks.SHAFT.has(state))
            return find(be, com.simibubi.create.AllPartialModels.SHAFT.modelLocation());
        if (com.simibubi.create.AllBlocks.CRUSHING_WHEEL.has(state))
            return find(be, com.simibubi.create.AllPartialModels.CRUSHING_WHEEL.modelLocation());
        return null;
    }

    public static PartialModel select(PartialModel original) {
        if (!active()) return original;
        var be = CURRENT.get();
        if (be == null || original == null) return original;
        var replacement = find(be, original.modelLocation());
        return replacement != null ? replacement : original;
    }

    public static PartialModel find(KineticBlockEntity be, ResourceLocation model) {
        var tier = tier(be);
        if (tier == null || !tier.getVisuals().hasParts()) return null;
        String prefix = "block/" + tier.getName() + "/";
        if (model.getNamespace().equals("createtiers") && model.getPath().startsWith(prefix))
            model = Compat.rl("create", "block/" + model.getPath().substring(prefix.length()));
        var block = owner(be, tier);
        var result = PartModels.find(tier, block, model);
        if (result == null && model.toString().equals("create:block/cogwheel_shaft"))
            result = PartModels.find(tier, block, PartModels.id("create:block/shaft"));
        if (result != null) PartModels.selected(tier, block);
        return result;
    }

    public static int color(KineticBlockEntity be, Tier tier, String partial, int base) {
        if (!tier.getVisuals().hasParts()) return base;
        return find(be, Compat.rl("create", "block/" + partial)) == null ? base : 0xffffff;
    }

    public static boolean customMachine(KineticBlockEntity be, Tier tier) {
        if (!tier.getVisuals().hasParts()) return false;
        return PartModels.custom(tier, owner(be, tier));
    }

    static BakedModel inventory(ItemStack stack) {
        if (!active() || !(stack.getItem() instanceof BlockItem item)) return null;
        var tier = TierUpgradeItemData.getTier(stack);
        var model = PartModels.item(tier, BuiltInRegistries.BLOCK.getKey(item.getBlock()));
        return model == null ? null : model.get();
    }
}
