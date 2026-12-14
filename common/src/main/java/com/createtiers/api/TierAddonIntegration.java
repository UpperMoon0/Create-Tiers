package com.createtiers.api;

import com.createtiers.foundation.utility.AttachedTierAuthorization;
import com.createtiers.foundation.utility.AttachedTierTransfer;
import com.createtiers.foundation.utility.ReplacementSourcePolicy;
import com.createtiers.foundation.utility.TierPlacementTransfer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/** Server-side hooks for addon-owned placement and same-position transformations. */
public final class TierAddonIntegration {
    private TierAddonIntegration() {}

    /**
     * Execute an addon-owned replacement on the server thread, preserving the
     * previously authorized tier only for a declared legal destination.
     * The addon still owns block changes and ordinary loot/item accounting.
     */
    public static void transform(ServerLevel level, BlockPos pos, Runnable mutation) {
        Objects.requireNonNull(level);
        Objects.requireNonNull(pos);
        Objects.requireNonNull(mutation);
        if (!level.getServer().isSameThread())
            throw new IllegalStateException("Addon kinetic transformation must run on the server thread");
        var before = level.getBlockEntity(pos);
        if (!(before instanceof KineticBlockEntity kinetic)
                || !(before instanceof IAttachedTierBlockEntity attached)
                || attached.getAttachedTier() == null
                || !AttachedTierAuthorization.canCarry(kinetic, attached.getAttachedTier())) {
            mutation.run();
            return;
        }
        Tier tier = attached.getAttachedTier();
        ResourceLocation sourceId = before instanceof IReplacementSourceBlockEntity provenance
                ? provenance.getCreateTiersReplacementSourceBlockId() : null;
        if (sourceId == null) sourceId = BuiltInRegistries.BLOCK.getKey(before.getBlockState().getBlock());
        mutation.run();
        var after = level.getBlockEntity(pos);
        if (!(after instanceof KineticBlockEntity) || sourceId == null) return;
        ResourceLocation destination = BuiltInRegistries.BLOCK.getKey(after.getBlockState().getBlock());
        if (sourceId.equals(destination) || ReplacementSourcePolicy.isLegal(after.getBlockState(), sourceId))
            AttachedTierTransfer.restore(level, pos, tier, sourceId);
    }

    /** After a custom placement, replay only the explicitly authorized source stack's tier. */
    public static void placed(ServerLevel level, BlockPos pos, ItemStack source) {
        if (!level.getServer().isSameThread())
            throw new IllegalStateException("Addon kinetic placement must run on the server thread");
        TierPlacementTransfer.apply(level, pos, source);
    }
}
