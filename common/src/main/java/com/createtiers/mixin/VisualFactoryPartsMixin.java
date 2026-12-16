package com.createtiers.mixin;

import com.createtiers.client.PartRendering;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.engine_room.flywheel.api.visual.BlockEntityVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = SimpleBlockEntityVisualizer.class, remap = false)
abstract class VisualFactoryPartsMixin {
    @WrapOperation(method = "createVisual", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/lib/visualization/SimpleBlockEntityVisualizer$Factory;create("
                    + "Ldev/engine_room/flywheel/api/visualization/VisualizationContext;"
                    + "Lnet/minecraft/world/level/block/entity/BlockEntity;F)Ldev/engine_room/flywheel/api/visual/BlockEntityVisual;"))
    private BlockEntityVisual<?> createtiers$scope(SimpleBlockEntityVisualizer.Factory<?> factory,
            VisualizationContext context, BlockEntity be, float tick, Operation<BlockEntityVisual<?>> original) {
        if (!PartRendering.active()) return original.call(factory, context, be, tick);
        var previous = PartRendering.enter(be);
        try {
            return original.call(factory, context, be, tick);
        } finally {
            PartRendering.exit(previous);
        }
    }
}
