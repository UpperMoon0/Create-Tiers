package com.createtiers.mixin;

import com.createtiers.content.transmission.TransmissionDrive;
import com.createtiers.api.TierNetworkMemberAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.createtiers.api.TierNetworkPersistenceAccess;
import com.createtiers.foundation.utility.TierNetworkData;
import com.createtiers.foundation.utility.TierNetworkLookup;
import com.createtiers.foundation.utility.TierNetworkSnapshot;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mixin(value = KineticNetwork.class, remap = false)
public abstract class KineticNetworkMixin implements TierNetworkPersistenceAccess {
    @Shadow public Long id;
    @Shadow public Map<KineticBlockEntity, Float> sources;
    @Shadow public Map<KineticBlockEntity, Float> members;
    @Shadow private float unloadedCapacity;
    @Shadow private float unloadedStress;
    @Shadow private int unloadedMembers;
    @Shadow public abstract float getActualCapacityOf(KineticBlockEntity be);
    @Shadow public abstract float getActualStressOf(KineticBlockEntity be);
    @Shadow public abstract int getSize();

    @Unique private final Map<Integer, Integer> createtiers$unloadedLimits = new HashMap<>();
    @Unique private final Map<BlockPos, TierNetworkSnapshot.Member> createtiers$suspended = new HashMap<>();
    // Native networks discard departed entities on the next calculation.
    // Retain only their positions and demand until the first tier is added.
    @Unique private final Map<BlockPos, Float> createtiers$preTier = new HashMap<>();
    @Unique private TierNetworkSnapshot createtiers$snapshot;
    @Unique private TierNetworkSnapshot createtiers$offline;
    @Unique private boolean createtiers$borrowed;
    @Unique private UUID createtiers$generation = UUID.randomUUID();
    @Unique private boolean createtiers$snapshotDirty = true;

    // Native Create checks membership with Level.getBlockEntity, which can
    // acquire a full chunk ticket. During save/unload this resurrects pending
    // chunks and can trap native shutdown in ChunkMap.scheduleUnload.
    @WrapOperation(method = {"calculateCapacity", "calculateStress"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;",
            remap = true))
    private BlockEntity createtiers$checkTrackedMember(Level level, BlockPos pos, Operation<BlockEntity> original,
            @Local KineticBlockEntity member) {
        if (level instanceof ServerLevel server)
            return TierNetworkLookup.trackedEntity(server, member);
        return original.call(level, pos);
    }

    @Inject(method = "calculateCapacity", at = @At("RETURN"), cancellable = true)
    private void createtiers$enforceTierLimits(CallbackInfoReturnable<Float> cir) {
        createtiers$refreshSnapshot(cir.getReturnValue(), true);
        if (createtiers$snapshot != null) cir.setReturnValue(createtiers$snapshot.effectiveCapacity());
    }

    // updateStressFor can run without a capacity recalculation.
    @Inject(method = "calculateStress", at = @At("RETURN"))
    private void createtiers$trackStress(CallbackInfoReturnable<Float> cir) {
        if (createtiers$snapshot != null && id != null && !members.isEmpty()
                && members.keySet().iterator().next().getLevel() instanceof ServerLevel level)
            TierNetworkData.get(level).recordStress(id, createtiers$generation, cir.getReturnValue());
    }

    @Unique
    private void createtiers$refreshSnapshot(float raw, boolean notifyPersistence) {
        float liveStress = 0;
        Map<Integer, Integer> limits = new HashMap<>(createtiers$unloadedLimits);
        for (KineticBlockEntity be : members.keySet()) {
            if (be.isRemoved()) continue;
            liveStress += getActualStressOf(be);
            TierNetworkSnapshot.addLimit(limits, TierNetworkSnapshot.limitOf(be));
        }
        if (!limits.isEmpty() && !createtiers$preTier.isEmpty()) {
            // A capacity calculation need not have been preceded by the
            // native stress pass which prunes unloaded member references.
            members.keySet().removeIf(be -> be.isRemoved() && createtiers$preTier.containsKey(be.getBlockPos()));
            unloadedMembers += createtiers$preTier.size();
            for (float demand : createtiers$preTier.values())
                unloadedStress = TierNetworkSnapshot.nonNegative(unloadedStress + demand);
            createtiers$preTier.clear();
        }
        TierNetworkSnapshot previous = createtiers$snapshot;
        // Compare actual generation, including speed changes and changes hidden
        // by the same SU cap. A suspended source transfers its contribution
        // without changing this total. Never rotate merely for a no-op update.
        raw = TierNetworkSnapshot.nonNegative(raw);
        if (previous != null && previous.generation().equals(createtiers$generation)
                && (previous.rawCapacity() != raw || previous.size() != getSize()
                    || !previous.limits().equals(limits)))
            createtiers$generation = UUID.randomUUID();
        createtiers$snapshotDirty = false;
        createtiers$snapshot = limits.isEmpty() ? null : new TierNetworkSnapshot(createtiers$generation,
                raw, getSize(), limits);
        // Borrowed power is valid only while the input is loaded and paying for it.
        // Save one conservative snapshot shared by all members, even if a consumer saves first.
        createtiers$offline = createtiers$snapshot;
        // Preserve provenance if the output suspends before a consumer saves.
        if (!sources.isEmpty()) createtiers$borrowed = false;
        if (createtiers$snapshot != null) {
            for (var source : sources.keySet()) {
                if (source instanceof TransmissionDrive) {
                    createtiers$borrowed = true;
                    // A transmission owns an isolated output. Never seed a mixed source either.
                    createtiers$offline = new TierNetworkSnapshot(createtiers$generation, 0, getSize(), limits);
                    break;
                }
            }
        }
        if ((previous != null || createtiers$snapshot != null)
                && id != null && !members.isEmpty()
                && members.keySet().iterator().next().getLevel() instanceof ServerLevel level) {
            TierNetworkData data = TierNetworkData.get(level);
            if (createtiers$snapshot != null) data.record(id, createtiers$offline, liveStress + unloadedStress);
            else if (previous != null) data.invalidate(id);
        }
        // No comparator notification or chunk request from this metadata-only
        // update. Serialization itself must not dirty other chunks.
        if (notifyPersistence && !java.util.Objects.equals(previous, createtiers$snapshot)) {
            for (KineticBlockEntity be : members.keySet())
                TierNetworkLookup.markSnapshotDirty(be);
        }
    }

