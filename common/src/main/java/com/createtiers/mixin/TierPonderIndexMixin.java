package com.createtiers.mixin;

import com.createtiers.client.TierPonder;
import net.createmod.ponder.foundation.PonderIndex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PonderIndex.class, remap = false)
public abstract class TierPonderIndexMixin {
    // Plugin iteration order is not guaranteed. Wait for all upstream boards on every reload.
    @Inject(method = "registerAll", at = @At("RETURN"))
    private static void createtiers$registerVariants(CallbackInfo ci) {
        TierPonder.register();
    }
}
