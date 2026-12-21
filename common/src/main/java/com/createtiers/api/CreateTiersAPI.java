package com.createtiers.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Declare integrations on both sides during mod construction, before block registration. */
public final class CreateTiersAPI {
    private CreateTiersAPI() {}

    public record Entry(ResourceLocation id, Tier tier) {}

    /** A separate block and block item for each selected tier. Supply fresh instances. */
    public interface Family {
        Block createBlock(Entry entry);

        default BlockItem createItem(Entry entry, Block block) {
            return new BlockItem(block, new Item.Properties());
        }
    }

    record Component(Predicate<Entry> filter, boolean defaultRecipe) {}
    record Generation(Predicate<Entry> filter, Family factory) {}

    // Sort independently of parallel mod construction order.
    private static final Map<ResourceLocation, Consumer<List<Entry>>> listeners = new TreeMap<>();
    private static final Map<ResourceLocation, Component> components = new TreeMap<>();
    private static final Map<ResourceLocation, Generation> families = new TreeMap<>();
    private static boolean closed;

    public static synchronized void onTiersReady(ResourceLocation key, Consumer<List<Entry>> listener) {
        declare(listeners, key, listener);
    }

    /** Authorize an existing block item for every tier, with recipes left to the pack. */
    public static void registerComponent(ResourceLocation item) {
        registerComponent(item, entry -> true, false);
    }

    /** Existing explicit item/tier declarations take precedence over this fallback. */
    public static synchronized void registerComponent(ResourceLocation item, Predicate<Entry> filter,
                                                       boolean defaultRecipe) {
        declare(components, item, new Component(Objects.requireNonNull(filter), defaultRecipe));
    }

    /** Register under the addon's namespace. Generated ids are familyPath_tierName. */
    public static synchronized void registerFamily(ResourceLocation id, Predicate<Entry> filter, Family factory) {
        declare(families, id, new Generation(Objects.requireNonNull(filter), Objects.requireNonNull(factory)));
    }

    private static <T> void declare(Map<ResourceLocation, T> map, ResourceLocation id, T value) {
        if (closed || TierRegistry.isFrozen() || TierUpgradeRegistry.isFrozen())
            throw new IllegalStateException("Addon registration has closed: " + id);
        if (Set.of("minecraft", "create", "createtiers").contains(id.getNamespace()))
            throw new IllegalArgumentException("Use an addon-owned id: " + id);
        if (map.putIfAbsent(id, Objects.requireNonNull(value)) != null)
            throw new IllegalArgumentException("Duplicate addon declaration: " + id);
    }

    /** Evaluate addon-owned machine behavior against the current intrinsic or attached tier. */
    public static <T> T behavior(BlockEntity machine, Function<Tier, T> whenTiered, T fallback) {
        return tierOf(machine).map(whenTiered).orElse(fallback);
    }

    public static Optional<Tier> tierOf(BlockEntity machine) {
        return machine instanceof ITieredBlockEntity tiered ? Optional.ofNullable(tiered.getTier()) : Optional.empty();
    }

    static synchronized void resolve() {
        if (closed) throw new IllegalStateException("Addon registration already resolved");
        closed = true;
        List<Entry> tiers = TierRegistry.getAllTiers().stream()
                .map(tier -> new Entry(TierRegistry.getId(tier), tier)).toList();
        listeners.values().forEach(listener -> listener.accept(tiers));
        var upgrades = new java.util.ArrayList<TierUpgradeRegistry.Registration>();
        components.forEach((item, rule) -> {
            for (Entry entry : tiers) {
                if (!TierUpgradeRegistry.isRegistered(item, entry.id()) && rule.filter().test(entry))
                    upgrades.add(new TierUpgradeRegistry.Registration(item, entry.id(), rule.defaultRecipe()));
            }
        });
        AddonRegistration.plan(families, tiers);
        TierUpgradeRegistry.registerAll(upgrades);
    }

    static synchronized void clearForTests() {
        listeners.clear();
        components.clear();
        families.clear();
        closed = false;
        AddonRegistration.clearForTests();
    }
}
