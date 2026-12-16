package com.createtiers.client;

import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.waterwheel.LargeWaterWheelBlock;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelBlock;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelBlockEntity;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelRenderer;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperBufferFactory;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.SuperByteBufferCache;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Keep Create's material remapping, but include the chosen partial in each cache key. */
public record WheelParts(PartialModel partial, BlockState material, BlockState state) {
    private static final SuperByteBufferCache.Compartment<WheelParts> BUFFERS = new SuperByteBufferCache.Compartment<>();
    private static final RendererReloadCache<WheelParts, Model> MODELS =
            new RendererReloadCache<>(key -> WheelModelBuilder.build(key.baked()));

    static {
        SuperByteBufferCache.getInstance().registerCompartment(BUFFERS);
    }

    public static WheelParts resolve(WaterWheelBlockEntity wheel) {
        var state = wheel.getBlockState();
        var source = AllPartialModels.WATER_WHEEL;
        if (state.getBlock() instanceof LargeWaterWheelBlock) {
            source = state.getValue(LargeWaterWheelBlock.EXTENSION)
                    ? AllPartialModels.LARGE_WATER_WHEEL_EXTENSION : AllPartialModels.LARGE_WATER_WHEEL;
        }
        var selected = PartRendering.find(wheel, source.modelLocation());
        return selected == null ? null : new WheelParts(selected, wheel.material, state);
    }

    private BakedModel baked() { return WaterWheelRenderer.generateModel(partial.get(), material); }

    public Model model() { return MODELS.get(this); }

    public SuperByteBuffer buffer() {
        return SuperByteBufferCache.getInstance().get(BUFFERS, this, () -> {
            Direction facing = state.getBlock() instanceof LargeWaterWheelBlock
                    ? Direction.fromAxisAndDirection(state.getValue(LargeWaterWheelBlock.AXIS), Direction.AxisDirection.POSITIVE)
                    : state.getValue(WaterWheelBlock.FACING);
            return SuperBufferFactory.getInstance().createForBlock(baked(), Blocks.AIR.defaultBlockState(),
                    CachedBuffers.rotateToFaceVertical(facing).get());
        });
    }
}
