package com.createtiers.foundation.utility;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.TierRegistry;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The only additional schematic data: authorized tier and validated replacement identity. */
public final class TierSchematicData {
    private TierSchematicData() {}

    public static void write(BlockEntity blockEntity, CompoundTag tag) {
        if (!(blockEntity instanceof KineticBlockEntity kinetic)) return;
        if (blockEntity instanceof IReplacementSourceBlockEntity source) {
            var id = source.getCreateTiersReplacementSourceBlockId();
            if (id != null) tag.putString("CreateTiersReplacementSourceBlock", id.toString());
        }
        if (blockEntity instanceof IAttachedTierBlockEntity attachable
                && attachable.getAttachedTier() != null
                && AttachedTierAuthorization.canCarry(kinetic, attachable.getAttachedTier())) {
            var id = TierRegistry.getId(attachable.getAttachedTier());
            if (id != null) tag.putString("CreateTiersTier", id.toString());
        }
    }
}
