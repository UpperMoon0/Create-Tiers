package com.createtiers.compat;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.IUnresolvedTierIdentity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.createtiers.foundation.utility.UnresolvedTierIdentity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.HashMap;
import java.util.HashSet;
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
    private record Removal(Segment segment, BlockState previous, BlockState remaining) {}
    private final Map<Long, Removal> removed = new HashMap<>();
    private long removalTick = Long.MIN_VALUE;

    public static void placed(Level world, BlockPos pos, ItemStack stack) {
        if (!(world instanceof ServerLevel level) || stack.isEmpty()) return;
        var source = AdditionalLogistics.source(world.getBlockState(pos).getBlock());
        if (source == null || !source.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return;
        var id = TierUpgradeItemData.storedTierId(stack);
        if (id == null) return;
        LazyTierStore store = LazyTierData.get(level);
        store.put(pos, new Segment(source, id));
    }

    private void put(BlockPos pos, Segment value) {
        Segment old = value == null ? segments.remove(pos.asLong()) : segments.put(pos.asLong(), value);
        if (!java.util.Objects.equals(old, value)) setDirty();
    }

    /** Import legacy attachments and item/contraption NBT once the entity actually owns this position. */
    public static void capture(KineticBlockEntity entity) {
        if (!(entity instanceof Endpoint) || !(entity instanceof IAttachedTierBlockEntity attached)) return;
        var id = attached.getAttachedTierId();
        if (id == null && entity instanceof IUnresolvedTierIdentity inactive) {
            var identity = inactive.createtiers$getUnresolvedIdentity();
            if (identity != null) id = identity.tierId();
        }
        if (id != null) remember(entity, id);
    }

    public static void remember(KineticBlockEntity entity, ResourceLocation tier) {
        if (!(entity instanceof Endpoint) || !(entity.getLevel() instanceof ServerLevel level)) return;
        var source = AdditionalLogistics.source(entity.getBlockState().getBlock());
        var pos = entity.getBlockPos();
        if (source == null || entity.isRemoved() || !level.isLoaded(pos) || level.getBlockEntity(pos) != entity) return;
        // A casing identifies a possible source, not evidence that this entity paid for one.
        // Its provenance getter validates the actual recorded source against the current state.
        if (tier != null && !source.equals(BuiltInRegistries.BLOCK.getKey(entity.getBlockState().getBlock()))
                && (!(entity instanceof IReplacementSourceBlockEntity provenance)
                    || !source.equals(provenance.getCreateTiersReplacementSourceBlockId()))) return;
        LazyTierStore store = LazyTierData.get(level);
        store.put(pos, tier == null ? null : new Segment(source, tier));
    }

    public static void changed(Level world, BlockPos pos, BlockState old, BlockState next) {
        if (!(world instanceof ServerLevel level) || old == null || old.getBlock() == next.getBlock()) return;
        var source = AdditionalLogistics.source(old.getBlock());
        var destination = AdditionalLogistics.source(next.getBlock());
        if (source == null && destination == null) return;
        LazyTierStore store = LazyTierData.get(level);
        long key = pos.asLong();
        store.removed.remove(key);
        if (source != null && source.equals(destination)) return;
        var segment = store.segments.remove(key);
        if (segment == null) return;
        store.setDirty();
        if (!segment.source.equals(source) || (!next.isAir() && next != old.getFluidState().createLegacyBlock())) return;
        if (store.removalTick != level.getGameTime()) {
            store.removed.clear();
            store.removalTick = level.getGameTime();
        }
        store.removed.put(key, new Removal(segment, old, next));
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
        if (segment == null && store.removalTick == level.getGameTime()) {
            Removal removal = store.removed.get(pos.asLong());
            if (removal == null || removal.previous != state || removal.remaining != level.getBlockState(pos)) return;
            segment = removal.segment;
        }
        if (segment == null || !segment.source.equals(source)) return;
        Tier tier = segment.resolve(state);
        for (ItemStack stack : drops) {
            if (stack.isEmpty() || !source.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) continue;
            if (tier != null) TierUpgradeItemData.setTier(stack, tier);
            else TierUpgradeItemData.preserveUnresolved(stack, new UnresolvedTierIdentity(source, segment.tier, null));
            store.removed.remove(pos.asLong());
        }
    }

    public interface Walk {
        Set<BlockPos> createtiers$visited();
        TreeMap<BlockPos, KineticBlockEntity> createtiers$entities();
    }

    public interface Endpoint {
        void createtiers$limits(int rpm, int su);
        void createtiers$watch(Boundary boundary);
        int createtiers$rpm();
        int createtiers$su();
    }

    /** Shared by a walk's endpoints, with no retained references to levels or entities. */
    public record Boundary(Set<Long> loaded, Set<Long> missing) {
        public boolean changed(ServerLevel level) {
            return changed(key -> level.hasChunk(ChunkPos.getX(key), ChunkPos.getZ(key)));
        }

        boolean changed(java.util.function.LongPredicate present) {
            for (long chunk : missing) if (present.test(chunk)) return true;
            for (long chunk : loaded) if (!present.test(chunk)) return true;
            return false;
        }
    }

    // The native walk stops at unloaded neighbors. Look only at outward-facing
    // connections on chunk edges, without requesting the neighbor's block state.
    private static void checkEdge(ServerLevel level, BlockPos pos, Direction side, Set<Long> missing) {
        BlockPos next = pos.relative(side);
        if (level.isLoaded(next)) return;
        BlockState state = level.getBlockState(pos);
        String key = side.getName();
        if (state.hasProperty(BlockStateProperties.AXIS)) {
            if (state.getValue(BlockStateProperties.AXIS) != side.getAxis()) return;
            key = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? "positive" : "negative";
        }
        if (state.getBlock().getStateDefinition().getProperty(key) instanceof BooleanProperty connected
                && state.getValue(connected)) missing.add(ChunkPos.asLong(next));
    }

    public static void writeLimits(KineticBlockEntity entity, CompoundTag tag) {
        if (!(entity instanceof Endpoint endpoint) || endpoint.createtiers$su() < 0) return;
        tag.putInt("CreateTiersLazyRPM", endpoint.createtiers$rpm());
        tag.putInt("CreateTiersLazySU", endpoint.createtiers$su());
    }

    public static void readLimits(KineticBlockEntity entity, CompoundTag tag) {
        if (!(entity instanceof Endpoint endpoint)) return;
        int rpm = tag.getInt("CreateTiersLazyRPM");
        int su = tag.getInt("CreateTiersLazySU");
        if (rpm > 0 && su > 0) endpoint.createtiers$limits(rpm, su);
    }

    /** Reuse CAL's own graph walk, including configured sides, colors and unloaded boundaries. */
    public void reconcile(ServerLevel level, Walk walk) {
        int rpm = Integer.MAX_VALUE;
        int su = -1;
        if (walk.createtiers$entities().isEmpty()) return;
        var loaded = new HashSet<Long>();
        var missing = new HashSet<Long>();
        for (BlockPos pos : walk.createtiers$visited()) {
            loaded.add(ChunkPos.asLong(pos));
            if ((pos.getX() & 15) == 0) checkEdge(level, pos, Direction.WEST, missing);
            if ((pos.getX() & 15) == 15) checkEdge(level, pos, Direction.EAST, missing);
            if ((pos.getZ() & 15) == 0) checkEdge(level, pos, Direction.NORTH, missing);
            if ((pos.getZ() & 15) == 15) checkEdge(level, pos, Direction.SOUTH, missing);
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
        Boundary boundary = loaded.size() == 1 && missing.isEmpty() ? null
                : new Boundary(Set.copyOf(loaded), Set.copyOf(missing));
        if (!missing.isEmpty()) {
            // A partial walk must never relax a previous constraint.
            for (var entity : walk.createtiers$entities().values()) {
                if (entity instanceof Endpoint endpoint && endpoint.createtiers$su() >= 0) {
                    rpm = Math.min(rpm, endpoint.createtiers$rpm());
                    su = su < 0 ? endpoint.createtiers$su() : Math.min(su, endpoint.createtiers$su());
                }
            }
        }
        for (var entity : walk.createtiers$entities().values()) {
            if (entity instanceof Endpoint endpoint) {
                endpoint.createtiers$watch(boundary);
                endpoint.createtiers$limits(rpm, su);
            }
        }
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
