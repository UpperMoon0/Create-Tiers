package com.createtiers.mixin;

import com.createtiers.api.TierStagedBeltAccess;
import com.createtiers.foundation.utility.TierSchematicWrite;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(value = BeltBlockEntity.class, remap = false)
public abstract class TierStagedBeltMixin implements TierStagedBeltAccess {
    @Unique private static final String CREATETIERS$PLACEMENT_OWNER = "CreateTiersPlacementOwner";
    @Unique private static final String CREATETIERS$PLACEMENT_POS = "CreateTiersPlacementPos";
    @Unique private UUID createtiers$owner;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void createtiers$claimPlacement(BlockEntityType<?> type, BlockPos pos, BlockState state, CallbackInfo ci) {
        createtiers$owner = TierSchematicWrite.claim((BeltBlockEntity) (Object) this, pos, state);
    }

    /**
     * A staged belt is not a live kinetic chain yet. In particular Create's
     * ordinary tick initializes length-zero belts and destroys incomplete
     * chains with drops. The cannon explicitly initializes the verified whole
     * chain before releasing these leases; that direct static call is unchanged.
     */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void createtiers$suspendStagedBeltTick(CallbackInfo ci) {
        if (createtiers$owner != null) ci.cancel();
    }

    @Override
    public UUID createtiers$placementOwner() { return createtiers$owner; }

    @Override
    public void createtiers$clearPlacementOwner(UUID owner) {
        if (owner.equals(createtiers$owner)) {
            createtiers$owner = null;
            ((BeltBlockEntity) (Object) this).setChanged();
        }
    }

    // Full world save only. Never copy a placement lease through Create's
    // writeSafe schematic data or a client update packet.
    @Inject(method = "write", at = @At("RETURN"))
    private void createtiers$savePlacement(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket && createtiers$owner != null) {
            tag.putUUID(CREATETIERS$PLACEMENT_OWNER, createtiers$owner);
            tag.putLong(CREATETIERS$PLACEMENT_POS, ((BeltBlockEntity) (Object) this).getBlockPos().asLong());
        }
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void createtiers$loadPlacement(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket)
            createtiers$owner = tag.hasUUID(CREATETIERS$PLACEMENT_OWNER)
                    && tag.contains(CREATETIERS$PLACEMENT_POS)
                    && tag.getLong(CREATETIERS$PLACEMENT_POS) == ((BeltBlockEntity) (Object) this).getBlockPos().asLong()
                    ? tag.getUUID(CREATETIERS$PLACEMENT_OWNER) : null;
    }
}
