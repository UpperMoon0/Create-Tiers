package com.createtiers.mixin;

import com.createtiers.api.TierSchematicPaymentAccess;
import com.createtiers.foundation.utility.TierSchematicBelts;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlock;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Transfer escrow only on actual block replacement, never on chunk unload. */
@Mixin(SchematicannonBlock.class)
public abstract class TierSchematicCannonRemovalMixin {
    @Inject(method = "onRemove", at = @At("HEAD"))
    private void createtiers$detachEscrow(BlockState state, Level level, BlockPos pos,
            BlockState replacement, boolean moving, CallbackInfo ci) {
        if (state.getBlock() == replacement.getBlock() || !(level instanceof ServerLevel server)
                || !(level.getBlockEntity(pos) instanceof SchematicannonBlockEntity cannon)) return;
        com.createtiers.foundation.utility.TierSchematicFlightRecovery.prepare(server, cannon);
        ((TierSchematicPaymentAccess) cannon).createtiers$detachRecovery();
        // Do not mutate flyingBlocks while upstream tickFlyingBlocks may be
        // iterating it (e.g. removal reentered through a block-update event).
        for (LaunchedItem flight : cannon.flyingBlocks)
            if (flight instanceof LaunchedItem.ForBelt belt)
                TierSchematicBelts.detach(server, pos, belt);
    }
}
