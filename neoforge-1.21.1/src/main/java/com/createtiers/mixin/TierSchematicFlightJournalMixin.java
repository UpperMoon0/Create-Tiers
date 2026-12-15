package com.createtiers.mixin;

import com.createtiers.api.TierSchematicFlightAccess;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.UUID;

@Mixin(value = LaunchedItem.class, remap = false)
public abstract class TierSchematicFlightJournalMixin implements TierSchematicFlightAccess {
    @Unique private UUID createtiers$transaction;
    @Unique private BlockPos createtiers$origin;
    @Unique private String createtiers$legacyFingerprint;

    @Override public UUID createtiers$flightTransaction() { return createtiers$transaction; }
    @Override public BlockPos createtiers$flightOrigin() { return createtiers$origin; }
    @Override public String createtiers$legacyFingerprint() { return createtiers$legacyFingerprint; }
    @Override public void createtiers$setFlightTransaction(UUID id, BlockPos origin) {
        createtiers$transaction = id;
        createtiers$origin = origin.immutable();
    }

    @Inject(method = "serializeNBT", at = @At("RETURN"))
    private void createtiers$serialize(net.minecraft.core.HolderLookup.Provider registries, CallbackInfoReturnable<CompoundTag> cir) {
        if (createtiers$legacyFingerprint != null)
            cir.getReturnValue().putString("CreateTiersLegacyFingerprint", createtiers$legacyFingerprint);
        if (createtiers$transaction == null || createtiers$origin == null) return;
        cir.getReturnValue().putUUID("CreateTiersTransaction", createtiers$transaction);
        cir.getReturnValue().putLong("CreateTiersFlightOrigin", createtiers$origin.asLong());
    }

    @Inject(method = "readNBT", at = @At("RETURN"))
    private void createtiers$read(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries, HolderGetter<Block> blocks, CallbackInfo ci) {
        createtiers$transaction = null;
        createtiers$origin = null;
        createtiers$legacyFingerprint = tag.contains("CreateTiersLegacyFingerprint", net.minecraft.nbt.Tag.TAG_STRING)
                ? tag.getString("CreateTiersLegacyFingerprint") : null;
        if (tag.hasUUID("CreateTiersTransaction") && tag.contains("CreateTiersFlightOrigin")) {
            createtiers$setFlightTransaction(tag.getUUID("CreateTiersTransaction"),
                    BlockPos.of(tag.getLong("CreateTiersFlightOrigin")));
        } else if (createtiers$legacyFingerprint == null) {
            createtiers$legacyFingerprint = com.createtiers.foundation.utility.TierSchematicIdentity.fingerprint(tag);
        }
    }
}
