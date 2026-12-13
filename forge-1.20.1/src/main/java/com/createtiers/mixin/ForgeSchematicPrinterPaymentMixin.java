package com.createtiers.mixin;

import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.foundation.utility.BlockHelper;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Match the pinned NeoForge printer: sanitize the reader's BE, then load the fresh payment BE. */
@Mixin(value = SchematicPrinter.class, remap = false)
public abstract class ForgeSchematicPrinterPaymentMixin {
    @Shadow private SchematicLevel blockReader;
    @Shadow public abstract BlockPos getCurrentTarget();

    @Redirect(method = "getCurrentRequirement", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/foundation/utility/BlockHelper;prepareBlockEntityData(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag createtiers$sanitizeOriginalPaymentData(BlockState state, BlockEntity empty) {
        return BlockHelper.prepareBlockEntityData(state, blockReader.getBlockEntity(getCurrentTarget()));
    }
}
