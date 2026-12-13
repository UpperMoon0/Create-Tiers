package com.createtiers.mixin;

import java.util.Collection;
import java.util.List;

import com.createtiers.foundation.utility.GeneratedPackOrder;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PackRepository.class)
public abstract class GeneratedPackOrderMixin {
    @Inject(method = "rebuildSelected", at = @At("RETURN"), cancellable = true)
    private void createTiers$generatedDefaultsBelowOverrides(Collection<String> selected,
            CallbackInfoReturnable<List<Pack>> result) {
        List<Pack> normalized = GeneratedPackOrder.normalize(result.getReturnValue(), Pack::getId);
        if (!normalized.equals(result.getReturnValue())) result.setReturnValue(normalized);
    }
}
