package com.createtiers.mixin;

import com.createtiers.api.TierSchematicPrinterAccess;
import com.createtiers.api.TierMaterialChecklistAccess;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import com.createtiers.foundation.utility.TierSchematicBelts;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity.CasingType;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = SchematicannonBlockEntity.class, remap = false)
public abstract class TierSchematicCannonMixin {
    @Shadow public SchematicPrinter printer;
    @Shadow public MaterialChecklist checklist;

    @Inject(method = "updateChecklist", at = @At("HEAD"))
    private void createtiers$resetTierChecklist(CallbackInfo ci) {
        ((TierMaterialChecklistAccess) checklist).createtiers$materials().clear();
    }

    @Shadow public List<LaunchedItem> flyingBlocks;
    @Shadow protected abstract void launchBelt(BlockPos target, BlockState state, int length, CasingType[] casings);

    @Inject(method = "launchBlockOrBelt", at = @At("HEAD"), cancellable = true)
    private void createtiers$launchPaidBelt(BlockPos target, ItemStack icon, BlockState state,
            BlockEntity blockEntity, CallbackInfo ci) {
        if (!AllBlocks.BELT.has(state)) return;
        TierSchematicBelts.Plan plan = ((TierSchematicPrinterAccess) printer).createtiers$beltPlan(target);
        if (plan == null) return;
        // getCurrentRequirement/shouldPlaceBlock admitted only the final, fully paid chain.
        if (plan.isFinal(target)) {
            CasingType[] casings = plan.casings();
            launchBelt(target, state, casings.length, casings);
            LaunchedItem.ForBelt flight = (LaunchedItem.ForBelt) flyingBlocks.get(flyingBlocks.size() - 1);
            flight.data = plan.flightData();
        }
        ci.cancel();
    }

    @Inject(method = "shouldIgnoreBlockState", at = @At("HEAD"), cancellable = true)
    private void createtiers$checkMiddleBeltPlacement(BlockState state, BlockEntity entity,
            CallbackInfoReturnable<Boolean> cir) {
        // Whole-chain validation must apply the cannon's replacement rules to middle
        // segments too. They are not independent print targets.
        if (entity != null && AllBlocks.BELT.has(state) && state.getValue(BeltBlock.PART) == BeltPart.MIDDLE
                && ((TierSchematicPrinterAccess) printer).createtiers$beltPlan(entity.getBlockPos()) != null)
            cir.setReturnValue(false);
    }
}
