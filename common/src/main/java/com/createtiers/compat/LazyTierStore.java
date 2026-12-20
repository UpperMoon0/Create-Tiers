package com.createtiers.compat;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Only paid segments have entries. Never create a block entity for an inactive segment. */
public abstract class LazyTierStore extends SavedData {
    private record Segment(ResourceLocation source, ResourceLocation tier) {
        Tier resolve(BlockState state) {
            return source.equals(AdditionalLogistics.source(state.getBlock()))
                    && TierUpgradeRegistry.isRegistered(source, tier) ? TierRegistry.get(tier) : null;
        }
    }

    private final Map<Long, Segment> segments = new HashMap<>();
    // Player destruction evaluates loot after removing the block, in the same tick.
    private final Map<Long, Segment> removed = new HashMap<>();
    private long removalTick = Long.MIN_VALUE;

    public static void placed(Level world, BlockPos pos, ItemStack stack) {
        if (!(world instanceof ServerLevel level) || stack.isEmpty()) return;
        var source = AdditionalLogistics.source(world.getBlockState(pos).getBlock());
        if (source == null || !source.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return;
        Tier tier = TierUpgradeItemData.getTier(stack);
        if (tier == null) return;
        LazyTierStore store = LazyTierData.get(level);
        store.segments.put(pos.asLong(), new Segment(source, TierRegistry.getId(tier)));
        store.setDirty();
    }

    public static void changed(Level world, BlockPos pos, BlockState old, BlockState next) {
        if (!(world instanceof ServerLevel level) || old == null || old.getBlock() == next.getBlock()) return;
        var source = AdditionalLogistics.source(old.getBlock());
        if (source == null || source.equals(AdditionalLogistics.source(next.getBlock()))) return;
        LazyTierStore store = LazyTierData.get(level);
        var segment = store.segments.remove(pos.asLong());
        if (segment == null) return;
        if (store.removalTick != level.getGameTime()) {
            store.removed.clear();
            store.removalTick = level.getGameTime();
        }
        store.removed.put(pos.asLong(), segment);
        store.setDirty();
    }

    public static void drops(BlockState state, LootParams.Builder params, List<ItemStack> drops) {
        var source = AdditionalLogistics.source(state.getBlock());
        if (source == null) return;
        var origin = params.getOptionalParameter(LootContextParams.ORIGIN);
        if (origin == null) return;
        var level = params.getLevel();
        LazyTierStore store = LazyTierData.get(level);
        var pos = BlockPos.containing(origin);
        Segment segment = store.segments.get(pos.asLong());
        if (segment == null && store.removalTick == level.getGameTime() && level.getBlockState(pos).isAir())
            segment = store.removed.remove(pos.asLong());
        if (segment == null) return;
        Tier tier = segment.resolve(state);
        if (tier == null) return;
        for (ItemStack stack : drops)
            if (!stack.isEmpty() && source.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())))
                TierUpgradeItemData.setTier(stack, tier);
    }

    public interface Walk {
        Set<BlockPos> createtiers$visited();
        TreeMap<BlockPos, KineticBlockEntity> createtiers$entities();
    }

    public interface Endpoint {
        void createtiers$limits(int rpm, int su);
        int createtiers$rpm();
        int createtiers$su();
    }

    /** Reuse CAL's own graph walk, including configured sides, colors and unloaded boundaries. */
    public void reconcile(ServerLevel level, Walk walk) {
        int rpm = Integer.MAX_VALUE;
        int su = -1;
        for (BlockPos pos : walk.createtiers$visited()) {
            Segment segment = segments.get(pos.asLong());
            if (segment == null) continue;
            var state = level.getBlockState(pos);
            Tier tier = segment.resolve(state);
            if (tier == null) continue;
            KineticBlockEntity entity = walk.createtiers$entities().get(pos);
            if (entity instanceof IAttachedTierBlockEntity attached) {
                if (entity instanceof IReplacementSourceBlockEntity replacement
                        && !segment.source.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()))
                        && !segment.source.equals(replacement.getCreateTiersReplacementSourceBlockId()))
                    replacement.setCreateTiersReplacementSourceBlockId(segment.source);
                if (attached.getAttachedTier() != tier) attached.setAttachedTier(tier);
            } else {
                rpm = Math.min(rpm, tier.getMaxRPM());
                su = su < 0 ? tier.getMaxSU() : Math.min(su, tier.getMaxSU());
            }
        }
        for (var entity : walk.createtiers$entities().values())
            if (entity instanceof Endpoint endpoint) endpoint.createtiers$limits(rpm, su);
    }

    protected void readSegments(CompoundTag root) {
        ListTag list = root.getList("Segments", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            var source = ResourceLocation.tryParse(tag.getString("Source"));
            var tier = ResourceLocation.tryParse(tag.getString("Tier"));
            if (source != null && tier != null && tag.contains("Pos", Tag.TAG_LONG))
                segments.put(tag.getLong("Pos"), new Segment(source, tier));
        }
    }

    protected CompoundTag writeSegments(CompoundTag root) {
        ListTag list = new ListTag();
        segments.forEach((pos, segment) -> {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Pos", pos);
            tag.putString("Source", segment.source.toString());
            tag.putString("Tier", segment.tier.toString());
            list.add(tag);
        });
        root.put("Segments", list);
        return root;
    }
}
