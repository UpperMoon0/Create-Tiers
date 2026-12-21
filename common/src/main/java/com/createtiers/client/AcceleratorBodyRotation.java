package com.createtiers.client;

import com.createtiers.compat.AdditionalLogistics;
import com.mojang.math.Transformation;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/** The partial is baked facing up. Match CAL's package_accelerator blockstate variants. */
final class AcceleratorBodyRotation {
    private final Map<Direction, Direction> forward = new EnumMap<>(Direction.class);
    private final Map<Direction, Direction> inverse = new EnumMap<>(Direction.class);
    private final Consumer<BakedQuad> rotateVertices;
    // Lifetime is one blockstate wrapper, discarded on model reload.
    private final Map<BakedQuad, BakedQuad> rotated = new ConcurrentHashMap<>();

    static AcceleratorBodyRotation forState(ResourceLocation owner, BlockState state,
                                            Function<Transformation, Consumer<BakedQuad>> factory) {
        if (!AdditionalLogistics.MOD.equals(owner.getNamespace()) || !"package_accelerator".equals(owner.getPath())
                || !state.hasProperty(BlockStateProperties.FACING)) return null;
        Direction facing = state.getValue(BlockStateProperties.FACING);
        return facing == Direction.UP ? null : new AcceleratorBodyRotation(facing, factory);
    }

    AcceleratorBodyRotation(Direction facing, Function<Transformation, Consumer<BakedQuad>> factory) {
        var rotation = switch (facing) {
            case UP -> BlockModelRotation.X0_Y0;
            case DOWN -> BlockModelRotation.X180_Y0;
            case NORTH -> BlockModelRotation.X90_Y0;
            case EAST -> BlockModelRotation.X90_Y90;
            case SOUTH -> BlockModelRotation.X90_Y180;
            case WEST -> BlockModelRotation.X90_Y270;
        };
        var transform = rotation.getRotation();
        for (Direction direction : Direction.values()) {
            Direction target = Direction.rotate(transform.getMatrix(), direction);
            forward.put(direction, target);
            inverse.put(target, direction);
        }
        rotateVertices = factory.apply(transform.blockCenterToCorner());
    }

    Direction sourceSide(Direction side) {
        return side == null ? null : inverse.get(side);
    }

    List<BakedQuad> apply(List<BakedQuad> quads) {
        if (quads.isEmpty()) return quads;
        return quads.stream().map(quad -> rotated.computeIfAbsent(quad, this::rotate)).toList();
    }

    private BakedQuad rotate(BakedQuad quad) {
        var result = new BakedQuad(quad.getVertices().clone(), quad.getTintIndex(), forward.get(quad.getDirection()),
                quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion());
        rotateVertices.accept(result);
        return result;
    }
}
