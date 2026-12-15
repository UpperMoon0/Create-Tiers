package com.createtiers.mixin;

import com.createtiers.api.TierNetworkMemberAccess;
import com.createtiers.api.TierNetworkPersistenceAccess;
import com.createtiers.foundation.utility.TierNetworkData;
import com.createtiers.foundation.utility.TierNetworkLookup;
import com.createtiers.foundation.utility.TierNetworkSnapshot;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = KineticBlockEntity.class, remap = false)
public abstract class KineticNetworkMemberMixin implements TierNetworkMemberAccess {
    @Unique private TierNetworkSnapshot.Stored createtiers$fromDisk;
    @Unique private TierNetworkSnapshot.Stored createtiers$onSuspend;

    @Override
    public TierNetworkSnapshot.Stored createtiers$storedNetwork() { return createtiers$fromDisk; }

    @Override
    public void createtiers$recordSuspension(TierNetworkSnapshot.Stored stored) { createtiers$onSuspend = stored; }

    @Inject(method = "read", at = @At("RETURN"))
    private void createtiers$readRawNetwork(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) return;
        KineticBlockEntity self = (KineticBlockEntity) (Object) this;
        createtiers$onSuspend = null;
        createtiers$fromDisk = self.hasNetwork() ? TierNetworkSnapshot.read(tag) : null;
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void createtiers$writeRawNetwork(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) return;
        KineticBlockEntity self = (KineticBlockEntity) (Object) this;
        if (createtiers$onSuspend != null) {
            TierNetworkSnapshot.write(tag, createtiers$onSuspend);
            return;
        }
        KineticNetwork network = TierNetworkLookup.find(self);
        if (network != null)
            TierNetworkSnapshot.write(tag, ((TierNetworkPersistenceAccess) network).createtiers$snapshotFor(self));
    }

    @WrapOperation(method = "initialize", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/KineticNetwork;initFromTE(FFI)V"))
    private void createtiers$restoreRawCapacity(KineticNetwork network, float capacity, float stress,
            int size, Operation<Void> nativeInit) {
        TierNetworkSnapshot.Stored stored = createtiers$fromDisk;
        if (stored != null && network.id != null && network.id.longValue() == stored.networkId()) {
            var self = (KineticBlockEntity) (Object) this;
            if (self.getLevel() instanceof net.minecraft.server.level.ServerLevel server
                    && !TierNetworkData.get(server).matches(stored.networkId(), stored.snapshot().generation())) {
                // Neither raw nor Create's capped capacity is safe. Keep restrictions
                // but never publish the rejected generation again.
                var conservative = new TierNetworkSnapshot(java.util.UUID.randomUUID(), 0,
                        stored.snapshot().size(), stored.snapshot().limits());
                stored = new TierNetworkSnapshot.Stored(stored.networkId(), conservative, stored.member());
                createtiers$fromDisk = stored;
            }
            ((TierNetworkPersistenceAccess) network).createtiers$seed(stored.snapshot());
            nativeInit.call(network, stored.snapshot().rawCapacity(), stress, stored.snapshot().size());
        } else {
            // Legacy saves have only Create's effective capacity. Do not
            // invent missing raw generation; restore native behavior as members return.
            nativeInit.call(network, capacity, stress, size);
        }
    }

    @WrapOperation(method = "initialize", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/KineticNetwork;addSilently(Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;FF)V"))
    private void createtiers$restoreMember(KineticNetwork network, KineticBlockEntity member,
            float lastCapacity, float lastStress, Operation<Void> nativeAdd) {
        ((TierNetworkPersistenceAccess) network).createtiers$restoreMember(member,
                () -> nativeAdd.call(network, member, lastCapacity, lastStress));
        createtiers$fromDisk = null;
        createtiers$onSuspend = null;
    }
}
