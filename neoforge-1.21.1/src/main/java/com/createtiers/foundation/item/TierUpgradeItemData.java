package com.createtiers.foundation.item;

import com.createtiers.api.ITieredBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.foundation.utility.AttachedTierAuthorization;
import com.createtiers.foundation.utility.UnresolvedTierIdentity;
import com.createtiers.api.TieredNativeKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.gauge.GaugeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Version-specific item storage for registered tier-upgrade variants. */
public final class TierUpgradeItemData {
    public static final String TIER_KEY = "CreateTiersTier";

    private TierUpgradeItemData() {
    }

    public static ItemStack upgradedCopy(ItemStack stack, Tier tier) {
        ResourceLocation tierId = TierRegistry.getId(tier);
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (tierId == null) {
            throw new IllegalArgumentException("Cannot create an item with an unregistered Create Tiers tier");
        }
        if (!AttachedTierAuthorization.isRegisteredForItem(stack.getItem(), tierId)) {
            throw new IllegalArgumentException(
                    "Tier upgrade is not registered for item '" + itemId + "' and tier '" + tierId + "'");
        }

        ItemStack copy = stack.copy();
        copy.setCount(1);
        setTier(copy, tier);
        return copy;
    }

    public static void setTier(ItemStack stack, Tier tier) {
        setTier(stack, requireKineticType(stack), tier);
    }

    public static void setTier(ItemStack stack, BlockEntityType<?> type, Tier tier) {
        ResourceLocation id = TierRegistry.getId(tier);
        if (id == null) {
            throw new IllegalArgumentException("Cannot put an unregistered Create Tiers tier on an item");
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!AttachedTierAuthorization.isRegisteredForItem(stack.getItem(), id)) {
            throw new IllegalArgumentException(
                    "Tier upgrade is not registered for item '" + itemId + "' and tier '" + id + "'");
        }

        CustomData existing = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        CompoundTag data = existing == null ? new CompoundTag() : existing.copyTag();
        data.putString(TIER_KEY, id.toString());
        BlockItem.setBlockEntityData(stack, type, data);
    }

    public static Tier getTier(ItemStack stack) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (data == null || !data.contains(TIER_KEY)) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(data.copyTag().getString(TIER_KEY));
        if (id == null) {
            return null;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return AttachedTierAuthorization.isRegisteredForItem(stack.getItem(), id) ? TierRegistry.get(id) : null;
    }

    private static CompoundTag identityData(ItemStack stack) {
        CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    /** Do not consume inactive identity as an ordinary untiered schematic material. */
    public static boolean hasUnresolvedIdentity(ItemStack stack) {
        CompoundTag data = identityData(stack);
        return data.contains(UnresolvedTierIdentity.KEY)
                || data.contains(TIER_KEY) && getTier(stack) == null;
    }

    public static void preserveUnresolved(ItemStack stack, UnresolvedTierIdentity identity) {
        if (!(stack.getItem() instanceof BlockItem item)
                || !identity.blockId().equals(BuiltInRegistries.BLOCK.getKey(item.getBlock()))) return;
        BlockEntityType<?> type;
        try {
            type = requireKineticType(stack);
        } catch (IllegalArgumentException incompatible) {
            // A changed block implementation must not make legitimate loot fail.
            return;
        }
        CompoundTag data = identityData(stack);
        identity.write(data);
        BlockItem.setBlockEntityData(stack, type, data);
    }

    private static BlockEntityType<?> requireKineticType(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            throw new IllegalArgumentException("Tier upgrade target must be a block item");
        }
        if (blockItem.getBlock() instanceof GaugeBlock) {
            throw new IllegalArgumentException("Create gauges are observation devices and cannot be tier-upgraded");
        }
        if (blockItem.getBlock() instanceof TieredNativeKineticBlock) {
            throw new IllegalArgumentException("Native Create Tiers relay blocks already have an intrinsic tier");
        }
        if (!(blockItem.getBlock() instanceof EntityBlock entityBlock)) {
            throw new IllegalArgumentException("Tier upgrade target must have a block entity");
        }

        BlockEntity blockEntity = entityBlock.newBlockEntity(BlockPos.ZERO, blockItem.getBlock().defaultBlockState());
        if (!(blockEntity instanceof KineticBlockEntity kinetic)) {
            throw new IllegalArgumentException("Tier upgrade target must be backed by a Create KineticBlockEntity");
        }
        if (kinetic instanceof ITieredBlockEntity tiered && tiered.getTier() != null) {
            throw new IllegalArgumentException("Native Create Tiers blocks already have an intrinsic tier");
        }
        return kinetic.getType();
    }
}
