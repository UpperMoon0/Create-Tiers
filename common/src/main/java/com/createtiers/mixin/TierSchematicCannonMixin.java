package com.createtiers.mixin;

import com.createtiers.api.TierSchematicPrinterAccess;
import com.createtiers.api.TierSchematicPaymentAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Unique;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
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
    @Shadow public SchematicannonBlockEntity.State state;
    @Shadow public String statusMsg;
    @Shadow public boolean positionNotLoaded;
    @Shadow public boolean sendUpdate;
    @Shadow public ItemStack missingItem;
    @Shadow private boolean blockSkipped;
    @Shadow protected abstract boolean shouldPlace(BlockPos pos, BlockState state, BlockEntity be,
            BlockState toReplace, BlockState toReplaceOther, boolean isNormalCube);

    @Inject(method = "readFlyingBlocks", at = @At("HEAD"))
    private void createtiers$replaceServerFlights(CallbackInfo ci) {
        Level world = ((SchematicannonBlockEntity) (Object) this).getLevel();
        if (world == null || !world.isClientSide) flyingBlocks.clear();
    }
    @Inject(method = "readFlyingBlocks", at = @At("RETURN"))
    private void createtiers$migrateLegacyFlights(CallbackInfo ci) {
        SchematicannonBlockEntity cannon = (SchematicannonBlockEntity) (Object) this;
        if (cannon.getLevel() != null && cannon.getLevel().isClientSide) return;
        // Assign legacy identities only on the first server tick, where the
        // dimension is available. Serialized new flights retain their own UUID.
        cannon.setChanged();
    }

    @Inject(method = {"launchBlock", "launchBelt", "launchEntity"}, at = @At("RETURN"))
    private void createtiers$recordFlightIdentity(CallbackInfo ci) {
        SchematicannonBlockEntity cannon = (SchematicannonBlockEntity) (Object) this;
        if (!(cannon.getLevel() instanceof ServerLevel server) || flyingBlocks.isEmpty()) return;
        LaunchedItem flight = flyingBlocks.get(flyingBlocks.size() - 1);
        var id = ((TierSchematicPaymentAccess) this).createtiers$paymentTransaction();
        if (id == null) id = java.util.UUID.randomUUID();
        ((com.createtiers.api.TierSchematicFlightAccess) flight)
                .createtiers$setFlightTransaction(id, cannon.getBlockPos());
        com.createtiers.foundation.utility.TierSchematicJournal.get(server)
                .note(id, "flight-created", flight.target.toString());
        cannon.setChanged();
    }

    @WrapOperation(method = "tickFlyingBlocks", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/cannon/LaunchedItem;update(Lnet/minecraft/world/level/Level;)Z"))
    private boolean createtiers$updateJournaledFlight(LaunchedItem flight, Level world,
            Operation<Boolean> original) {
        if (!(world instanceof ServerLevel server)) return original.call(flight, world);
        SchematicannonBlockEntity cannon = (SchematicannonBlockEntity) (Object) this;
        var access = (com.createtiers.api.TierSchematicFlightAccess) flight;
        var id = access.createtiers$flightTransaction();
        if (id == null) {
            // Deterministic migration of a legacy, already serialized flight.
            String identity = server.dimension().location() + "|" + cannon.getBlockPos().asLong()
                    + "|" + flight.target.asLong() + "|" + flight.totalTicks + "|" + flight.stack
                    + "|" + flyingBlocks.indexOf(flight);
            id = java.util.UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            access.createtiers$setFlightTransaction(id, cannon.getBlockPos());
            cannon.setChanged();
        }
        if (flight instanceof LaunchedItem.ForBelt belt && TierSchematicBelts.hasPayload(belt))
            belt.data.putUUID("CreateTiersTransaction", id);
        var journal = com.createtiers.foundation.utility.TierSchematicJournal.get(server);
        if (journal.isDiscarded(id) || journal.flightCompleted(id)) {
            cannon.setChanged();
            return true;
        }
        if (journal.isAmbiguous(id) || journal.blockedAt(server, access.createtiers$flightOrigin())) return false;
        if (flight.ticksRemaining <= 0 && (!server.isLoaded(flight.target)
                || !journal.admit(server, id, access.createtiers$flightOrigin(), flight.target,
                    "resume-flight", flight.stack.toString()).ready())) return false;
        try {
            boolean complete = original.call(flight, world);
            if (complete) {
                journal.completeFlight(id);
                cannon.setChanged();
            }
            return complete;
        } catch (RuntimeException failure) {
            journal.conflict(server, id, access.createtiers$flightOrigin(), flight.target,
                    "Placement threw: " + failure);
            cannon.setChanged();
            return false;
        }
    }

    @Unique private CompoundTag createtiers$pendingFlight;

    @Inject(method = "tickPrinter", at = @At("HEAD"), cancellable = true)
    private void createtiers$waitForPaidFlight(CallbackInfo ci) {
        createtiers$pendingFlight = null;
        SchematicannonBlockEntity cannon = (SchematicannonBlockEntity) (Object) this;
        if (cannon.getLevel() instanceof ServerLevel server
                && com.createtiers.foundation.utility.TierSchematicJournal.get(server)
                    .blockedAt(server, cannon.getBlockPos())) {
            state = SchematicannonBlockEntity.State.STOPPED;
            statusMsg = "createtiersJournalConflict";
            sendUpdate = true;
            blockSkipped = false;
            ci.cancel();
            return;
        }
        if (flyingBlocks.stream().anyMatch(f -> f instanceof LaunchedItem.ForBelt belt
                && TierSchematicBelts.hasPayload(belt))) {
            blockSkipped = false;
            ci.cancel();
        }
    }

    @Inject(method = "tickPrinter", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;getCurrentRequirement()Lcom/simibubi/create/content/schematics/requirement/ItemRequirement;"),
            cancellable = true)
    private void createtiers$admitWholeBelt(CallbackInfo ci) {
        if (printer.getPrintStage() == SchematicPrinter.PrintStage.ENTITIES) return;
        BlockPos target = printer.getCurrentTarget();
        TierSchematicBelts.Plan plan = ((TierSchematicPrinterAccess) printer).createtiers$beltPlan(target);
        if (plan == null || !plan.isFinal(target)) return;
        SchematicannonBlockEntity cannon = (SchematicannonBlockEntity) (Object) this;
        Level world = cannon.getLevel();
        if (!plan.allLoaded(world)) {
            positionNotLoaded = true;
            state = SchematicannonBlockEntity.State.PAUSED;
            statusMsg = "targetNotLoaded";
            sendUpdate = true;
            ci.cancel();
            return;
        }
        if (!plan.requiresChanges(world)) return;
        // Retain the user's replacement settings, including ordinary skips.
        if (!printer.shouldPlaceCurrent(world, this::shouldPlace)) return;
        if (!plan.canStage(world)) {
            state = SchematicannonBlockEntity.State.STOPPED;
            positionNotLoaded = false;
            missingItem = null;
            statusMsg = "schematicErrored";
            sendUpdate = true;
            ci.cancel();
            return;
        }
        createtiers$pendingFlight = plan.flightData(world);
    }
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
            SchematicannonBlockEntity cannon = (SchematicannonBlockEntity) (Object) this;
            flight.data = createtiers$pendingFlight != null ? createtiers$pendingFlight : plan.flightData(cannon.getLevel());
            TierSchematicBelts.recordPayment(cannon.getLevel(), flight, cannon.getBlockPos(),
                    ((TierSchematicPaymentAccess) this).createtiers$paidMaterials());
            if (cannon.getLevel() instanceof ServerLevel server
                    && (cannon.isRemoved() || server.getBlockEntity(cannon.getBlockPos()) != cannon))
                TierSchematicBelts.detach(server, cannon.getBlockPos(), flight);
            cannon.setChanged();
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
