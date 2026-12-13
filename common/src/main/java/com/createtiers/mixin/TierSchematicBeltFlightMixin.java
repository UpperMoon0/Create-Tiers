package com.createtiers.mixin;

import com.createtiers.foundation.utility.TierSchematicBelts;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LaunchedItem.ForBelt.class, remap = false)
public abstract class TierSchematicBeltFlightMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void createtiers$placePaidPulleys(Level world, CallbackInfo ci) {
        LaunchedItem.ForBelt flight = (LaunchedItem.ForBelt) (Object) this;
        if (!TierSchematicBelts.hasPayload(flight)) return;
        TierSchematicBelts.place(world, flight);
        ci.cancel();
    }
}