    @Unique
    private void createtiers$refreshForSave() {
        if (!createtiers$snapshotDirty) return;
        float raw = unloadedCapacity;
        for (KineticBlockEntity source : sources.keySet()) {
            if (!source.isRemoved()) raw += getActualCapacityOf(source);
        }
        createtiers$refreshSnapshot(raw, false);
    }

    @Override
    public float createtiers$tierLimit() {
        createtiers$refreshForSave();
        return createtiers$snapshot == null ? Float.MAX_VALUE : createtiers$snapshot.tierLimit();
    }

    @Override
    public void createtiers$seed(TierNetworkSnapshot snapshot) {
        createtiers$generation = snapshot.generation();
        createtiers$unloadedLimits.clear();
        createtiers$unloadedLimits.putAll(snapshot.limits());
        createtiers$suspended.clear();
        createtiers$snapshot = snapshot;
        createtiers$snapshotDirty = true;
    }

    @Unique
    private void createtiers$revokeOfflinePower(KineticBlockEntity be) {
        if (id != null && be.getLevel() instanceof ServerLevel level)
            TierNetworkData.get(level).invalidate(id);
        // A topology edit revokes power, but proves no remote load or cap
        // disappeared. Retain those debits and in-memory position receipts.
        unloadedCapacity = 0;
        createtiers$generation = UUID.randomUUID();
        createtiers$snapshotDirty = true;
    }

    @Unique
    private boolean createtiers$isManaged() {
        return createtiers$snapshot != null || !createtiers$unloadedLimits.isEmpty();
    }

