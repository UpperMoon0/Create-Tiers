package com.createtiers.gametest;

import com.simibubi.create.content.schematics.SchematicItem;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.foundation.utility.CreatePaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.gametest.framework.GameTestHelper;
import com.createtiers.foundation.utility.TierSchematicPayment;
import com.createtiers.foundation.utility.TierSchematicEscrowData;
import net.minecraft.world.entity.item.ItemEntity;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loader-specific serialization only; all survival assertions are shared. */
final class SchematicCannonPlatform {
    record Deployed(ItemStack stack, Path file) {
        void cleanup() {
            try {
                Files.deleteIfExists(file);
                Files.deleteIfExists(file.getParent());
            } catch (IOException e) { throw new IllegalStateException("Cannot clean test schematic", e); }
        }
    }

    static Deployed blueprint(ServerLevel level, BlockPos source, Vec3i size, BlockPos anchor) {
        try {
            Files.createDirectories(CreatePaths.UPLOADED_SCHEMATICS_DIR);
            Path dir = Files.createTempDirectory(CreatePaths.UPLOADED_SCHEMATICS_DIR, "ct-gametest-");
            Path file = dir.resolve("payment.nbt");
            dir.toFile().deleteOnExit();
            file.toFile().deleteOnExit();
            StructureTemplate template = new StructureTemplate();
            template.fillFromWorld(level, source, size, false, null);
            NbtIo.writeCompressed(template.save(new CompoundTag()), file);
            ItemStack blueprint = SchematicItem.create(level, file.getFileName().toString(), dir.getFileName().toString());
            blueprint.set(com.simibubi.create.AllDataComponents.SCHEMATIC_DEPLOYED, true);
            blueprint.set(com.simibubi.create.AllDataComponents.SCHEMATIC_ANCHOR, anchor);
            return new Deployed(blueprint, file);
        } catch (IOException e) { throw new IllegalStateException("Cannot create deployed test schematic", e); }
    }

    static LaunchedItem roundTrip(LaunchedItem flight, ServerLevel level) {
        return LaunchedItem.fromNBT(flight.serializeNBT(level.registryAccess()), level.registryAccess(), level.holderLookup(Registries.BLOCK));
    }

    static final class SpawnGate implements AutoCloseable {
        private final java.util.concurrent.atomic.AtomicInteger attempts = new java.util.concurrent.atomic.AtomicInteger();
        private final java.util.function.Consumer<EntityJoinLevelEvent> listener;
        private boolean closed;

        SpawnGate(ServerLevel level, BlockPos origin, java.util.function.Predicate<ItemStack> matches) {
            listener = event -> {
                if (event.getLevel() == level && event.getEntity() instanceof ItemEntity item
                        && item.blockPosition().closerThan(origin, 4) && matches.test(item.getItem())) {
                    attempts.incrementAndGet();
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(listener);
        }

        int attempts() { return attempts.get(); }

        @Override public void close() {
            if (!closed) {
                NeoForge.EVENT_BUS.unregister(listener);
                closed = true;
            }
        }
    }

    static SpawnGate denyRecoverySpawns(ServerLevel level, BlockPos origin,
            java.util.function.Predicate<ItemStack> matches) {
        return new SpawnGate(level, origin, matches);
    }

    static void reloadBelt(ServerLevel level, BlockPos pos) {
        var old = level.getBlockEntity(pos);
        if (old == null) throw new IllegalStateException("Missing staged belt fixture");
        CompoundTag tag = old.saveWithFullMetadata(level.registryAccess());
        var restored = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess());
        if (restored == null) throw new IllegalStateException("Could not deserialize staged belt");
        level.removeBlockEntity(pos);
        level.setBlockEntity(restored);
    }

