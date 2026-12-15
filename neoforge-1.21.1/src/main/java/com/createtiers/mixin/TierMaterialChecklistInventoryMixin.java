package com.createtiers.mixin;

import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.createtiers.api.TierSchematicPaymentAccess;
import com.createtiers.api.TierMaterialChecklistAccess;
import com.createtiers.foundation.utility.TierInventoryScan;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.HolderLookup;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.createtiers.foundation.utility.TierSchematicPayment;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Count extractable stock, rather than the visible but potentially locked contents of a slot. */
@Mixin(value = SchematicannonBlockEntity.class, remap = false)
public abstract class TierMaterialChecklistInventoryMixin implements TierSchematicPaymentAccess {
    @Shadow public boolean hasCreativeCrate;
    @Shadow public MaterialChecklist checklist;
    @Shadow public LinkedHashSet<IItemHandler> attachedInventories;

    @Unique private boolean createtiers$retryJournal;
    @Shadow public ItemStack missingItem;
    @Shadow public SchematicannonBlockEntity.State state;
    @Shadow public String statusMsg;
    @Shadow public boolean sendUpdate;
    @Shadow public boolean positionNotLoaded;
    @Shadow private boolean blockSkipped;

    @Unique private java.util.function.LongPredicate createtiers$fuelBudget = TierInventoryScan.newBudget();
    @Unique private final java.util.Set<IItemHandler> createtiers$fuelSeen =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    @Inject(method = "refillFuelIfPossible", at = @At("HEAD"))
    private void createtiers$beginFuelLookup(CallbackInfo ci) {
        createtiers$fuelBudget = TierInventoryScan.newBudget();
        createtiers$fuelSeen.clear();
    }

