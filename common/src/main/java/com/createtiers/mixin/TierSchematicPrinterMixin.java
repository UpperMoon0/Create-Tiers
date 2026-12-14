package com.createtiers.mixin;

import com.createtiers.api.TierSchematicPrinterAccess;
import com.createtiers.api.TierMaterialChecklistAccess;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import com.createtiers.foundation.utility.TierSchematicBelts;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SchematicPrinter.class, remap = false)
public abstract class TierSchematicPrinterMixin implements TierSchematicPrinterAccess {
    @Shadow private SchematicLevel blockReader;
    @Shadow public abstract SchematicPrinter.PrintStage getPrintStage();
    @Shadow public abstract BlockPos getCurrentTarget();
    @Shadow public abstract BlockPos getAnchor();

    @Override
    public TierSchematicBelts.Plan createtiers$beltPlan(BlockPos pos) {
        return TierSchematicBelts.plan(blockReader, pos);
    }

    @Inject(method = "getCurrentRequirement", at = @At("HEAD"), cancellable = true)
    private void createtiers$groupBeltPayment(CallbackInfoReturnable<ItemRequirement> cir) {
        if (getPrintStage() == SchematicPrinter.PrintStage.ENTITIES) return;
        BlockPos pos = getCurrentTarget();
        TierSchematicBelts.Plan plan = createtiers$beltPlan(pos);
        if (plan != null) cir.setReturnValue(plan.requirement(pos));
    }

    @Inject(method = "shouldPlaceBlock", at = @At("HEAD"), cancellable = true)
    private void createtiers$checkAllBeltDestinations(Level world, SchematicPrinter.PlacementPredicate predicate,
            BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        TierSchematicBelts.Plan plan = createtiers$beltPlan(pos);
        if (plan != null) cir.setReturnValue(plan.canPlace(pos, world, predicate));
    }

    @Inject(method = "markAllBlockRequirements", at = @At("HEAD"))
    private void createtiers$reportUnsupportedBelts(MaterialChecklist checklist, Level world,
            SchematicPrinter.PlacementPredicate predicate, CallbackInfoReturnable<Integer> cir) {
        for (BlockPos relative : blockReader.getAllPositions()) {
            BlockPos target = relative.offset(getAnchor());
            TierSchematicBelts.Plan plan = createtiers$beltPlan(target);
            if (plan == null) continue;
            if (plan.isInvalid())
                ((TierMaterialChecklistAccess) checklist).createtiers$materials().warnUnsupportedBelt();
            else if (plan.isFinal(target)) {
                if (!plan.allLoaded(world)) checklist.warnBlockNotLoaded();
                else if (plan.requiresChanges(world) && !plan.canStage(world))
                    ((TierMaterialChecklistAccess) checklist).createtiers$materials().warnUnsupportedBelt();
            }
        }
    }

    @Redirect(method = "markAllBlockRequirements", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/requirement/ItemRequirement;of(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)Lcom/simibubi/create/content/schematics/requirement/ItemRequirement;"))
    private ItemRequirement createtiers$checklistUsesGroupedPayment(BlockState state, BlockEntity entity) {
        TierSchematicBelts.Plan plan = entity == null ? null : createtiers$beltPlan(entity.getBlockPos());
        return plan == null ? ItemRequirement.of(state, entity) : plan.requirement(entity.getBlockPos());
    }
}
