package com.createtiers.foundation.utility;

import com.createtiers.mixin.TorquePropagatorNetworkAccessor;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Never instantiate a network or load a chunk just to save/unload a member. */
public final class TierNetworkLookup {
    private TierNetworkLookup() {}

    public static KineticNetwork find(KineticBlockEntity be) {
        if (be.getLevel() == null || be.getLevel().isClientSide || !be.hasNetwork()) return null;
        Map<Long, KineticNetwork> networks = TorquePropagatorNetworkAccessor.createtiers$networks().get(be.getLevel());
        return networks == null ? null : networks.get(be.network);
    }

    public static java.util.UUID sourceEpoch(KineticBlockEntity member) {
        if (!member.hasNetwork() || !(member.getLevel() instanceof ServerLevel server)) return null;
        return TierNetworkData.get(server).sourceEpoch(member.network);
    }

    public static void validateSource(KineticBlockEntity member, java.util.UUID savedEpoch) {
        if (!(member.getLevel() instanceof ServerLevel server) || !server.getServer().isSameThread()) return;
        var current = sourceEpoch(member);
        if (current == null || current.equals(savedEpoch)) return;
        // addSilently would restore speed and a link to a different motor
        // at the same position. Let Create discover real neighbors instead.
        long currentId = member.network;
        member.clearKineticInformation();
        // Avoid pulling saved speed from a neighbor still waiting for its
        // own load callback. A replacement source propagates through add.
        member.updateSpeed = !TierNetworkData.get(server).revoked(currentId);
    }

    public static LevelChunk loadedChunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /**
     * Persistence/accounting must not request a chunk ticket. During native
     * unload, the chunk can cease to be visible before its block entities
     * receive onChunkUnloaded. Keep the live reference until that callback;
     * a removed or actually replaced entity never receives capacity credit.
     */
    public static BlockEntity trackedEntity(ServerLevel level, KineticBlockEntity member) {
        if (member.isRemoved() || member.getLevel() != level) return null;
        LevelChunk chunk = loadedChunk(level, member.getBlockPos());
        return chunk == null || !chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)
                ? member : chunk.getBlockEntities().get(member.getBlockPos());
    }

    /** Only persistence metadata changed, not a comparator-visible value. */
    public static void markSnapshotDirty(KineticBlockEntity member) {
        if (member.isRemoved() || !(member.getLevel() instanceof ServerLevel level)) return;
        LevelChunk chunk = loadedChunk(level, member.getBlockPos());
        if (chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)) chunk.setUnsaved(true);
    }

    public static void retireIfEmpty(KineticBlockEntity be, KineticNetwork network) {
        if (!network.members.isEmpty()) return;
        Map<Long, KineticNetwork> networks = TorquePropagatorNetworkAccessor.createtiers$networks().get(be.getLevel());
        if (networks != null) networks.remove(network.id, network);
    }
}
