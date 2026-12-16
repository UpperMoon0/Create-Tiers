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
    @Unique private Long createtiers$nativeReceipt;
    @Unique private java.util.UUID createtiers$sourceEpoch;
    @Unique private boolean createtiers$dormant;

    @Override
    public boolean createtiers$dormantTransmission() { return createtiers$dormant; }

    @Inject(method = "setSpeed", at = @At("HEAD"))
    private void createtiers$resumeRotation(float speed, CallbackInfo ci) {
        if (speed != 0) createtiers$dormant = false;
    }

    @Inject(method = "setNetwork", at = @At("RETURN"))
    private void createtiers$rememberSource(Long networkId, CallbackInfo ci) {
        if (networkId == null) createtiers$dormant = false;
        createtiers$sourceEpoch = TierNetworkLookup.sourceEpoch((KineticBlockEntity) (Object) this);
    }

    @Override
    public void createtiers$validateSavedSource() {
        TierNetworkLookup.validateSource((KineticBlockEntity) (Object) this, createtiers$sourceEpoch);
    }

    @Inject(method = "initialize", at = @At("HEAD"))
    private void createtiers$validateSource(CallbackInfo ci) {
        createtiers$validateSavedSource();
    }

    @Override
    public boolean createtiers$hasNativeReceipt(long networkId) {
        return createtiers$nativeReceipt != null && createtiers$nativeReceipt == networkId;
    }

    @Override
    public TierNetworkSnapshot.Stored createtiers$storedNetwork() { return createtiers$fromDisk; }

    @Override
    public void createtiers$recordSuspension(TierNetworkSnapshot.Stored stored) { createtiers$onSuspend = stored; }

    @Inject(method = "read", at = @At("RETURN"))
    private void createtiers$readRawNetwork(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) return;
        KineticBlockEntity self = (KineticBlockEntity) (Object) this;
        createtiers$onSuspend = null;
        createtiers$sourceEpoch = tag.hasUUID("CreateTiersSourceEpoch") ? tag.getUUID("CreateTiersSourceEpoch") : null;
        createtiers$validateSavedSource();
        createtiers$nativeReceipt = self.hasNetwork() && !tag.contains("CreateTiersNetwork") ? self.network : null;
        createtiers$fromDisk = self.hasNetwork() ? TierNetworkSnapshot.read(tag) : null;
        createtiers$dormant = createtiers$fromDisk != null && createtiers$fromDisk.borrowed();
        if (createtiers$dormant) TierNetworkSnapshot.suspendRotation(self);
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void createtiers$writeRawNetwork(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) return;
        KineticBlockEntity self = (KineticBlockEntity) (Object) this;
        if (self.hasNetwork() && createtiers$sourceEpoch != null)
            tag.putUUID("CreateTiersSourceEpoch", createtiers$sourceEpoch);
        if (createtiers$onSuspend != null) {
            TierNetworkSnapshot.write(tag, createtiers$onSuspend);
            return;
        }
        KineticNetwork network = TierNetworkLookup.find(self);
        var stored = network == null ? null : ((TierNetworkPersistenceAccess) network).createtiers$snapshotFor(self);
        // FULL border chunks can save without ever joining the live network.
        if (stored == null && createtiers$fromDisk != null && createtiers$fromDisk.borrowed())
            stored = createtiers$fromDisk;
        TierNetworkSnapshot.write(tag, stored);
    }

    @WrapOperation(method = "initialize", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/KineticNetwork;initFromTE(FFI)V"))
    private void createtiers$restoreRawCapacity(KineticNetwork network, float capacity, float stress,
            int size, Operation<Void> nativeInit) {
        TierNetworkSnapshot.Stored stored = createtiers$fromDisk;
        TierNetworkSnapshot seed = stored != null && network.id != null && network.id == stored.networkId()
                ? stored.snapshot() : null;
        var self = (KineticBlockEntity) (Object) this;
        if (network.id != null && self.getLevel() instanceof net.minecraft.server.level.ServerLevel server) {
            var authority = TierNetworkData.get(server);
            seed = authority.seed(network.id, seed);
            if (seed != null) stress = authority.stress(network.id, stress);
            else if (authority.revoked(network.id)) capacity = 0;
        }
        if (seed != null) {
            ((TierNetworkPersistenceAccess) network).createtiers$seed(seed);
            capacity = seed.rawCapacity();
            size = seed.size();
        }
        nativeInit.call(network, capacity, stress, size);
    }

    @WrapOperation(method = "initialize", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/KineticNetwork;addSilently(Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;FF)V"))
    private void createtiers$restoreMember(KineticNetwork network, KineticBlockEntity member,
            float lastCapacity, float lastStress, Operation<Void> nativeAdd) {
        ((TierNetworkPersistenceAccess) network).createtiers$restoreMember(member,
                () -> nativeAdd.call(network, member, lastCapacity, lastStress));
        createtiers$nativeReceipt = null;
        createtiers$fromDisk = null;
        createtiers$onSuspend = null;
    }
}
