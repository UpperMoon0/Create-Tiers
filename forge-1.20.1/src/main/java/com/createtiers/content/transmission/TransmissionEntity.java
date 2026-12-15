package com.createtiers.content.transmission;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class TransmissionEntity extends TransmissionDrive {
    public TransmissionEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        writeDrive(tag, clientPacket);
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        readDrive(tag, clientPacket);
    }
}
