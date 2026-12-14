package com.createtiers.foundation.utility;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IUnresolvedTierIdentity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Objects;

/** Keeps schematic material payment and serialized kinetic identity in agreement. */
public final class TierSchematicRequirements {
    private TierSchematicRequirements() {}

    public static ItemRequirement preserve(BlockState state, BlockEntity blockEntity, ItemRequirement original) {
        if (!(blockEntity instanceof KineticBlockEntity) || original.isInvalid()) return original;
        if (blockEntity instanceof IUnresolvedTierIdentity unresolved
                && unresolved.createtiers$getUnresolvedIdentity() != null) return ItemRequirement.INVALID;
        Tier tier = blockEntity instanceof IAttachedTierBlockEntity attachable ? attachable.getAttachedTier() : null;
        Block source = blockEntity instanceof IReplacementSourceBlockEntity provenance
                ? ReplacementSourcePolicy.resolveLegalSource(blockEntity.getBlockState(),
                        provenance.getCreateTiersReplacementSourceBlockId()) : null;
        // Create belts have no block item. Every actual pulley pays for a shaft,
        // including the ordinary pulley with no stored replacement provenance.
        boolean pulley = AllBlocks.BELT.has(state) && state.getValue(BeltBlock.PART) != BeltPart.MIDDLE;
        Item item = source == null ? (pulley ? AllBlocks.SHAFT.get().asItem() : state.getBlock().asItem())
                : source.asItem();
        boolean intrinsicPulley = source instanceof TieredShaftBlock;
        if (item == Items.AIR) return tier == null ? original : ItemRequirement.INVALID;
        if (tier != null && !AttachedTierAuthorization.isRegisteredForItem(item, TierRegistry.getId(tier)))
            return ItemRequirement.INVALID;

        var requirements = new ArrayList<ItemRequirement.StackRequirement>();
        boolean paid = false;
        for (var requirement : original.getRequiredItems()) {
            boolean primary = requirement.usage == ItemRequirement.ItemUseType.CONSUME
                    && (requirement.stack.is(item)
                        || intrinsicPulley && requirement.stack.is(AllBlocks.SHAFT.get().asItem()));
            if (!primary) {
                requirements.add(requirement);
                continue;
            }
            paid = true;
            ItemStack expected = requirement.stack.copy();
            boolean replacedItem = expected.getItem() != item;
            // A custom predicate is item-specific; do not discard it when replacing
            // Create's plain shaft requirement with an intrinsic source item.
            if (replacedItem && requirement.getClass() != ItemRequirement.StackRequirement.class)
                return ItemRequirement.INVALID;
            if (replacedItem) expected = new ItemStack(item, expected.getCount());
            else if (tier != null) TierUpgradeItemData.setTier(expected, tier);
            requirements.add(new TierRequirement(requirement, expected, tier, replacedItem));
        }
        // A custom requirement must expose the paid source; never silently print a free tier.
        if (!paid && (tier != null || intrinsicPulley)) return ItemRequirement.INVALID;
        return paid ? new ItemRequirement(requirements) : original;
    }

    public static final class TierRequirement extends ItemRequirement.StackRequirement {
        private final ItemRequirement.StackRequirement original;
        private final Tier tier;
        private final boolean replacedItem;

        private TierRequirement(ItemRequirement.StackRequirement original, ItemStack expected,
                Tier tier, boolean replacedItem) {
            super(expected, original.usage);
            this.original = original;
            this.tier = tier;
            this.replacedItem = replacedItem;
        }

        /** Only merge requirements whose complete matching predicates are known equivalent. */
        public boolean sameMaterial(TierRequirement other) {
            if (this == other) return true;
            return usage == other.usage && Objects.equals(tier, other.tier)
                    && original.getClass() == ItemRequirement.StackRequirement.class
                    && other.original.getClass() == ItemRequirement.StackRequirement.class
                    && matches(other.stack) && other.matches(stack);
        }

        public TierRequirement withCount(int count) {
            ItemStack expected = stack.copy();
            expected.setCount(count);
            return new TierRequirement(original, expected, tier, replacedItem);
        }

        public boolean hasStandardPredicate() {
            return original.getClass() == ItemRequirement.StackRequirement.class;
        }

        private record ChecklistIdentity(ItemRequirement.ItemUseType usage, Object material, Tier tier) {}

        /** The standard predicate accepts aliases of a BlockItem and exactly this tier. */
        Object checklistIdentity() {
            if (!hasStandardPredicate()) return null;
            Object material = stack.getItem() instanceof BlockItem block ? block.getBlock() : stack.getItem();
            return new ChecklistIdentity(usage, material, tier);
        }

        @Override
        public boolean matches(ItemStack other) {
            boolean sameItem = replacedItem ? ItemStack.isSameItem(stack, other) : original.matches(other);
            if (!sameItem && original.getClass() == ItemRequirement.StackRequirement.class
                    && stack.getItem() instanceof BlockItem expected
                    && other.getItem() instanceof BlockItem actual) {
                sameItem = expected.getBlock() == actual.getBlock();
            }
            return sameItem
                    && !TierUpgradeItemData.hasUnresolvedIdentity(other)
                    && Objects.equals(tier, TierUpgradeItemData.getTier(other));
        }
    }
}
