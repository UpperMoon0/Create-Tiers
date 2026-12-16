package com.createtiers.gametest;

import com.createtiers.CreateTiers;
import com.createtiers.content.transmission.TransmissionDrive;
import com.createtiers.foundation.utility.TierNetworkLookup;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Separate native JVM boots. A nonpersistent region ticket keeps the receiver ticking
 * and its western neighbor resident at FULL, without ticking its block entities. */
final class TransmissionRestart {
    private static final ChunkPos DRIVE = new ChunkPos(256, 256);
    private static final ChunkPos REMOTE = new ChunkPos(258, 256);

    private static void ticket(ServerLevel level, ChunkPos pos) {
        level.getChunkSource().addRegionTicket(TicketType.FORCED, pos, 2, pos);
    }

    private static BlockPos receiver(int lane) {
        return new BlockPos(4112 + (lane & 1), 80, 4097 + 2 * lane);
    }

    private static void place(ServerLevel level, BlockPos shaft, boolean reverse) {
        var facing = reverse ? Direction.WEST : Direction.EAST;
        var motor = shaft.west(3);
        level.setBlockAndUpdate(shaft, AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        level.setBlockAndUpdate(shaft.east(), level.getBlockState(shaft));
        for (int i = 1; i <= 2; i++) {
            String id = (i == 2) != reverse ? "transmission_input_mill_drive" : "transmission_cartridge_mill_reducer";
            level.setBlockAndUpdate(shaft.west(i), BuiltInRegistries.BLOCK.get(CreateTiers.asResource(id))
                    .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
        }
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        var source = (CreativeMotorBlockEntity) level.getBlockEntity(motor);
        source.generatedSpeed.setValue(reverse ? 32 : 64);
        source.updateGeneratedRotation();
    }

    private static boolean ready(ServerLevel level, BlockPos pos, boolean ticking) {
        var chunk = TierNetworkLookup.loadedChunk(level, pos);
        return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL)
                && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING) == ticking
                && (level.shouldTickBlocksAt(ChunkPos.asLong(pos)) && level.areEntitiesLoaded(ChunkPos.asLong(pos))) == ticking;
    }

    private int stable;
    private boolean stopped;
    boolean tick(ServerLevel level, String phase, int ticks) {
        boolean seed = phase.equals("transmission-seed");
        if (ticks == 1) {
            ticket(level, REMOTE);
            if (seed) ticket(level, DRIVE);
        }
        boolean running = seed || stopped;
        if (!ready(level, receiver(0), true) || !ready(level, receiver(0).west(), running)) {
            stable = 0;
            return false;
        }
        stable++;
        for (int i = 0; i < 8; i++) {
            var shaft = receiver(i);
            boolean reverse = (i & 2) != 0;
            boolean loaded = i >= 4;
            if (seed && stable == 1) place(level, shaft, reverse);
            var load = (KineticBlockEntity) level.getBlockEntity(shaft);
            var tail = (KineticBlockEntity) level.getBlockEntity(shaft.east());
            var output = (TransmissionDrive) level.getBlockEntity(shaft.west());
            var input = (TransmissionDrive) level.getBlockEntity(shaft.west(2));
            if (load == null || tail == null || input == null || output == null)
                throw new AssertionError("Missing rig " + i + " at tick " + ticks + " input=" + input
                        + " output=" + output + " shaft=" + load + " tail=" + tail);
            if (running && stable == 25 && loaded) load.getOrCreateNetwork().updateStressFor(load, 4);
            if (stable == 1 || stable == 40) {
                System.out.println("CT_RESTART lane=" + i + " running=" + running + " stable=" + stable
                        + " shaft=" + shaft + " speed=" + load.getSpeed() + " theoretical=" + load.getTheoreticalSpeed()
                        + " generated=" + output.getGeneratedSpeed() + " draw=" + input.drawSU());
            }
            var destination = TierNetworkLookup.find(load);
            if (!running && (load.getSpeed() != 0 || load.getTheoreticalSpeed() != 0 || tail.getTheoreticalSpeed() != 0
                    || output.getGeneratedSpeed() != 0 || input.drawSU() != 0
                    || (destination != null && destination.calculateCapacity() != 0)))
                throw new AssertionError("Saved transfer resumed outside simulation at " + shaft + " tick " + stable);
            int expected = loaded ? (reverse ? 320 : 160) : 0;
            var source = TierNetworkLookup.find(input);
            if (running && stable == 40 && (Math.abs(load.getSpeed()) != (reverse ? 64 : 32)
                    || tail.getSpeed() != load.getSpeed() || input.drawSU() != expected
                    || source == null || source.calculateStress() != expected))
                throw new AssertionError("Incorrect running transfer at " + shaft);
        }
        if (stable < 40) return false;
        if (phase.equals("transmission-resave")) {
            // Save the FULL chunk again before its dormant members have initialized.
            level.getBlockEntity(receiver(0).west()).setChanged();
            return true;
        }
        if (!running) {
            stopped = true;
            stable = 0;
            ticket(level, DRIVE);
            return false;
        }
        return true;
    }
}