    // Preserve native internal-slot and creative-crate handling. Only bound
    // Create's adjacent exact-one-item fuel scan.
    @Redirect(method = "refillFuelIfPossible", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/foundation/item/ItemHelper;extract(Lnet/neoforged/neoforge/items/IItemHandler;Ljava/util/function/Predicate;IZ)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack createtiers$boundedFuelLookup(IItemHandler handler,
            java.util.function.Predicate<ItemStack> test, int amount, boolean simulate) {
        if (amount != 1 || !createtiers$fuelBudget.test(1) || !createtiers$fuelSeen.add(handler))
            return ItemStack.EMPTY;
        var cannon = (SchematicannonBlockEntity) (Object) this;
        if (!(cannon.getLevel() instanceof net.minecraft.server.level.ServerLevel server))
            return ItemStack.EMPTY;
        return TierInventoryScan.extractOne(handler, IItemHandler::getSlots, IItemHandler::getStackInSlot,
                (inv, slot, count) -> inv.extractItem(slot, count, true),
                (inv, slot, count) -> inv.extractItem(slot, count, false), test, createtiers$fuelBudget, simulate,
                (slot, rejected) -> {
                    ItemStack remainder = TierInventoryScan.restoreRemainder(handler, slot, rejected,
                            IItemHandler::getSlots, IItemHandler::getStackInSlot,
                            (inv, index, stack) -> inv.insertItem(index, stack, false),
                            ItemStack::isSameItemSameComponents, createtiers$fuelBudget);
                    if (!remainder.isEmpty())
                        com.createtiers.foundation.utility.TierSchematicEscrowData.get(server)
                                .holdItems(server, cannon.getBlockPos(), List.of(remainder));
                });
    }

    @Inject(method = "tickPrinter", at = @At("RETURN"))
    private void createtiers$reportUnsupportedAllocation(CallbackInfo ci) {
        // A rejected target no longer needs its missing stock. Create only
        // advances the printer on the next iteration when missingItem is null.
        if (blockSkipped && missingItem != null && state != SchematicannonBlockEntity.State.STOPPED) {
            missingItem = null;
            state = SchematicannonBlockEntity.State.RUNNING;
            sendUpdate = true;
        }
        if (blockSkipped || state == SchematicannonBlockEntity.State.STOPPED || hasCreativeCrate) {
            createtiers$retryJournal = false;
            createtiers$payment.abandonPrepared((SchematicannonBlockEntity) (Object) this);
        }
        if (!createtiers$payment.unsupported()) return;
        // Upstream skipMissing must not silently skip a shot whose allocation
        // could not be decided within the shared work budget.
        state = SchematicannonBlockEntity.State.STOPPED;
        statusMsg = "createtiersAllocationUnsupported";
        positionNotLoaded = false;
        missingItem = null;
        blockSkipped = false;
        sendUpdate = true;
    }
    @Inject(method = "tick", at = @At("HEAD"))
    private void createtiers$deliverRecovery(CallbackInfo ci) {
        createtiers$payment.flushRecovery((SchematicannonBlockEntity) (Object) this);
    }
    @Unique private final TierSchematicPayment createtiers$payment = new TierSchematicPayment();

    @Inject(method = "write", at = @At("RETURN"))
    private void createtiers$writeRecovery(CompoundTag tag, HolderLookup.Provider registries,
            boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) return;
        tag.putBoolean("CreateTiersWaitingForChunks", positionNotLoaded);
        tag.putBoolean("CreateTiersRetryJournal", createtiers$retryJournal);
        tag.put("CreateTiersRollbackEscrow", createtiers$payment.writeRecovery(
                s -> (CompoundTag) s.save(registries)));
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void createtiers$readRecovery(CompoundTag tag, HolderLookup.Provider registries,
            boolean clientPacket, CallbackInfo ci) {
        if (clientPacket) return;
        positionNotLoaded = tag.getBoolean("CreateTiersWaitingForChunks");
        createtiers$retryJournal = tag.getBoolean("CreateTiersRetryJournal");
        if ("createtiersJournalPending".equals(statusMsg) && missingItem != null) {
            // Migrate the previous missing-item sentinel.
            missingItem = null;
            createtiers$retryJournal = true;
            state = SchematicannonBlockEntity.State.RUNNING;
        }
        createtiers$payment.readRecovery(tag.getList("CreateTiersRollbackEscrow", Tag.TAG_COMPOUND),
                s -> ItemStack.parseOptional(registries, s));
    }

    @Inject(method = "tickPrinter", at = @At("HEAD"))
    private void createtiers$beginPayment(CallbackInfo ci) {
        createtiers$payment.begin();
    }

    // Retry the current target once, after native fuel and cooldown checks.
    // A skipped target must allow the very next iteration to advance.
    @Redirect(method = "tickPrinter", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;advanceCurrentPos()Z"))
    private boolean createtiers$advanceUnlessRetrying(SchematicPrinter printer) {
        if (!createtiers$retryJournal) return printer.advanceCurrentPos();
        createtiers$retryJournal = false;
        return true;
    }

    @Override
    public void createtiers$detachRecovery() {
        createtiers$payment.detachRecovery((SchematicannonBlockEntity) (Object) this);
    }

    @Override
    public java.util.UUID createtiers$paymentTransaction() { return createtiers$payment.transaction(); }

    @Override
    public List<ItemStack> createtiers$paidMaterials() {
        return createtiers$payment.paid();
    }

    @Redirect(method = "tickPrinter", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;getCurrentRequirement()Lcom/simibubi/create/content/schematics/requirement/ItemRequirement;"))
    private ItemRequirement createtiers$planWholeShot(SchematicPrinter printer) {
        ItemRequirement requirement = printer.getCurrentRequirement();
        createtiers$payment.requirements(requirement);
        return requirement;
    }

    // Both use types share the same whole-shot reservation and staged extraction.
    @Inject(method = "grabItemsFromAttachedInventories", at = @At("HEAD"), cancellable = true)
    private void createtiers$extractExactMaterials(ItemRequirement.StackRequirement required, boolean simulate,
            CallbackInfoReturnable<Boolean> cir) {
        if (hasCreativeCrate) return;
        if (!simulate && createtiers$payment.failed()) {
            cir.setReturnValue(false);
            return;
        }
        if (!simulate) {
            cir.setReturnValue(createtiers$payment.consume(required, (SchematicannonBlockEntity) (Object) this));
            return;
        }
        attachedInventories.removeIf(cap -> cap == null);
        cir.setReturnValue(createtiers$payment.reserve(required, createtiers$inventoryHandlers()));
    }

    @Inject(method = "tickPrinter", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;handleCurrentTarget(Lcom/simibubi/create/content/schematics/SchematicPrinter$BlockTargetHandler;Lcom/simibubi/create/content/schematics/SchematicPrinter$EntityTargetHandler;)V"),
            cancellable = true)
    private void createtiers$preventUnpaidShot(CallbackInfo ci) {
        if (!createtiers$payment.failed()) {
            // A changed target may now be free or supplied by a creative crate.
            createtiers$payment.abandonPrepared((SchematicannonBlockEntity) (Object) this);
            return;
        }
        createtiers$retryJournal = createtiers$payment.awaitingJournal();
        missingItem = createtiers$retryJournal ? null : createtiers$payment.missing();
        state = createtiers$retryJournal ? SchematicannonBlockEntity.State.RUNNING
                : SchematicannonBlockEntity.State.PAUSED;
        statusMsg = createtiers$payment.awaitingJournal() ? "createtiersJournalPending" : "missingBlock";
        if (createtiers$payment.journalConflict()) {
            state = SchematicannonBlockEntity.State.STOPPED;
            statusMsg = "createtiersJournalConflict";
        }
        sendUpdate = true;
        ci.cancel();
    }

    @Unique
    private List<IItemHandler> createtiers$inventoryHandlers() {
        List<IItemHandler> handlers = new ArrayList<>();
        for (var cap : attachedInventories) {
            IItemHandler handler = cap;
            if (handler != null) handlers.add(handler);
        }
        return handlers;
    }

    // The requirements and gathered map have already been reset by the original
    // method. Replace only its unbounded adjacent-inventory collection loop.
    @Inject(method = "updateChecklist", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/cannon/SchematicannonBlockEntity;findInventories()V",
            shift = At.Shift.AFTER), cancellable = true)
    private void createtiers$collectBoundedInventory(CallbackInfo ci) {
        var materials = ((TierMaterialChecklistAccess) checklist).createtiers$materials();
        boolean complete = TierInventoryScan.scan(createtiers$inventoryHandlers(), IItemHandler::getSlots,
                IItemHandler::getStackInSlot, (handler, slot, count) -> handler.extractItem(slot, count, true),
                materials::chargeInventoryWork, (handler, slot, extractable) -> {
                    checklist.collect(extractable);
                    return !materials.preparationUnsupported();
                });
        if (!complete) {
            // Never present a partial collection as an exact inventory count.
            checklist.gathered.clear();
            materials.markInventoryUnsupported();
        }
        sendUpdate = true;
        ci.cancel();
    }
}
