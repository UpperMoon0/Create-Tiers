package com.createtiers.client;

import com.mojang.math.Transformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import java.util.List;
import java.util.function.Consumer;

/** Snapshot the attached tier's static body during model data collection, never in the shared blockstate. */
final class PartBodyModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<BakedModel> BODY = new ModelProperty<>();

    private final AcceleratorBodyRotation rotation;

    PartBodyModel(BakedModel original, ResourceLocation owner, BlockState state) {
        super(original);
        rotation = AcceleratorBodyRotation.forState(owner, state, PartBodyModel::vertexTransform);
    }

    static Consumer<BakedQuad> vertexTransform(Transformation transform) {
        return QuadTransformers.applying(transform)::processInPlace;
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData input) {
        var data = originalModel.getModelData(world, pos, state, input);
        if (world.getBlockEntity(pos) instanceof KineticBlockEntity be) {
            var tier = AttachedTierVisuals.getVisualTier(be);
            var body = PartModels.body(tier, BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            if (body != null) return data.derive().with(BODY, body.get()).build();
        }
        return data;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
            ModelData data, RenderType type) {
        var body = data.get(BODY);
        if (body == null) return originalModel.getQuads(state, side, random, data, type);
        if (rotation == null) return body.getQuads(state, side, random, data, type);
        return rotation.apply(body.getQuads(state, rotation.sourceSide(side), random, data, type));
    }
}
