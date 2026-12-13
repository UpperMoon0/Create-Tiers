package com.createtiers.foundation.utility;

import com.createtiers.api.TierStagedBeltAccess;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;
import java.util.UUID;

/** Journaled belt placement; only a newly constructed, leased BE can be rolled back. */
public final class TierSchematicWrite {
    private TierSchematicWrite() {}

    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_MOVE_BY_PISTON;
    private static final String OWNER = "PlacementOwner";
    private static final String STATE = "StagedState";
    private static final ThreadLocal<Capture> CAPTURE = new ThreadLocal<>();

    private static final class Capture {
        final BlockPos pos;
        final BlockState state;
        final UUID owner = UUID.randomUUID();
        BeltBlockEntity created;

        Capture(BlockPos pos, BlockState state) {
            this.pos = pos.immutable();
            this.state = state;
        }
    }

    /** Called by the actual BeltBlockEntity constructor, once per staged write. */
    public static UUID claim(BeltBlockEntity entity, BlockPos pos, BlockState state) {
        Capture capture = CAPTURE.get();
        if (capture == null || capture.created != null
                || !capture.pos.equals(pos) || capture.state != state) return null;
        capture.created = entity;
        return capture.owner;
    }

    public static boolean place(Level world, BlockPos pos, BlockState state, CompoundTag entry, Runnable dirty) {
        if (world.isClientSide || !AllBlocks.BELT.has(state) || world.getBlockState(pos).hasBlockEntity()) return false;
        BlockState original = world.getBlockState(pos);
        Capture previous = CAPTURE.get(), capture = new Capture(pos, state);
        entry.putBoolean("Written", true);
        entry.putUUID(OWNER, capture.owner);
        entry.put(STATE, NbtUtils.writeBlockState(state));
        // A fresh native belt BE initially represents an ordinary shaft.
        // Record the intended initial identity, not an arbitrary replacement.
        entry.put("StagedPulley", TierSchematicRecovery.save(world, AllBlocks.SHAFT.asStack()));
        dirty.run();
        boolean changed;
        CAPTURE.set(capture);
        try {
            changed = world.setBlock(pos, state, FLAGS);
        } finally {
            if (previous == null) CAPTURE.remove(); else CAPTURE.set(previous);
        }
        // A rejected no-op with no newly constructed belt cannot have exposed
        // paid materials. Every other ambiguous outcome retains the journal.
        if (!changed && capture.created == null && world.getBlockState(pos) == original
                && !world.getBlockState(pos).hasBlockEntity()) {
            entry.remove("Written");
            entry.remove(OWNER);
            entry.remove(STATE);
            entry.remove("StagedPulley");
            dirty.run();
            return false;
        }
        return changed && capture.created != null && world.getBlockEntity(pos) == capture.created
                && unchanged(world, pos, entry);
    }

    public static boolean owns(Level world, BlockPos pos, CompoundTag entry) {
        return entry.hasUUID(OWNER) && AllBlocks.BELT.has(world.getBlockState(pos))
                && world.getBlockEntity(pos) instanceof TierStagedBeltAccess owned
                && Objects.equals(entry.getUUID(OWNER), owned.createtiers$placementOwner())
                && NbtUtils.writeBlockState(world.getBlockState(pos)).equals(entry.getCompound(STATE));
    }

    /** Update the journal only after the paid identity was independently verified. */
    static void recordIdentity(Level world, BlockPos pos, CompoundTag entry) {
        if (owns(world, pos, entry))
            entry.put("StagedPulley", TierSchematicRecovery.save(world,
                    BeltPulleySourcePolicy.sourceStack(world.getBlockEntity(pos))));
    }

    static boolean unchanged(Level world, BlockPos pos, CompoundTag entry) {
        return owns(world, pos, entry) && (!entry.contains("StagedPulley")
                || net.minecraft.world.item.ItemStack.matches(
                        TierSchematicRecovery.read(world, entry.getCompound("StagedPulley")),
                        BeltPulleySourcePolicy.sourceStack(world.getBlockEntity(pos))));
    }

    static void release(Level world, BlockPos pos, CompoundTag entry) {
        if (entry.hasUUID(OWNER) && world.getBlockEntity(pos) instanceof TierStagedBeltAccess owned)
            owned.createtiers$clearPlacementOwner(entry.getUUID(OWNER));
    }
}
