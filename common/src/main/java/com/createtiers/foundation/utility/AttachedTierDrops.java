package com.createtiers.foundation.utility;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Annotates only legitimate loot for a placed kinetic or its validated source item. */
public final class AttachedTierDrops {
    private AttachedTierDrops() {}

    public static void preserve(BlockState state, BlockEntity blockEntity, List<ItemStack> drops) {
        if (!(blockEntity instanceof IAttachedTierBlockEntity attachable)
                || blockEntity.getBlockState().getBlock() != state.getBlock()) return;
        Tier tier = attachable.getAttachedTier();
        if (tier == null) return;
        Block source = blockEntity instanceof IReplacementSourceBlockEntity provenance
                ? ReplacementSourcePolicy.resolveLegalSource(state, provenance.getCreateTiersReplacementSourceBlockId())
                : null;
        for (ItemStack drop : drops) {
            if (drop.isEmpty() || !(drop.getItem() instanceof BlockItem blockItem)) continue;
            if (blockItem.getBlock() != state.getBlock() && blockItem.getBlock() != source) continue;
            if (!AttachedTierAuthorization.isRegisteredForItem(drop.getItem(), TierRegistry.getId(tier))) continue;
            // A transformed block's BE type is not the BE type of the shaft/cog item it drops.
            TierUpgradeItemData.setTier(drop, tier);
        }
    }
}
