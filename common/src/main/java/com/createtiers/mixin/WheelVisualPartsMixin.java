package com.createtiers.mixin;

import com.createtiers.client.WheelParts;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelBlockEntity;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelVisual;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WaterWheelVisual.class, remap = false)
abstract class WheelVisualPartsMixin {
    @WrapOperation(method = "setupInstance", at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/lib/util/RendererReloadCache;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object createtiers$wheel(RendererReloadCache<?, ?> cache, Object key, Operation<Object> original) {
        var wheel = (WaterWheelBlockEntity) ((AbstractBlockEntityVisualAccessor) this).createtiers$blockEntity();
        var parts = WheelParts.resolve(wheel);
        return parts == null ? original.call(cache, key) : parts.model();
    }
}
