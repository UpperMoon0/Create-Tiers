package com.createtiers.client;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.createtiers.content.kinetics.TieredEncasedCogwheelBlock;
import com.createtiers.content.kinetics.TieredEncasedShaftBlock;
import com.createtiers.registry.CreateEncasingVariants;
import com.createtiers.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.CreateClient;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Reuses each supported Create casing's actual model wrapper and face policy. */
final class TieredCasingModels {
    private TieredCasingModels() {}

    static void forEach(BiConsumer<Block, Function<BakedModel, ? extends BakedModel>> consumer) {
        Map<Block, Block> sources = new IdentityHashMap<>();
        for (Block block : ModBlocks.ENCASED_SHAFTS) {
            Block casing = ((TieredEncasedShaftBlock) block).getCasing();
            for (var variant : CreateEncasingVariants.shaftVariants()) {
                if (variant.casingBlock() == casing) sources.put(block, variant.sourceBlock());
            }
        }
        for (Block block : ModBlocks.ENCASED_COGWHEELS) {
            Block casing = ((TieredEncasedCogwheelBlock) block).getCasing();
            for (var variant : CreateEncasingVariants.cogwheelVariants()) {
                if (variant.casingBlock() == casing) sources.put(block, variant.sourceBlock());
            }
        }
        for (Block block : ModBlocks.ENCASED_LARGE_COGWHEELS) {
            Block casing = ((TieredEncasedCogwheelBlock) block).getCasing();
            for (var variant : CreateEncasingVariants.largeCogwheelVariants()) {
                if (variant.casingBlock() == casing) sources.put(block, variant.sourceBlock());
            }
        }
        ModBlocks.GEARBOXES.forEach(block -> sources.put(block, AllBlocks.GEARBOX.get()));

        Map<Block, Function<BakedModel, ? extends BakedModel>> wrappers = new IdentityHashMap<>();
        CreateClient.MODEL_SWAPPER.getCustomBlockModels().forEach(wrappers::put);
        sources.forEach((block, source) -> {
            var entry = CreateClient.CASING_CONNECTIVITY.get(source.defaultBlockState());
            var wrapper = wrappers.get(source);
            if (entry != null) {
                CreateClient.CASING_CONNECTIVITY.make(block, entry.getCasing(),
                        (state, face) -> entry.isSideValid(sourceState(source, state), face));
            }
            if (wrapper != null) consumer.accept(block, wrapper);
        });
    }

    private static BlockState sourceState(Block source, BlockState state) {
        BlockState result = source.defaultBlockState();
        for (Property<?> property : state.getProperties()) result = copyProperty(result, state, property);
        return result;
    }

    private static <T extends Comparable<T>> BlockState copyProperty(BlockState result, BlockState state,
            Property<T> property) {
        return result.hasProperty(property) ? result.setValue(property, state.getValue(property)) : result;
    }
}