    /**
     * Fault injection in the native test only: temporarily make one actual
     * journaled write unavailable to recovery, without unloading the test
     * chunk whose block-entity ticks must be exercised. The real world queue
     * encounters its ordinary isLoaded=false WAIT branch.
     */
    static void relocateRecoveryPosition(ServerLevel level, BlockPos origin, BlockPos from, BlockPos to) {
        CompoundTag saved = TierSchematicEscrowData.get(level).save(new CompoundTag(), level.registryAccess());
        var pending = saved.getList("Pending", net.minecraft.nbt.Tag.TAG_COMPOUND);
        int changed = 0;
        for (int i = 0; i < pending.size(); i++) {
            CompoundTag entry = pending.getCompound(i);
            if (entry.getLong("Origin") != origin.asLong()) continue;
            CompoundTag flight = entry.getCompound("Flight");
            long[] positions = flight.getLongArray("CreateTiersRecoveryPositions");
            for (int j = 0; j < positions.length; j++) {
                if (positions[j] == from.asLong()) {
                    positions[j] = to.asLong();
                    changed++;
                }
            }
            flight.putLongArray("CreateTiersRecoveryPositions", positions);
        }
        if (changed != 1) throw new IllegalStateException("Expected one deferred recovery position, got " + changed);
        var restored = TierSchematicEscrowData.load(saved, level.registryAccess());
        level.getDataStorage().set(TierSchematicEscrowData.ID, restored);
        restored.setDirty();
    }

    static void installRecoveryFixture(ServerLevel level, CompoundTag raw) {
        var restored = TierSchematicEscrowData.load(raw, level.registryAccess());
        level.getDataStorage().set(TierSchematicEscrowData.ID, restored);
        restored.setDirty();
    }

    static void reloadRecovery(ServerLevel level) {
        // Exercise the actual SavedData serializer and compressed disk format,
        // replacing the live cache with a fresh decoded instance.
        Path file = null;
        try {
            file = Files.createTempFile("createtiers-recovery-", ".dat");
            CompoundTag saved = TierSchematicEscrowData.get(level).save(new CompoundTag(), level.registryAccess());
            NbtIo.writeCompressed(saved, file);
            var restored = TierSchematicEscrowData.load(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()), level.registryAccess());
            level.getDataStorage().set(TierSchematicEscrowData.ID, restored);
            restored.setDirty();
        } catch (IOException e) {
            throw new IllegalStateException("Recovery save/reload failed", e);
        } finally {
            if (file != null) try { Files.deleteIfExists(file); }
            catch (IOException e) { throw new IllegalStateException("Recovery fixture cleanup failed", e); }
        }
    }

    static void verifyRollback(GameTestHelper helper, SchematicannonBlockEntity cannon) {
        verifyInventoryDiscovery(helper);
        verifyRollback(helper, cannon, false);
    }

    private static void verifyInventoryDiscovery(GameTestHelper helper) {
        var demand = new ItemRequirement.StackRequirement(new ItemStack(Items.IRON_INGOT),
                ItemRequirement.ItemUseType.CONSUME);
        var virtual = new ItemStackHandler(1) {
            @Override public int getSlots() { return Integer.MAX_VALUE; }
            @Override public ItemStack getStackInSlot(int slot) {
                throw new AssertionError("Oversized virtual inventory was read before budget admission");
            }
        };
        var rejected = new ItemStackHandler(1) {
            @Override public int getSlots() { return Integer.MAX_VALUE; }
            @Override public ItemStack getStackInSlot(int slot) {
                throw new AssertionError("Oversized virtual inventory read during compensation or fuel lookup");
            }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (slot != 0) throw new AssertionError("Unbudgeted compensation slot");
                return stack;
            }
        };
        var returned = com.createtiers.foundation.utility.TierInventoryScan.restoreRemainder(rejected, 0,
                new ItemStack(Items.IRON_INGOT, 2), ItemStackHandler::getSlots, ItemStackHandler::getStackInSlot,
                (inv, slot, stack) -> inv.insertItem(slot, stack, false), ItemStack::isSameItemSameComponents,
                com.createtiers.foundation.utility.TierInventoryScan.newBudget());
        if (returned.getCount() != 2 || !returned.is(Items.IRON_INGOT))
            helper.fail("Uninserted compensation was not preserved");
        var fuel = com.createtiers.foundation.utility.TierInventoryScan.extractOne(rejected,
                ItemStackHandler::getSlots, ItemStackHandler::getStackInSlot,
                (inv, slot, count) -> inv.extractItem(slot, count, true),
                (inv, slot, count) -> inv.extractItem(slot, count, false),
                stack -> stack.is(Items.GUNPOWDER),
                com.createtiers.foundation.utility.TierInventoryScan.newBudget(), false,
                (slot, stack) -> { throw new AssertionError("Unexpected fuel mutation"); });
        if (!fuel.isEmpty()) helper.fail("Oversized inventory returned unverified fuel");

