package ctacceptance.observer.mixin;

import ctacceptance.observer.ClientObservation;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.gui.LoadingErrorScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the translated message of a row that was actually rendered. */
@Mixin(value = LoadingErrorScreen.LoadingEntryList.LoadingMessageEntry.class, remap = false)
public abstract class LoadingMessageEntryMixin {
    @Shadow @Final private Component message;

    @Inject(method = "render", at = @At("RETURN"), remap = false)
    private void ctAcceptance$observeRenderedRow(CallbackInfo ci) {
        ClientObservation.observeErrorRow(message.getString());
    }
}
