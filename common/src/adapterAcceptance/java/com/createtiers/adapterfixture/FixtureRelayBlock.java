package com.createtiers.adapterfixture;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.function.Supplier;

/** An addon-owned native Create kinetic, not an intrinsic Create Tiers block. */
public final class FixtureRelayBlock extends ShaftBlock {
    private final Supplier<? extends BlockEntityType<? extends KineticBlockEntity>> entityType;

    public FixtureRelayBlock(Properties properties,
                             Supplier<? extends BlockEntityType<? extends KineticBlockEntity>> entityType) {
        super(properties);
        this.entityType = entityType;
    }

    @Override
    public BlockEntityType<? extends KineticBlockEntity> getBlockEntityType() {
        return entityType.get();
    }
}
