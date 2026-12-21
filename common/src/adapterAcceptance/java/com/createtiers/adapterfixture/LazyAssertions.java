package com.createtiers.adapterfixture;

import com.createtiers.api.CreateTiersAPI;
import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.foundation.utility.UnresolvedTierIdentity;
import com.createtiers.api.TierAddonIntegration;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.compat.AdditionalLogistics;
import com.createtiers.compat.LazyTierStore;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.createtiers.foundation.utility.TierNetworkSnapshot;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.function.BiConsumer;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class LazyAssertions {
    private LazyAssertions() {}

    static void verify(GameTestHelper helper, Player player, BiConsumer<BlockEntity, CompoundTag> load) {
        var shaftId = ResourceLocation.tryParse("createadditionallogistics:lazy_shaft");
        if (!BuiltInRegistries.BLOCK.containsKey(shaftId)) {
            if (Boolean.getBoolean("createtiers.requireCAL")) helper.fail("Requested CAL integration was not loaded");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var tier = TierRegistry.get(ResourceLocation.tryParse("createtiers:gametest_attached_only"));
        Block accelerator = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("createadditionallogistics:package_accelerator"));
        level.setBlockAndUpdate(pos, accelerator.defaultBlockState());
        TierAddonIntegration.placed(level, pos, TierUpgradeItemData.upgradedCopy(new ItemStack(accelerator), tier));
        if (CreateTiersAPI.tierOf(level.getBlockEntity(pos)).orElse(null) != tier)
            helper.fail("Package Accelerator did not accept its tier");
        level.removeBlock(pos, false);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        var casing = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse(
                "createadditionallogistics:andesite_encased_lazy_shaft"));
        for (String source : new String[]{"", "minecraft:stick", shaftId.toString()}) {
            level.setBlockAndUpdate(pos, casing.defaultBlockState());
            var entity = level.getBlockEntity(pos);
            var tag = new CompoundTag();
            tag.putString("CreateTiersTier", TierRegistry.getId(tier).toString());
            if (!source.isEmpty()) tag.putString("CreateTiersReplacementSourceBlock", source);
            load.accept(entity, tag);
            var loot = Block.getDrops(level.getBlockState(pos), level, pos, entity);
            boolean valid = source.equals(shaftId.toString());
            if (loot.stream().anyMatch(drop -> TierUpgradeItemData.storedTierId(drop) != null) != valid
                    || CreateTiersAPI.tierOf(entity).isPresent() != valid)
                helper.fail("Encased identity did not respect loaded source " + source);
            level.removeBlock(pos, false);
        }
        int checked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            var source = AdditionalLogistics.source(block);
            if (source == null) continue;
            Block base = BuiltInRegistries.BLOCK.get(source);
            for (var entry : GeneratedRelay.catalog)
                if (!TierUpgradeRegistry.isRegistered(source, entry.id())) helper.fail("Missing upgrade " + source);
            level.setBlockAndUpdate(pos, base.defaultBlockState());
            var stack = TierUpgradeItemData.upgradedCopy(new ItemStack(base), tier);
            TierAddonIntegration.placed(level, pos, stack);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var drops = Block.getDrops(level.getBlockState(pos), level, pos, level.getBlockEntity(pos));
            if (drops.stream().noneMatch(drop -> drop.is(base.asItem()) && TierUpgradeItemData.getTier(drop) == tier))
                helper.fail("Missing authorized lazy drop for " + block + " " + drops);
            if (block != base) {
                ((IWrenchable) block).onSneakWrenched(level.getBlockState(pos), context);
                if (!level.getBlockState(pos).is(base) || Block.getDrops(level.getBlockState(pos), level, pos,
                        level.getBlockEntity(pos)).stream().noneMatch(drop -> TierUpgradeItemData.getTier(drop) == tier))
                    helper.fail("Decasing lost the original tier or dye " + block);
            }
            level.removeBlock(pos, false);
            level.setBlockAndUpdate(pos, base.defaultBlockState());
            if (Block.getDrops(level.getBlockState(pos), level, pos, level.getBlockEntity(pos)).stream()
                    .anyMatch(drop -> TierUpgradeItemData.getTier(drop) != null))
                helper.fail("Reused position retained a lazy tier " + source);
            level.removeBlock(pos, false);
            checked++;
        }
        if (checked != 120) helper.fail("Expected 120 CAL states, got " + checked);
        Block flexible = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("createadditionallogistics:red_flexible_shaft"));
        var paid = TierUpgradeItemData.upgradedCopy(new ItemStack(flexible), tier);
        var wet = flexible.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        level.setBlockAndUpdate(pos, wet);
        TierAddonIntegration.placed(level, pos, paid);
        var beforeWater = level.getBlockState(pos);
        level.removeBlock(pos, false);
        if (!level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.WATER)
                || Block.getDrops(beforeWater, level, pos, null).stream()
                    .noneMatch(drop -> TierUpgradeItemData.getTier(drop) == tier))
            helper.fail("Lost paid tier when inactive shaft was removed into water");
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos, flexible.defaultBlockState());
        TierAddonIntegration.placed(level, pos, paid);
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos, flexible.defaultBlockState());
        var plain = level.getBlockState(pos);
        level.removeBlock(pos, false);
        if (Block.getDrops(plain, level, pos, null).stream().anyMatch(drop -> TierUpgradeItemData.getTier(drop) != null))
            helper.fail("Same-tick plain replacement inherited a removed tier");
        var missing = ResourceLocation.tryParse("fixture:missing_tier");
        var inactive = new ItemStack(flexible);
        TierUpgradeItemData.preserveUnresolved(inactive,
                new UnresolvedTierIdentity(BuiltInRegistries.BLOCK.getKey(flexible), missing, null));
        level.setBlockAndUpdate(pos, flexible.defaultBlockState());
        TierAddonIntegration.placed(level, pos, inactive);
        var dormant = level.getBlockState(pos);
        level.removeBlock(pos, false);
        if (Block.getDrops(dormant, level, pos, null).stream().noneMatch(drop ->
                missing.equals(TierUpgradeItemData.storedTierId(drop)) && TierUpgradeItemData.getTier(drop) == null))
            helper.fail("Lost inactive identity during flexible shaft placement and removal");
        player.setItemInHand(InteractionHand.MAIN_HAND, paid);
        if (!((BlockItem) paid.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, paid, hit))
                .consumesAction() || !level.getBlockState(pos).is(flexible))
            helper.fail("BlockItem placement failed for red flexible shaft");
        for (int turn = 0; turn < 3; turn++) {
            ((IWrenchable) flexible).onWrenched(level.getBlockState(pos), context);
            if (turn < 2 && level.getBlockEntity(pos) == null) helper.fail("Flexible port did not activate");
            if (Block.getDrops(level.getBlockState(pos), level, pos, level.getBlockEntity(pos)).stream()
                    .noneMatch(drop -> drop.is(flexible.asItem()) && TierUpgradeItemData.getTier(drop) == tier))
                helper.fail("Wrench cycle lost flexible shaft tier");
        }
        var old = level.getBlockState(pos);
        level.removeBlock(pos, false);
        if (Block.getDrops(old, level, pos, null).stream()
                .noneMatch(drop -> drop.is(flexible.asItem()) && TierUpgradeItemData.getTier(drop) == tier))
            helper.fail("Tier lost when loot runs after removal");
        Block shaft = BuiltInRegistries.BLOCK.get(shaftId);
        var state = shaft.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        level.setBlockAndUpdate(pos, state);
        var attached = (IAttachedTierBlockEntity) level.getBlockEntity(pos);
        attached.setAttachedTier(tier);
        attached.clearAttachedTier();
        if (Block.getDrops(state, level, pos, level.getBlockEntity(pos)).stream()
                .anyMatch(drop -> TierUpgradeItemData.getTier(drop) != null))
            helper.fail("Cleared tier remained in lazy storage");
        attached.setAttachedTier(tier);
        level.setBlockAndUpdate(pos.west(), state);
        level.setBlockAndUpdate(pos.east(), state);
        helper.runAfterDelay(5, () -> {
            if (level.getBlockEntity(pos) != null) helper.fail("Middle lazy shaft retained a kinetic entity");
            for (var end : new BlockPos[]{pos.east(), pos.west()}) {
                if (!(level.getBlockEntity(end) instanceof KineticBlockEntity kinetic)
                        || !(kinetic instanceof LazyTierStore.Endpoint endpoint)
                        || endpoint.createtiers$rpm() != tier.getMaxRPM()
                        || TierNetworkSnapshot.limitOf(kinetic) != tier.getMaxSU()
                        || CreateTiersAPI.tierOf(kinetic).isPresent())
                    helper.fail("Lost lazy segment limits or transferred item identity");
            }
            var east = (KineticBlockEntity) level.getBlockEntity(pos.east());
            var saved = new net.minecraft.nbt.CompoundTag();
            LazyTierStore.writeLimits(east, saved);
            ((LazyTierStore.Endpoint) east).createtiers$limits(Integer.MAX_VALUE, -1);
            LazyTierStore.readLimits(east, saved);
            if (TierNetworkSnapshot.limitOf(east) != tier.getMaxSU())
                helper.fail("Lost saved lazy limit before the first full walk");
            level.removeBlock(pos.east(), false);
            helper.runAfterDelay(5, () -> {
                if (CreateTiersAPI.tierOf(level.getBlockEntity(pos)).orElse(null) != tier)
                    helper.fail("Reactivated lazy shaft lost its tier");
                System.out.println("CT_CAL_PASS:120-states-and-lazy-reactivation");
                helper.succeed();
            });
        });
    }
}
