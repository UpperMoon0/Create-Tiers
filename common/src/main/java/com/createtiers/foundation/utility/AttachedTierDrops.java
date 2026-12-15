package com.createtiers.foundation.utility;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IUnresolvedTierIdentity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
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
        if (blockEntity instanceof IUnresolvedTierIdentity unresolved
                && unresolved.createtiers$getUnresolvedIdentity() != null) {
            UnresolvedTierIdentity identity = unresolved.createtiers$getUnresolvedIdentity();
            for (ItemStack drop : drops) {
                if (!drop.isEmpty() && drop.getItem() instanceof BlockItem item
                        && item.getBlock() == state.getBlock())
                    TierUpgradeItemData.preserveUnresolved(drop, identity);
            }
        }
        Tier tier = attachable.getAttachedTier();
        if (tier == null) return;
        Block source = blockEntity instanceof IReplacementSourceBlockEntity provenance
                ? ReplacementSourcePolicy.resolveLegalSource(state, provenance.getCreateTiersReplacementSourceBlockId())
                : null;
        preserveAuthorized(state, tier, source, drops);
    }

    /** A failed contraption placement may have captured NBT but no live block entity. */
    public static void preserveCaptured(BlockState state, BlockState captured, CompoundTag tag, List<ItemStack> drops) {
        if (tag == null || state.getBlock() != captured.getBlock()) return;
        UnresolvedTierIdentity unresolved = UnresolvedTierIdentity.read(tag, captured);
        if (unresolved != null) {
            for (ItemStack drop : drops) {
                if (!drop.isEmpty() && drop.getItem() instanceof BlockItem item
                        && item.getBlock() == state.getBlock())
                    TierUpgradeItemData.preserveUnresolved(drop, unresolved);
            }
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("CreateTiersTier"));
        Tier tier = id == null ? null : TierRegistry.get(id);
        if (tier == null) return;
        ResourceLocation sourceId = ResourceLocation.tryParse(tag.getString("CreateTiersReplacementSourceBlock"));
        Block source = ReplacementSourcePolicy.resolveLegalSource(captured, sourceId);
        if (!AttachedTierAuthorization.isRegisteredForBlock(captured.getBlock(), tier)
                && !AttachedTierAuthorization.isRegisteredForBlock(source, tier)) return;
        preserveAuthorized(state, tier, source, drops);
    }

    private static void preserveAuthorized(BlockState state, Tier tier, Block source, List<ItemStack> drops) {
        ResourceLocation tierId = TierRegistry.getId(tier);
        for (ItemStack drop : drops) {
            if (drop.isEmpty() || !(drop.getItem() instanceof BlockItem blockItem)) continue;
            if (blockItem.getBlock() != state.getBlock() && blockItem.getBlock() != source) continue;
            if (!AttachedTierAuthorization.isRegisteredForItem(drop.getItem(), tierId)) continue;
            // A transformed block's BE type is not the BE type of the shaft/cog item it drops.
            TierUpgradeItemData.setTier(drop, tier);
        }
    }
}
