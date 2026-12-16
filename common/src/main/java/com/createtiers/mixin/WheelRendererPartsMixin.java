package com.createtiers.mixin;

import com.createtiers.client.WheelParts;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelBlockEntity;
import com.simibubi.create.content.kinetics.waterwheel.WaterWheelRenderer;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WaterWheelRenderer.class, remap = false)
abstract class WheelRendererPartsMixin {
    @Inject(method = "getRotatedModel(Lcom/simibubi/create/content/kinetics/waterwheel/WaterWheelBlockEntity;"
            + "Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;",
            at = @At("HEAD"), cancellable = true)
    private void createtiers$wheel(WaterWheelBlockEntity wheel, BlockState state,
            CallbackInfoReturnable<SuperByteBuffer> result) {
        var parts = WheelParts.resolve(wheel);
        if (parts != null) result.setReturnValue(parts.buffer());
    }
}
