package com.createtiers.mixin;

import com.createtiers.api.TierMaterialChecklistAccess;
import com.createtiers.foundation.utility.TierMaterialChecklist;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MaterialChecklist.class, remap = false)
public abstract class TierMaterialChecklistMixin implements TierMaterialChecklistAccess {
    @Unique private final TierMaterialChecklist createtiers$materials = new TierMaterialChecklist();

    @Override
    public TierMaterialChecklist createtiers$materials() {
        return createtiers$materials;
    }

    @Inject(method = "require", at = @At("HEAD"), cancellable = true)
    private void createtiers$recordRequirement(ItemRequirement requirement, CallbackInfo ci) {
        createtiers$materials.require(requirement);
        if (createtiers$materials.preparationUnsupported()) ci.cancel();
    }

    @Inject(method = "collect", at = @At("HEAD"), cancellable = true)
    private void createtiers$recordAvailable(ItemStack stack, CallbackInfo ci) {
        createtiers$materials.collect(stack);
        if (createtiers$materials.preparationUnsupported()) ci.cancel();
    }
}
