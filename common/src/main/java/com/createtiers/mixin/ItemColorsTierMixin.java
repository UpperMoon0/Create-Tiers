package com.createtiers.mixin;

import com.createtiers.client.TierUpgradeItemTintPolicy;
import com.createtiers.foundation.item.TierUpgradeItemData;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Resolve only the channels introduced by our wrapper without replacing addon providers. */
@Mixin(ItemColors.class)
public abstract class ItemColorsTierMixin {

    @Inject(method = "getColor", at = @At("HEAD"), cancellable = true)
    private void createtiers$resolveTierChannel(ItemStack stack, int tintIndex,
            CallbackInfoReturnable<Integer> cir) {
        if (TierUpgradeItemTintPolicy.isTierTint(tintIndex)) {
            cir.setReturnValue(TierUpgradeItemTintPolicy.color(TierUpgradeItemData.getTier(stack), tintIndex));
        }
    }
}
