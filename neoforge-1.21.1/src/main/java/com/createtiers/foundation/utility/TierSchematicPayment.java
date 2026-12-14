package com.createtiers.foundation.utility;

import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.function.Function;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/** Validate a complete shot; stage real extractions before committing consumption or wear. */
public final class TierSchematicPayment {
    private record Slot(IItemHandler handler, int index, ItemStack stock) {}
    private record Receipt(Slot slot, ItemStack original, int damage) {}

    private List<TierMaterialAllocation.Demand> demands = List.of();
    private final List<Slot> slots = new ArrayList<>();
    private final List<ItemStack> paid = new ArrayList<>();
    // Failed reinsertion must not depend on the block-drop gamerule.
    private final List<ItemStack> rollbackEscrow = new ArrayList<>();

    public ListTag writeRecovery(Function<ItemStack, CompoundTag> encode) {
        ListTag tag = new ListTag();
        for (ItemStack stack : rollbackEscrow) tag.add(encode.apply(stack));
        return tag;
    }

    public void readRecovery(ListTag tag, Function<CompoundTag, ItemStack> decode) {
        rollbackEscrow.clear();
        for (int i = 0; i < tag.size(); i++) {
            ItemStack stack = decode.apply(tag.getCompound(i));
            if (!stack.isEmpty()) rollbackEscrow.add(stack);
        }
    }

    private boolean detached;

    public void detachRecovery(SchematicannonBlockEntity cannon) {
        detached = true;
        flushRecovery(cannon);
    }

    // Backwards-compatible migration of previously saved block-entity escrow.
    // New failed insertions are deposited directly into dimension SavedData.
    public void flushRecovery(SchematicannonBlockEntity cannon) {
        if (cannon.getLevel() instanceof ServerLevel server && !rollbackEscrow.isEmpty()) {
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

        List<Receipt> staged = new ArrayList<>();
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
            ItemStack extracted = slot.handler().extractItem(slot.index(), extracting, false);
            if (!extracted.isEmpty()) staged.add(new Receipt(slot, extracted.copy(), damage));
            if (detached || !ItemStack.matches(wanted, extracted)) {
                fail(expected);
                for (int k = staged.size() - 1; k >= 0; k--)
                    restore(staged.get(k).slot(), staged.get(k).original(), cannon);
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
        return true;
    }

    private void fail(ItemStack stack) {
        failed = true;
        missing = stack.copy();
    }

    private void restore(Slot slot, ItemStack original, SchematicannonBlockEntity cannon) {
        ItemStack remainder = slot.handler().insertItem(slot.index(), original.copy(), false);
        if (!remainder.isEmpty()) remainder = ItemHandlerHelper.insertItemStacked(slot.handler(), remainder, false);
        if (!remainder.isEmpty()) {
            if (cannon.getLevel() instanceof ServerLevel server)
                TierSchematicEscrowData.get(server).holdItems(server, cannon.getBlockPos(), List.of(remainder));
            else {
                rollbackEscrow.add(remainder.copy());
                cannon.setChanged();
            }
        }
    }
}
