package com.createtiers.api;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

/** Loader bridge. Addons should use CreateTiersAPI instead. */
public final class AddonRegistration {
    private AddonRegistration() {}

    private record Variant(CreateTiersAPI.Entry entry, CreateTiersAPI.Family factory) {}
    private static final Map<ResourceLocation, Variant> variants = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Block> blocks = new LinkedHashMap<>();

    static void plan(Map<ResourceLocation, CreateTiersAPI.Generation> families, List<CreateTiersAPI.Entry> tiers) {
        families.forEach((family, rule) -> {
            for (var entry : tiers) {
                if (!rule.filter().test(entry)) continue;
                var id = Objects.requireNonNull(ResourceLocation.tryParse(family + "_" + entry.tier().getName()),
                        "Invalid generated addon id for " + family);
                if (variants.putIfAbsent(id, new Variant(entry, rule.factory())) != null)
                    throw new IllegalArgumentException("Duplicate generated addon id: " + id);
            }
        });
    }

    public static void registerBlocks(BiConsumer<ResourceLocation, Block> register) {
        TierRegistry.freeze();
        CreateTiersAPI.resolve();
        TierUpgradeRegistry.freeze();
        variants.forEach((id, variant) -> {
            Block block = variant.factory().createBlock(variant.entry());
            if (!(block instanceof TieredNativeKineticBlock nativeBlock)
                    || nativeBlock.getTier() != variant.entry().tier() || !(block instanceof EntityBlock))
                throw new IllegalArgumentException("Expected intrinsic kinetic block for " + id);
            if (BuiltInRegistries.BLOCK.containsKey(id) || blocks.containsValue(block))
                throw new IllegalArgumentException("Duplicate addon block or id: " + id);
            register.accept(id, block);
            blocks.put(id, block);
        });
    }

    public static void registerItems(BiConsumer<ResourceLocation, BlockItem> register) {
        blocks.forEach((id, block) -> {
            Variant variant = variants.get(id);
            BlockItem item = variant.factory().createItem(variant.entry(), block);
            if (item == null || item.getBlock() != block || BuiltInRegistries.ITEM.containsKey(id))
                throw new IllegalArgumentException("Wrong block or duplicate addon item: " + id);
            register.accept(id, item);
        });
    }

    static void validate() {
        blocks.forEach((id, block) -> {
            var state = block.defaultBlockState();
            var entity = ((EntityBlock) block).newBlockEntity(BlockPos.ZERO, state);
            if (BuiltInRegistries.BLOCK.get(id) != block
                    || !(BuiltInRegistries.ITEM.get(id) instanceof BlockItem item) || item.getBlock() != block
                    || !(entity instanceof KineticBlockEntity)
                    || entity.getType() != ((TieredNativeKineticBlock) block).getExpectedBlockEntityType()
                    || !entity.getType().isValid(state))
                throw new IllegalArgumentException("Invalid generated addon registration: " + id);
        });
    }

    /** Generated block and item IDs share one canonical tier assignment. */
    public static Map<ResourceLocation, ResourceLocation> generatedTiers() {
        Map<ResourceLocation, ResourceLocation> result = new LinkedHashMap<>();
        variants.forEach((id, variant) -> result.put(id, variant.entry().id()));
        return Map.copyOf(result);
    }

    static void clearForTests() {
        variants.clear();
        blocks.clear();
    }
}
