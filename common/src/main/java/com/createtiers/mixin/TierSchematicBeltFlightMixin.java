package com.createtiers.mixin;

import com.createtiers.foundation.utility.TierSchematicBelts;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A paid belt remains in Create's serialized flight list until placed or recovered. */
@Mixin(value = LaunchedItem.class, remap = false)
public abstract class TierSchematicBeltFlightMixin {
    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void createtiers$finishPaidBelt(Level world, CallbackInfoReturnable<Boolean> cir) {
        LaunchedItem flight = (LaunchedItem) (Object) this;
        if (!(flight instanceof LaunchedItem.ForBelt belt) || !TierSchematicBelts.hasPayload(belt)
                || flight.ticksRemaining > 0 || world.isClientSide) return;
        cir.setReturnValue(TierSchematicBelts.finishFlight(world, belt));
    }
}
