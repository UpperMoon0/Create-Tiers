package com.createtiers.foundation.utility;

import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.function.Function;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;

/** Validate a complete shot; stage real extractions before committing consumption or wear. */
public final class TierSchematicPayment {
    private record Slot(IItemHandler handler, int index, ItemStack stock) {}
    private record Receipt(Slot slot, ItemStack original, int damage) {}
    private record Extraction(Slot slot, ItemStack wanted, int damage, ItemStack expected,
                              ItemStack before, String source) {}

    private static java.util.Map<IItemHandler, String> sources(SchematicannonBlockEntity cannon) {
        var sources = new java.util.IdentityHashMap<IItemHandler, String>();
        if (!(cannon.getLevel() instanceof ServerLevel server)) return sources;
        for (var direction : net.minecraft.core.Direction.values()) {
            var pos = cannon.getBlockPos().relative(direction);
            if (!server.isLoaded(pos)) continue;
            var side = direction.getOpposite();
            IItemHandler handler = null;
            var block = server.getBlockEntity(pos);
            if (block != null) handler = block.getCapability(
                    net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
            if (handler != null) sources.merge(handler, pos.toShortString() + " side=" + side,
                    (first, next) -> first + "; " + next);
        }
        return sources;
    }
    private record Prepared(net.minecraft.core.BlockPos target, List<Extraction> extractions,
                            TierSchematicJournal.Ticket ticket) {}

    private Prepared prepared;
    private java.util.UUID transaction;
    private boolean awaitingJournal, journalConflict;
    public java.util.UUID transaction() { return transaction; }
    public boolean awaitingJournal() { return awaitingJournal; }
    public boolean journalConflict() { return journalConflict; }

    private static boolean samePlan(List<Extraction> old, List<Extraction> next) {
        if (old.size() != next.size()) return false;
        for (int i = 0; i < old.size(); i++) {
            Extraction a = old.get(i), b = next.get(i);
            if (a.slot().handler() != b.slot().handler() || a.slot().index() != b.slot().index()
                    || !a.source().equals(b.source()) || !ItemStack.matches(a.before(), b.before())
                    || a.damage() != b.damage() || !ItemStack.matches(a.wanted(), b.wanted())) return false;
        }
        return true;
    }

    private boolean admit(SchematicannonBlockEntity cannon, List<Extraction> extractions) {
        if (!(cannon.getLevel() instanceof ServerLevel server)) return true;
        var journal = TierSchematicJournal.get(server);
        var origin = cannon.getBlockPos();
        var target = cannon.printer.getCurrentTarget();
        if (target == null) target = origin;
        if (journal.blockedAt(server, origin)) { journalConflict = true; return false; }
        if (prepared == null || !target.equals(prepared.target())
                || !samePlan(prepared.extractions(), extractions)) {
            if (prepared != null)
                journal.abandonPayment(prepared.ticket().id());
            ListTag evidence = new ListTag();
            for (Extraction e : extractions) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("Slot", e.slot().index());
                entry.putString("Source", e.source());
                entry.putInt("Damage", e.damage());
                entry.put("Before", TierSchematicRecovery.save(server, e.before()));
                entry.put("Requested", TierSchematicRecovery.save(server, e.wanted()));
                evidence.add(entry);
            }
            var ticket = journal.admit(server, java.util.UUID.randomUUID(), origin, target,
                    "extract", evidence.toString());
            prepared = new Prepared(target.immutable(), List.copyOf(extractions), ticket);
            // Always revalidate the target on the next printer tick, even if
            // the journal writer completed during this call.
            if (!ticket.failed()) {
                awaitingJournal = true;
                return false;
            }
        }
        if (!prepared.ticket().ready()) {
            journalConflict = prepared.ticket().failed();
            awaitingJournal = !journalConflict;
            return false;
        }
        transaction = prepared.ticket().id();
        prepared = null;
        return true;
    }

    /** GameTest waits on the real durable admission before attempting extraction again. */
    public void awaitAdmissionForTest() {
        if (prepared != null) prepared.ticket().durable().join();
    }

    private List<TierMaterialAllocation.Demand> demands = List.of();
    private final List<Slot> slots = new ArrayList<>();
    private final List<ItemStack> paid = new ArrayList<>();
    // Failed reinsertion must not depend on the block-drop gamerule.
    private final List<ItemStack> rollbackEscrow = new ArrayList<>();
    private ListTag legacyReceipts = new ListTag();

