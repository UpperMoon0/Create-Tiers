package com.createtiers.mixin;

import com.createtiers.foundation.utility.TierSchematicRequirements;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ItemRequirement.class, remap = false)
public abstract class TierSchematicRequirementMixin {
    @Inject(method = "of(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)Lcom/simibubi/create/content/schematics/requirement/ItemRequirement;",
            at = @At("RETURN"), cancellable = true)
    private static void createtiers$requirePaidTier(BlockState state, BlockEntity blockEntity,
            CallbackInfoReturnable<ItemRequirement> cir) {
        cir.setReturnValue(TierSchematicRequirements.preserve(state, blockEntity, cir.getReturnValue()));
    }
}