    @Inject(method = "add", at = @At("HEAD"))
    private void createtiers$topologyAddition(KineticBlockEntity be, CallbackInfo ci) {
        if (members.containsKey(be)) return;
        createtiers$preTier.remove(be.getBlockPos());
        if (id != null && be.isSource() && be.getLevel() instanceof ServerLevel level)
            TierNetworkData.get(level).newSource(id);
        // A true topology edit invalidates an old unloaded-membership seed.
        // Never credit a disconnected generator from an unverified old topology.
        if (createtiers$isManaged()) createtiers$revokeOfflinePower(be);
        createtiers$snapshotDirty = true;
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void createtiers$topologyRemoval(KineticBlockEntity be, CallbackInfo ci) {
        if (!members.containsKey(be)) return;
        if (id != null && id == be.getBlockPos().asLong() && be.getLevel() instanceof ServerLevel level) {
            var authority = TierNetworkData.get(level);
            if (createtiers$isManaged() || authority.revoked(id) || authority.sourceEpoch(id) != null)
                authority.retireSource(id);
        }
        if (createtiers$isManaged()) createtiers$revokeOfflinePower(be);
        createtiers$snapshotDirty = true;
    }

    @Inject(method = "updateCapacityFor", at = @At("HEAD"))
    private void createtiers$sourceChanged(KineticBlockEntity be, float capacity, CallbackInfo ci) {
        createtiers$snapshotDirty = true;
    }

    // addSilently subtracts lastStressApplied * |speed| from the unloaded debit.
    // Use the original RPM only for that subtraction, never for propagation or rendering.
    @WrapOperation(method = "addSilently", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/base/KineticBlockEntity;getTheoreticalSpeed()F"))
    private float createtiers$receiptSpeed(KineticBlockEntity be, Operation<Float> original) {
        if (be instanceof TierNetworkMemberAccess member) {
            var saved = member.createtiers$storedNetwork();
            if (saved != null && saved.borrowed() && id != null && id == saved.networkId()) {
                createtiers$borrowed = true;
                return saved.savedRPM();
            }
        }
        return original.call(be);
    }

    @Override
    public void createtiers$restoreMember(KineticBlockEntity be, Runnable nativeRestore) {
        if (members.containsKey(be)) {
            nativeRestore.run();
            return;
        }
        createtiers$preTier.remove(be.getBlockPos());
        int before = unloadedMembers;
        float rawBefore = unloadedCapacity;
        float stressBefore = unloadedStress;
        boolean managed = createtiers$isManaged();
        TierNetworkSnapshot.Member old = createtiers$suspended.remove(be.getBlockPos());
        if (old == null && be instanceof TierNetworkMemberAccess persisted) {
            TierNetworkSnapshot.Stored stored = persisted.createtiers$storedNetwork();
            // The dimension generation authorizes aggregate power at seed time.
            // Same-network member receipts still retire their own debits after
            // edits or capacity changes. They can only subtract offline power.
            if (stored != null && id != null && id.longValue() == stored.networkId())
                old = stored.member();
            else if (id != null && persisted.createtiers$hasNativeReceipt(id)) {
                // A pre-tier save can retire its native count and stress, but
                // has no receipt for removing a limit or crediting generation.
                old = new TierNetworkSnapshot.Member(0, TierNetworkSnapshot.UNTIERED);
                if (be.isSource()) rawBefore = 0;
            }
        }
        nativeRestore.run();
        if (managed && before > 0) {
            if (old == null) {
                // Undo native deductions that would release unknown debits.
                unloadedMembers = before;
                unloadedStress = stressBefore;
                createtiers$revokeOfflinePower(be);
            } else {
                unloadedCapacity = Math.max(0f, rawBefore - old.rawCapacity());
                TierNetworkSnapshot.removeLimit(createtiers$unloadedLimits, old.limit());
                // A count from an older save may omit pre-tier members.
                // Only the matching limiter receipt can retire a restriction.
                if (unloadedMembers == 0) {
                    unloadedCapacity = 0;
                    if (createtiers$unloadedLimits.isEmpty()) unloadedStress = 0;
                    else unloadedMembers = createtiers$unloadedLimits.values().stream()
                            .mapToInt(Integer::intValue).sum();
                }
            }
        }
        createtiers$snapshotDirty = true;
        if (managed || TierNetworkSnapshot.limitOf(be) >= 0) be.networkDirty = true;
    }

    @Unique
    private TierNetworkSnapshot.Member createtiers$contribution(KineticBlockEntity be) {
        float capacity = !(be instanceof TransmissionDrive) && sources.containsKey(be) ? getActualCapacityOf(be) : 0;
        return new TierNetworkSnapshot.Member(TierNetworkSnapshot.nonNegative(capacity),
                TierNetworkSnapshot.limitOf(be));
    }

    @Override
    public TierNetworkSnapshot.Stored createtiers$snapshotFor(KineticBlockEntity be) {
        if (id == null || !members.containsKey(be)) return null;
        createtiers$refreshForSave();
        if (createtiers$snapshot == null) return null;
        return new TierNetworkSnapshot.Stored(id, createtiers$offline, createtiers$contribution(be), createtiers$borrowed);
    }

    @Override
    public void createtiers$suspend(KineticBlockEntity be) {
        TierNetworkSnapshot.Stored stored = createtiers$snapshotFor(be);
        if (stored == null) {
            if (members.containsKey(be))
                createtiers$preTier.put(be.getBlockPos().immutable(), getActualStressOf(be));
            return;
        }
        TierNetworkSnapshot.Member member = stored.member();
        float stress = getActualStressOf(be);
        members.remove(be);
        sources.remove(be);
        unloadedCapacity = TierNetworkSnapshot.nonNegative(unloadedCapacity + member.rawCapacity());
        unloadedStress = TierNetworkSnapshot.nonNegative(unloadedStress + stress);
        unloadedMembers++;
        TierNetworkSnapshot.addLimit(createtiers$unloadedLimits, member.limit());
        createtiers$suspended.put(be.getBlockPos().immutable(), member);
        // This is a transfer from live to unloaded accounting, not a topology
        // change. All aggregate totals are invariant; reuse the snapshot rather
        // than rescanning the entire network for every member being unloaded.
        ((TierNetworkMemberAccess) be).createtiers$recordSuspension(stored);
        // With no live members, every departing BE already has the persisted
        // seed. Do not keep dormant networks or their position indexes forever.
        if (members.isEmpty()) {
            TierNetworkLookup.retireIfEmpty(be, (KineticNetwork) (Object) this);
            createtiers$suspended.clear();
        }
    }
}