        var fuelStock = new ItemStackHandler(2);
        fuelStock.setStackInSlot(1, new ItemStack(Items.GUNPOWDER, 3));
        fuel = com.createtiers.foundation.utility.TierInventoryScan.extractOne(fuelStock,
                ItemStackHandler::getSlots, ItemStackHandler::getStackInSlot,
                (inv, slot, count) -> inv.extractItem(slot, count, true),
                (inv, slot, count) -> inv.extractItem(slot, count, false),
                stack -> stack.is(Items.GUNPOWDER),
                com.createtiers.foundation.utility.TierInventoryScan.newBudget(), false,
                (slot, stack) -> { throw new AssertionError("Unexpected fuel mutation"); });
        if (!fuel.is(Items.GUNPOWDER) || fuel.getCount() != 1 || fuelStock.getStackInSlot(1).getCount() != 2)
            helper.fail("Bounded native fuel lookup did not extract exactly one item");

        var payment = new TierSchematicPayment();
        payment.begin();
        payment.requirements(new ItemRequirement(java.util.List.of(demand)));
        if (payment.reserve(demand, java.util.List.of(virtual)) || !payment.unsupported()
                || !payment.paid().isEmpty())
            helper.fail("Oversized inventory was not rejected without payment");

        // Charge empty slots and denied simulations while keeping the backing storage constant.
        final int size = 131072;
        var sparse = new ItemStackHandler(1) {
            int reads, simulations;
            final ItemStack iron = new ItemStack(Items.IRON_INGOT);
            @Override public int getSlots() { return size; }
            @Override public ItemStack getStackInSlot(int slot) {
                reads++;
                return slot == size - 1 || slot % 1024 == 0 ? iron : ItemStack.EMPTY;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (!simulate) throw new AssertionError("Discovery consumed stock");
                simulations++;
                return slot == size - 1 ? iron.copy() : ItemStack.EMPTY;
            }
        };
        payment.begin();
        payment.requirements(new ItemRequirement(java.util.List.of(demand)));
        var runtime = Runtime.getRuntime();
        long heap = runtime.totalMemory() - runtime.freeMemory();
        long start = System.nanoTime();
        boolean found = payment.reserve(demand, java.util.List.of(sparse, sparse));
        long nanos = System.nanoTime() - start;
        long heapDelta = runtime.totalMemory() - runtime.freeMemory() - heap;
        if (!found || payment.unsupported() || sparse.reads != size || sparse.simulations != size / 1024 + 1
                || !payment.paid().isEmpty() || sparse.iron.getCount() != 1)
            helper.fail("Sparse discovery skipped stock, repeated work or consumed payment");
        System.out.println("CT_SPARSE_DISCOVERY:slots=" + sparse.reads + " simulations=" + sparse.simulations
                + " elapsed_ns=" + nanos + " heap_delta_bytes=" + heapDelta);

