package com.createtiers.mixin;

import com.createtiers.api.TierNetworkPersistenceAccess;
import com.createtiers.foundation.utility.TierNetworkLookup;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SmartBlockEntity.class, remap = false)
public abstract class SmartBlockEntityTierNetworkMixin {
    @Inject(method = "onChunkUnloaded", at = @At("HEAD"))
    private void createtiers$suspendTierNetwork(CallbackInfo ci) {
        if (!((Object) this instanceof KineticBlockEntity kinetic)) return;
        if (kinetic instanceof com.createtiers.content.transmission.TransmissionDrive drive)
            drive.suspendTransfer();
        KineticNetwork network = TierNetworkLookup.find(kinetic);
        if (network != null) ((TierNetworkPersistenceAccess) network).createtiers$suspend(kinetic);
    }
}
