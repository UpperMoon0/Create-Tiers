package com.createtiers.mixin;

import com.createtiers.client.PartRendering;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = dev.engine_room.flywheel.lib.model.Models.class, remap = false)
abstract class FlywheelPartsMixin {
    @ModifyVariable(method = {"partial"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static PartialModel createtiers$part(PartialModel model) {
        return PartRendering.select(model);
    }
}
