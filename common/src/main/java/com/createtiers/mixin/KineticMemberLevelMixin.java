package com.createtiers.mixin;

import com.createtiers.api.TierNetworkMemberAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class KineticMemberLevelMixin {
    // Block entities in border chunks can supply rotation before they first
    // tick. Reject retired connections as soon as a saved member has a level.
    @Inject(method = "setLevel", at = @At("RETURN"))
    private void createtiers$validateKineticSource(Level level, CallbackInfo ci) {
        if (this instanceof TierNetworkMemberAccess member) member.createtiers$validateSavedSource();
    }
}
