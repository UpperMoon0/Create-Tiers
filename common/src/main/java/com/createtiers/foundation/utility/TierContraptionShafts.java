package com.createtiers.foundation.utility;

import com.createtiers.content.kinetics.TieredPoweredShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.simibubi.create.content.kinetics.steamEngine.PoweredShaftBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class TierContraptionShafts {
    private TierContraptionShafts() {}

    public static BlockState normalize(BlockState state) {
        if (!(state.getBlock() instanceof TieredPoweredShaftBlock powered)) return state;
        BlockState shaft = powered.getTieredShaftState();
        if (shaft == null) throw new IllegalStateException("No ordinary shaft registered for " + state);
        return shaft.setValue(PoweredShaftBlock.AXIS, state.getValue(PoweredShaftBlock.AXIS))
                .setValue(PoweredShaftBlock.WATERLOGGED, state.getValue(PoweredShaftBlock.WATERLOGGED));
    }

    public static boolean matchesRemoval(BlockState live, BlockState captured) {
        return live.getBlock() instanceof TieredPoweredShaftBlock powered
                && captured.getBlock() instanceof TieredShaftBlock shaft
                && powered.getTier().equals(shaft.getTier());
    }
}