    public ListTag writeRecovery(Function<ItemStack, CompoundTag> encode) {
        ListTag tag = legacyReceipts.copy();
        for (ItemStack stack : rollbackEscrow) tag.add(encode.apply(stack));
        return tag;
    }

    public void readRecovery(ListTag tag, Function<CompoundTag, ItemStack> decode) {
        rollbackEscrow.clear();
        // Preserve every original receipt, including unknown item IDs or
        // components. Older saves cannot prove which receipts were delivered.
        legacyReceipts = tag.copy();
    }

    private boolean detached;

    public void detachRecovery(SchematicannonBlockEntity cannon) {
        detached = true;
        abandonPrepared(cannon);
        flushRecovery(cannon);
    }

    public void abandonPrepared(SchematicannonBlockEntity cannon) {
        if (prepared != null && cannon.getLevel() instanceof ServerLevel server) {
            TierSchematicJournal.get(server).abandonPayment(prepared.ticket().id());
            prepared = null;
        }
    }

    // Backwards-compatible migration of previously saved block-entity escrow.
    // New failed insertions are deposited directly into dimension SavedData.
    public void flushRecovery(SchematicannonBlockEntity cannon) {
        if (!(cannon.getLevel() instanceof ServerLevel server)) return;
        if (!legacyReceipts.isEmpty()) {
            TierSchematicEscrowData.get(server).holdLegacyItems(server, cannon.getBlockPos(), legacyReceipts);
            legacyReceipts = new ListTag();
            cannon.setChanged();
        }
        if (!rollbackEscrow.isEmpty()) {
            TierSchematicEscrowData.get(server).holdItems(server, cannon.getBlockPos(), rollbackEscrow);
            rollbackEscrow.clear();
            cannon.setChanged();
        }
    }

    private TierMaterialAllocation.Plan plan;
    private ItemStack missing = ItemStack.EMPTY;
    private boolean committed;
    private boolean failed;
    private boolean discoveryUnsupported;
    private int simulated;
    private java.util.function.LongPredicate restoreBudget = TierInventoryScan.newBudget();

    public void begin() {
        demands = List.of();
        slots.clear();
        paid.clear();
        plan = null;
        missing = ItemStack.EMPTY;
        committed = false;
        failed = false;
        discoveryUnsupported = false;
        simulated = 0;
        restoreBudget = TierInventoryScan.newBudget();
        transaction = null;
        awaitingJournal = false;
        journalConflict = false;
    }

    public void requirements(ItemRequirement requirement) {
        demands = TierMaterialAllocation.demands(requirement.getRequiredItems());
    }

    public boolean unsupported() { return discoveryUnsupported || plan != null && !plan.supported(); }
    public boolean failed() { return failed; }
    public ItemStack missing() { return missing.copy(); }
    public List<ItemStack> paid() { return paid.stream().map(ItemStack::copy).toList(); }

    public boolean reserve(ItemRequirement.StackRequirement required, List<IItemHandler> handlers) {
        if (discoveryUnsupported) return false;
        if (plan == null) {
            var budget = new TierMaterialAllocation.Budget();
            boolean discovered = TierInventoryScan.scan(handlers, IItemHandler::getSlots,
                    IItemHandler::getStackInSlot, (handler, slot, count) -> handler.extractItem(slot, count, true),
                    budget::trySpend, (handler, slot, extractable) -> {
                        // Do not retain stock whose minimum compatibility matrix
                        // cannot fit in the remaining allocator budget.
                        long retained = (long) slots.size() + 1;
                        if (!budget.trySpend(1) || retained * (demands.size() + 1L) > budget.remaining())
                            return false;
                        slots.add(new Slot(handler, slot, extractable.copy()));
                        return true;
                    });
            if (!discovered) {
                slots.clear();
                discoveryUnsupported = true;
                return false;
            }
            plan = TierMaterialAllocation.allocate(demands, slots.stream().map(Slot::stock).toList(), budget.used);
            if (!plan.supported()) slots.clear();
        }
        if (!plan.supported()) return false;
        if (simulated >= demands.size() || demands.get(simulated).requirement() != required) return false;
        int row = simulated++;
        return plan.available()[row] == demands.get(row).count();
    }

