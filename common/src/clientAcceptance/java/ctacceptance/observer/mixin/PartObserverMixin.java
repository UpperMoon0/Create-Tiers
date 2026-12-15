package ctacceptance.observer.mixin;

import ctacceptance.observer.MachinePartChecks;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.resources.model.BakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PartialModel.class, remap = false)
abstract class PartObserverMixin {
    @Inject(method = "get", at = @At("RETURN"))
    private void observe(CallbackInfoReturnable<BakedModel> result) {
        if (result.getReturnValue() != null)
            MachinePartChecks.observe(((PartialModel) (Object) this).modelLocation());
    }
}
