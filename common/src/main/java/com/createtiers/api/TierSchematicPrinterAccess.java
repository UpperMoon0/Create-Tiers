package com.createtiers.api;

import com.createtiers.foundation.utility.TierSchematicBelts;
import net.minecraft.core.BlockPos;

/** Internal bridge to the current transformed schematic reader. */
public interface TierSchematicPrinterAccess {
    TierSchematicBelts.Plan createtiers$beltPlan(BlockPos pos);
}