        var ordinary = new ItemStackHandler(2);
        ordinary.setStackInSlot(1, new ItemStack(Items.IRON_INGOT));
        var two = new ItemRequirement.StackRequirement(new ItemStack(Items.IRON_INGOT, 2),
                ItemRequirement.ItemUseType.CONSUME);
        payment.begin();
        payment.requirements(new ItemRequirement(java.util.List.of(two)));
        if (payment.reserve(two, java.util.List.of(ordinary, ordinary)) || payment.unsupported())
            helper.fail("Aliased inventory was double-counted or incorrectly rejected as unsupported");
        payment.begin();
        payment.requirements(new ItemRequirement(java.util.List.of(demand)));
        if (!payment.reserve(demand, java.util.List.of(ordinary)))
            helper.fail("Ordinary inventory no longer supports exact payment");
    }

    static void verifyBlockedRollback(GameTestHelper helper, SchematicannonBlockEntity cannon) {
        verifyRollback(helper, cannon, true);
    }

    private static void verifyRollback(GameTestHelper helper, SchematicannonBlockEntity cannon, boolean denyInsertion) {
        var handler = new ItemStackHandler(2) {
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (!simulate && slot == 1) return ItemStack.EMPTY;
                return super.extractItem(slot, amount, simulate);
            }

            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return denyInsertion ? stack : super.insertItem(slot, stack, simulate);
            }
        };
        ItemStack tool = new ItemStack(Items.IRON_PICKAXE);
        tool.setDamageValue(4);
        handler.setStackInSlot(0, tool.copy());
        handler.setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 64));
        var wear = new ItemRequirement.StackRequirement(tool.copy(), ItemRequirement.ItemUseType.DAMAGE);
        var consume = new ItemRequirement.StackRequirement(new ItemStack(Items.IRON_INGOT),
                ItemRequirement.ItemUseType.CONSUME);
        var payment = new TierSchematicPayment();
        payment.begin();
        payment.requirements(new ItemRequirement(java.util.List.of(wear, consume)));
        if (!payment.reserve(wear, java.util.List.of(handler))
                || !payment.reserve(consume, java.util.List.of(handler)))
            helper.fail("Rollback fixture failed to simulate both requirements");
        boolean consumed = payment.consume(wear, cannon);
        if (payment.awaitingJournal()) {
            payment.awaitAdmissionForTest();
            // A hopper takes half the stock while the original intent is pending.
            handler.setStackInSlot(1, new ItemStack(Items.IRON_INGOT, 32));
            payment.begin();
            payment.requirements(new ItemRequirement(java.util.List.of(wear, consume)));
            if (!payment.reserve(wear, java.util.List.of(handler))
                    || !payment.reserve(consume, java.util.List.of(handler))
                    || payment.consume(wear, cannon) || !payment.awaitingJournal()
                    || !ItemStack.matches(handler.getStackInSlot(0), tool)
                    || handler.getStackInSlot(1).getCount() != 32)
                helper.fail("Changed source inventory reused stale durable evidence");
            payment.awaitAdmissionForTest();
            payment.begin();
            payment.requirements(new ItemRequirement(java.util.List.of(wear, consume)));
            if (!payment.reserve(wear, java.util.List.of(handler))
                    || !payment.reserve(consume, java.util.List.of(handler)))
                helper.fail("Rollback fixture could not revalidate its admitted plan");
            consumed = payment.consume(wear, cannon);
        }
        if (consumed || !payment.failed() || !payment.paid().isEmpty()
                || !(denyInsertion ? handler.getStackInSlot(0).isEmpty() : ItemStack.matches(handler.getStackInSlot(0), tool))
                || !handler.getStackInSlot(1).is(Items.IRON_INGOT))
            helper.fail("Failed real extraction did not roll back the original undamaged tool");
    }

    static String bookData(ItemStack book, ServerLevel level) {
        var content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        if (content == null) return "";
        return content.pages().stream().map(page -> net.minecraft.network.chat.Component.Serializer.toJson(
                page.raw(), level.registryAccess())).collect(java.util.stream.Collectors.joining("\n"));
    }
}
