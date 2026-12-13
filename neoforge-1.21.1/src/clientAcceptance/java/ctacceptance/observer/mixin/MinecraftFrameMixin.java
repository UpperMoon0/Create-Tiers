package ctacceptance.observer.mixin;

import ctacceptance.observer.ClientObservation;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The real runTick returns after blitting and window.updateDisplay(). */
@Mixin(Minecraft.class)
public abstract class MinecraftFrameMixin {
    @Inject(method = "runTick", at = @At("RETURN"))
    private void ctAcceptance$afterFrame(boolean renderLevel, CallbackInfo ci) {
        ClientObservation.afterFrame((Minecraft) (Object) this);
    }
}
