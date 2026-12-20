package com.createtiers.api;

import com.createtiers.CreateTiers;
import com.createtiers.compat.AdditionalLogistics;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.gauge.GaugeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Opt-in native compatibility for third-party kinetic components.
 * Register in the integrating mod's initialization, before common setup.
 * Registration describes compatibility, never grants a tier upgrade or a recipe.
 */
public final class TierComponentAdapters {
    public enum VisualPolicy { PRESERVE, SHAFT_ONLY, COGWHEEL, FULL }

    /** A specific source and legal destination state; no inheritance-wide rules. */
    public record Replacement(ResourceLocation sourceBlock, Predicate<BlockState> acceptsState) {
        public Replacement {
            Objects.requireNonNull(sourceBlock, "source block");
            Objects.requireNonNull(acceptsState, "replacement state predicate");
        }

        public Replacement(ResourceLocation sourceBlock) {
            this(sourceBlock, ignored -> true);
        }
    }

    /**
     * Descriptor for a third-party registered block. A direct component can
     * have no replacement rules. Source blocks may be ordinary native Create
     * blocks or other addon-owned kinetic blocks.
     */
    public record Adapter(ResourceLocation block, VisualPolicy visuals, List<Replacement> replacements) {
        public Adapter {
            Objects.requireNonNull(block, "adapter block");
            Objects.requireNonNull(visuals, "visual policy");
            replacements = List.copyOf(replacements);
            Set<ResourceLocation> sources = new HashSet<>();
            for (Replacement replacement : replacements) {
                if (block.equals(replacement.sourceBlock()) || !sources.add(replacement.sourceBlock()))
                    throw new IllegalArgumentException("Duplicate or self replacement in adapter for " + block);
            }
            if (Set.of("minecraft", "create", "createtiers").contains(block.getNamespace()))
                throw new IllegalArgumentException("Native component rules cannot be replaced by an addon adapter: " + block);
        }
    }

    private record Resolved(Adapter adapter, Map<Block, Predicate<BlockState>> sources) {}

    private static final Map<ResourceLocation, Adapter> PENDING = new LinkedHashMap<>();
    private static volatile Map<Block, Resolved> resolved = Map.of();
    private static boolean frozen;

    private TierComponentAdapters() {}

    public static synchronized void register(Adapter adapter) {
        registerAll(List.of(adapter));
    }

    /** Atomically register descriptors; unknown block IDs are checked once registries are stable. */
    public static synchronized void registerAll(Collection<Adapter> adapters) {
        if (frozen) throw new IllegalStateException("Create Tiers adapter registry is finalized");
        var entries = List.copyOf(adapters);
        var ids = new HashSet<>(PENDING.keySet());
        for (Adapter adapter : entries)
            if (!ids.add(adapter.block())) throw new IllegalArgumentException("Duplicate addon adapter " + adapter.block());
        for (Adapter adapter : entries) PENDING.put(adapter.block(), adapter);
    }

    public static synchronized List<Adapter> declarations() {
        return List.copyOf(PENDING.values());
    }

    public static synchronized boolean isFrozen() { return frozen; }

    /** Called by loader common setup after block and block-entity registries are complete. */
    static synchronized void finalizeAdapters() {
        if (frozen) return;
        Map<Block, Resolved> next = new IdentityHashMap<>();
        for (Adapter adapter : PENDING.values()) {
            Block target = requireKinetic(adapter.block());
            Map<Block, Predicate<BlockState>> sources = new IdentityHashMap<>();
            for (Replacement replacement : adapter.replacements()) {
                Block source = requireKinetic(replacement.sourceBlock());
                sources.put(source, replacement.acceptsState());
            }
            next.put(target, new Resolved(adapter, Collections.unmodifiableMap(sources)));
        }
        resolved = Collections.unmodifiableMap(next);
        frozen = true;
        CreateTiers.LOGGER.info("Finalized {} explicit kinetic addon adapters", next.size());
    }

    private static Block requireKinetic(ResourceLocation id) {
        Block block = BuiltInRegistries.BLOCK.get(id);
        if (id.equals(BuiltInRegistries.BLOCK.getKey(block)) && TierUpgradeRegistry.isConfigDependentNativeBlock(block))
            return block;
        if (!id.equals(BuiltInRegistries.BLOCK.getKey(block))
                || block instanceof GaugeBlock || block instanceof TieredNativeKineticBlock
                || !(block instanceof EntityBlock entity)
                || !(entity.newBlockEntity(BlockPos.ZERO, AdditionalLogistics.validationState(block)) instanceof KineticBlockEntity kinetic)
                || !kinetic.getType().isValid(AdditionalLogistics.validationState(block))
                || kinetic instanceof ITieredBlockEntity tiered && tiered.getTier() != null)
            throw new IllegalArgumentException("Adapter references missing or incompatible ordinary kinetic block " + id);
        return block;
    }

    /** Returns null for a native or not-explicitly-adapted component. */
    public static Adapter get(Block block) {
        Resolved entry = resolved.get(block);
        return entry == null ? null : entry.adapter();
    }

    /** State-level replacement identity, constrained to registered exact block pairs. */
    public static boolean isReplacement(BlockState target, Block source) {
        Resolved entry = resolved.get(target.getBlock());
        if (entry == null) return false;
        Predicate<BlockState> predicate = entry.sources().get(source);
        return predicate != null && predicate.test(target);
    }

    static synchronized void clearForTests() {
        PENDING.clear();
        resolved = Map.of();
        frozen = false;
    }
}
