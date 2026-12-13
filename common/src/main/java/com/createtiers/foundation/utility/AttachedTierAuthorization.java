package com.createtiers.foundation.utility;

import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

public final class AttachedTierAuthorization {
    private AttachedTierAuthorization() {}

    public static boolean isRegisteredForBlock(Block block, Tier tier) {
        if (block == null || tier == null) return false;
        ResourceLocation tierId = TierRegistry.getId(tier);
        if (tierId == null) return false;
        return isRegisteredBlockAlias(block, tierId);
    }

    /** BlockItem aliases (for example Create's vertical gearbox) share one placed variant. */
    public static boolean isRegisteredForItem(Item item, ResourceLocation tierId) {
        if (item == Items.AIR || tierId == null) return false;
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        if (itemId != null && TierUpgradeRegistry.isRegistered(itemId, tierId)) return true;
        return item instanceof BlockItem blockItem && isRegisteredBlockAlias(blockItem.getBlock(), tierId);
    }

    private static boolean isRegisteredBlockAlias(Block block, ResourceLocation tierId) {
        for (TierUpgradeRegistry.Registration registration : TierUpgradeRegistry.getAll()) {
            if (!registration.tierId().equals(tierId)) continue;
            Item registered = BuiltInRegistries.ITEM.get(registration.itemId());
            if (registered instanceof BlockItem blockItem && blockItem.getBlock() == block) return true;
        }
        return false;
    }

    public static boolean canCarry(KineticBlockEntity kinetic, Tier tier) {
        if (isRegisteredForBlock(kinetic.getBlockState().getBlock(), tier)) return true;
        if (!(kinetic instanceof IReplacementSourceBlockEntity source)) return false;
        ResourceLocation sourceId = source.getCreateTiersReplacementSourceBlockId();
        Block sourceBlock = ReplacementSourcePolicy.resolveLegalSource(kinetic.getBlockState(), sourceId);
        return sourceBlock != null && isRegisteredForBlock(sourceBlock, tier);
    }
}