    public boolean consume(ItemRequirement.StackRequirement required, SchematicannonBlockEntity cannon) {
        if (failed || detached) return false;
        if (committed) return true;
        if (plan == null || simulated != demands.size() || !plan.complete(demands)) {
            fail(required.stack);
            return false;
        }

        var sources = sources(cannon);
        List<Extraction> extractions = new ArrayList<>();
        for (int j = 0; j < slots.size(); j++) {
            int count = 0, damage = 0;
            ItemStack expected = ItemStack.EMPTY;
            for (int i = 0; i < demands.size(); i++) {
                int assigned = plan.assigned()[i][j];
                if (assigned == 0) continue;
                expected = demands.get(i).requirement().stack;
                if (demands.get(i).damage()) damage += assigned; else count += assigned;
            }
            if (count == 0 && damage == 0) continue;
            Slot slot = slots.get(j);
            int extracting = damage > 0 ? 1 : count;
            ItemStack wanted = slot.stock().copy();
            wanted.setCount(extracting);
            extractions.add(new Extraction(slot, wanted, damage, expected,
                    slot.handler().getStackInSlot(slot.index()).copy(),
                    sources.getOrDefault(slot.handler(), "opaque")));
        }
        if (!admit(cannon, extractions)) { fail(required.stack); return false; }

        List<Receipt> staged = new ArrayList<>();
        try {
        for (Extraction extraction : extractions) {
            Slot slot = extraction.slot();
            ItemStack wanted = extraction.wanted();
            // A previous extraction can invoke another capability that changes
            // this slot. Route that race through the normal rollback path.
            ItemStack extracted = ItemStack.matches(extraction.before(), slot.handler().getStackInSlot(slot.index()))
                    ? slot.handler().extractItem(slot.index(), wanted.getCount(), false) : ItemStack.EMPTY;
            if (!extracted.isEmpty()) {
                staged.add(new Receipt(slot, extracted.copy(), extraction.damage()));
                if (transaction != null && cannon.getLevel() instanceof ServerLevel server)
                    TierSchematicJournal.get(server).boundary("extraction", transaction);
            }
            if (detached || !ItemStack.matches(wanted, extracted)) {
                fail(extraction.expected());
                for (int k = staged.size() - 1; k >= 0; k--)
                    restore(staged.get(k).slot(), staged.get(k).original(), cannon);
                if (transaction != null && cannon.getLevel() instanceof ServerLevel server)
                    TierSchematicJournal.get(server).compensatedPayment(transaction);
                return false;
            }
        }

        // No inventory mutations after this point can invalidate the payment.
        // Broken tools are consumed; surviving tools are returned or dropped,
        // so a handler refusing insertion cannot silently eat a tool.
        for (Receipt receipt : staged) {
            if (receipt.damage() == 0) {
                paid.add(receipt.original());
                continue;
            }
            ItemStack worn = receipt.original().copy();
            long nextDamage = (long) worn.getDamageValue() + receipt.damage();
            if (nextDamage <= worn.getMaxDamage()) {
                worn.setDamageValue((int) nextDamage);
                restore(receipt.slot(), worn, cannon);
            }
        }
        committed = true;
        if (transaction != null && cannon.getLevel() instanceof ServerLevel server)
            TierSchematicJournal.get(server).note(transaction, "extracted", paid.toString());
        return true;
        } catch (RuntimeException ex) {
            // A capability throwing after mutation cannot prove what it consumed.
            // Never compensate an unknown result automatically.
            if (transaction != null && cannon.getLevel() instanceof ServerLevel server)
                TierSchematicJournal.get(server).conflict(server, transaction, cannon.getBlockPos(),
                        cannon.getBlockPos(), "Inventory operation threw: " + ex);
            journalConflict = true;
            fail(required.stack);
            return false;
        }
    }

    private void fail(ItemStack stack) {
        failed = true;
        missing = stack.copy();
    }

    private void restore(Slot slot, ItemStack original, SchematicannonBlockEntity cannon) {
        ItemStack remainder = TierInventoryScan.restoreRemainder(slot.handler(), slot.index(), original,
                IItemHandler::getSlots, IItemHandler::getStackInSlot,
                (handler, index, stack) -> handler.insertItem(index, stack, false),
                ItemStack::isSameItemSameTags, restoreBudget);
        if (!remainder.isEmpty()) {
            if (cannon.getLevel() instanceof ServerLevel server)
                TierSchematicEscrowData.get(server).holdItems(server, cannon.getBlockPos(), List.of(remainder), transaction);
            else {
                rollbackEscrow.add(remainder.copy());
                cannon.setChanged();
            }
        }
    }
}
