package com.createtiers.gametest;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierMaterialChecklistAccess;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.createtiers.foundation.utility.BeltPulleySourcePolicy;
import com.createtiers.foundation.utility.TierSchematicBelts;
import com.createtiers.foundation.utility.TierMaterialAllocation;
import com.createtiers.foundation.utility.TierSchematicEscrowData;
import com.createtiers.foundation.utility.TierSchematicWrite;
import com.createtiers.api.TierStagedBeltAccess;
import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.createtiers.foundation.utility.EscrowRecoveryGameTest;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Exercises the deployed blueprint, native cannon tick, real adjacent inventories and flight placement. */
final class SchematicCannonGameTestSupport {
    private final GameTestHelper helper;
    private final Tier firstTier;
    private final Tier secondTier;
    private final ItemStack first;
    private final ItemStack second;
    private final ItemStack intrinsic;
    private final ItemStack plain = AllBlocks.SHAFT.asStack();
    private final ItemStack connector = AllItems.BELT_CONNECTOR.asStack();
    private final ItemStack gearbox;
    private SchematicannonBlockEntity cannon;
    private SchematicCannonPlatform.Deployed blueprint;
    private final ChestBlockEntity chest;
    private final ChestBlockEntity other;

    static void run(GameTestHelper helper, Tier firstTier, ItemStack intrinsic) {
        new SchematicCannonGameTestSupport(helper, firstTier, intrinsic).startExternalCompletion(false);
    }

    private SchematicCannonGameTestSupport(GameTestHelper helper, Tier firstTier, ItemStack intrinsic) {
        this.helper = helper;
        this.firstTier = firstTier;
        this.intrinsic = intrinsic;
        ResourceLocation id = ResourceLocation.tryParse("createtiers:gametest_schematic_other_tier");
        Tier tier = TierRegistry.get(id);
        if (tier == null) {
            TierRegistry.unfreeze();
            try { tier = TierRegistry.register(id,
                    new Tier("gametest_schematic_other_tier", firstTier.getMaxRPM(), firstTier.getMaxSU())); }
            finally { TierRegistry.freeze(); }
        }
        this.secondTier = tier;
        GameTestSupport.ensureUpgradeFor(AllBlocks.SHAFT.get(), secondTier);
        GameTestSupport.ensureUpgradeFor(AllBlocks.GEARBOX.get(), firstTier);
        this.first = TierUpgradeItemData.upgradedCopy(plain, firstTier);
        this.second = TierUpgradeItemData.upgradedCopy(plain, secondTier);
        this.gearbox = TierUpgradeItemData.upgradedCopy(AllItems.VERTICAL_GEARBOX.asStack(), firstTier);
        // Keep falling water from adjacent or previously run fixtures out of
        // the flight paths. Even a transient fluid change must abort a shot.
        for (BlockPos pos : BlockPos.betweenClosed(at(0, 3, 0), at(8, 3, 6)))
            helper.getLevel().setBlock(pos, Blocks.GLASS.defaultBlockState(), 3);
        BlockPos cannonPos = at(7, 1, 4);
        helper.getLevel().setBlock(cannonPos, AllBlocks.SCHEMATICANNON.getDefaultState(), 3);
        cannon = (SchematicannonBlockEntity) helper.getLevel().getBlockEntity(cannonPos);
        helper.getLevel().setBlock(cannonPos.north(), Blocks.CHEST.defaultBlockState(), 3);
        helper.getLevel().setBlock(cannonPos.east(), Blocks.CHEST.defaultBlockState(), 3);
        chest = (ChestBlockEntity) helper.getLevel().getBlockEntity(cannonPos.north());
        other = (ChestBlockEntity) helper.getLevel().getBlockEntity(cannonPos.east());
        cannon.inventory.setStackInSlot(4, new ItemStack(Items.GUNPOWDER, 16));
        cannon.replaceMode = 2;
        cannon.skipMissing = false;
        cannon.findInventories();
        require(!cannon.hasCreativeCrate && cannon.attachedInventories.size() == 2, "Expected two survival inventories");
    }

    private BlockPos at(int x, int y, int z) {
        return helper.absolutePos(new BlockPos(x, y, z));
    }

    private static ItemStack tool(int damage) {
        ItemStack stack = new ItemStack(Items.IRON_PICKAXE);
        stack.setDamageValue(damage);
        return stack;
    }

    private static ItemRequirement addonCosts(boolean reversed) {
        var broad = new ItemRequirement.StackRequirement(tool(0), ItemRequirement.ItemUseType.CONSUME);
        var strict = new ItemRequirement.StrictNbtStackRequirement(tool(1), ItemRequirement.ItemUseType.CONSUME);
        var wear = new ItemRequirement.StackRequirement(tool(2), ItemRequirement.ItemUseType.DAMAGE) {
            @Override public boolean matches(ItemStack stack) {
                return stack.is(Items.IRON_PICKAXE) && stack.getDamageValue() == 2;
            }
        };
        return new ItemRequirement(reversed ? java.util.List.of(wear, strict, broad)
                : java.util.List.of(broad, strict, wear));
    }

    private void verifyAllocationOrders() {
        for (boolean reverseRequirements : new boolean[]{false, true}) {
            for (boolean reverseSlots : new boolean[]{false, true}) {
                ItemRequirement requirement = addonCosts(reverseRequirements);
                java.util.List<ItemStack> stock = reverseSlots
                        ? java.util.List.of(tool(0), tool(1), tool(2))
                        : java.util.List.of(tool(2), tool(1), tool(0));
                var demands = TierMaterialAllocation.demands(requirement.getRequiredItems());
                require(TierMaterialAllocation.allocate(demands, stock).complete(demands),
                        "Overlapping addon predicates depend on requirement or slot order");
                MaterialChecklist checklist = new MaterialChecklist();
                checklist.require(requirement);
                stock.forEach(checklist::collect);
                var materialRows = ((TierMaterialChecklistAccess) checklist).createtiers$materials().rows();
                require(materialRows.size() == 3 && materialRows.stream().allMatch(row -> row.missing() == 0),
                        "Checklist and complete-shot allocation disagree");
                require(ClipboardEntry.readAll(checklist.createWrittenClipboard()).stream()
                                .flatMap(java.util.Collection::stream).allMatch(entry -> entry.checked),
                        "Clipboard falsely reports a payable addon requirement as missing");
                require(SchematicCannonPlatform.bookData(checklist.createWrittenBook(), helper.getLevel())
                                .contains("createtiers.schematic.material.uses"),
                        "Written book omitted a durability requirement");
            }
        }
    }

    private void verifyChecklistPreparation() {
        MaterialChecklist checklist = new MaterialChecklist();
        var materials = ((TierMaterialChecklistAccess) checklist).createtiers$materials();
        java.util.concurrent.atomic.AtomicInteger matches = new java.util.concurrent.atomic.AtomicInteger();
        // Fresh addon predicate per block: equal display stacks do not prove
        // matching semantics. Exercise the actual Create checklist mixin.
        for (int i = 0; i < 50_000; i++) {
            var cost = new ItemRequirement.StackRequirement(new ItemStack(Items.IRON_INGOT),
                    ItemRequirement.ItemUseType.CONSUME) {
                @Override public boolean matches(ItemStack candidate) {
                    matches.incrementAndGet();
                    return candidate.is(Items.IRON_INGOT);
                }
            };
            checklist.require(new ItemRequirement(java.util.List.of(cost)));
        }
        require(materials.preparationUnsupported() && !materials.supported()
                        && materials.preparationWork() < 1000 && materials.rows().isEmpty()
                        && matches.get() == 0,
                "50,000 nonmergeable addon costs exceeded bounded preparation");
        require(SchematicCannonPlatform.bookData(checklist.createWrittenBook(), helper.getLevel())
                        .contains("createtiers.schematic.unsupported_allocation"),
                "Over-budget book did not explicitly refuse allocation");
        var entries = ClipboardEntry.readAll(checklist.createWrittenClipboard()).stream()
                .flatMap(java.util.Collection::stream).toList();
        require(entries.size() == 1 && !entries.get(0).checked,
                "Over-budget clipboard emitted unchecked or falsely payable costs");

        // A large ordinary repeated cost still aggregates; the limit applies
        // to preparation work and distinct output rows, not material quantity.
        checklist = new MaterialChecklist();
        materials = ((TierMaterialChecklistAccess) checklist).createtiers$materials();
        for (int i = 0; i < 50_000; i++)
            checklist.require(new ItemRequirement(java.util.List.of(new ItemRequirement.StackRequirement(
                    new ItemStack(Items.IRON_INGOT), ItemRequirement.ItemUseType.CONSUME))));
        var rows = materials.rows();
        require(materials.supported() && rows.size() == 1 && rows.get(0).required() == 50_000
                        && materials.preparationWork() < 200_000,
                "Safely mergeable repeated costs did not aggregate by semantic key");

        checklist = new MaterialChecklist();
        materials = ((TierMaterialChecklistAccess) checklist).createtiers$materials();
        for (int i = 0; i < 100; i++)
            for (int variant : new int[]{1, 2})
                checklist.require(new ItemRequirement(java.util.List.of(new ItemRequirement.StrictNbtStackRequirement(
                        tool(variant), ItemRequirement.ItemUseType.CONSUME))));
        rows = materials.rows();
        require(rows.size() == 2 && rows.stream().allMatch(row -> row.required() == 100),
                "Strict predicates merged different NBT/component variants");
    }

    private void startExternalCompletion(boolean removeStock) {
        BlockPos source = at(1, 1, 3), target = at(2, 1, 3);
        helper.getLevel().setBlock(source, Blocks.STONE.defaultBlockState(), 3);
        chest.setItem(0, new ItemStack(Items.STONE));
        int tickets = EscrowRecoveryGameTest.livePayments(helper.getLevel());
        deploy(source, new Vec3i(1, 1, 1), target, () -> {
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> "createtiersJournalPending".equals(cannon.statusMsg), 100, "journal admission", () -> {
                require(cannon.missingItem == null, "Journal wait advertised a missing item");
                require(EscrowRecoveryGameTest.livePayments(helper.getLevel()) == tickets + 1,
                        "Expected one outstanding journal payment");
                Runnable complete = () -> completeExternally(source, target, tickets, removeStock);
                if (removeStock) {
                    chest.clearContent();
                    await(() -> missing(new ItemStack(Items.STONE)), 100, "stock removed during admission", complete);
                } else {
                    complete.run();
                }
            });
        });
    }

    private void completeExternally(BlockPos source, BlockPos target, int tickets, boolean removeStock) {
        helper.getLevel().setBlock(target, Blocks.STONE.defaultBlockState(), 3);
        await(this::finished, 60, "advance past externally completed target", () -> {
            require(cannon.missingItem == null, "Skipped target retained missing stock");
            require(removeStock ? chest.isEmpty() : chest.getItem(0).is(Items.STONE) && chest.getItem(0).getCount() == 1,
                    "Skipped target consumed payment");
            require(EscrowRecoveryGameTest.livePayments(helper.getLevel()) == tickets,
                    "Skipped target leaked its prepared payment");
            chest.clearContent();
            helper.getLevel().setBlock(source, Blocks.AIR.defaultBlockState(), 3);
            helper.getLevel().setBlock(target, Blocks.AIR.defaultBlockState(), 3);
            if (removeStock) startAddonPayment();
            else startExternalCompletion(true);
        });
    }

    private void startAddonPayment() {
        com.createtiers.foundation.utility.EscrowRecoveryGameTest.run(helper.getLevel(), cannon.getBlockPos().above(6));
        verifyChecklistPreparation();
        verifyAllocationOrders();
        SchematicCannonPlatform.verifyRollback(helper, cannon);
        // The registration is only made by this native test, not by production init.
        // Two ordinary vanilla fixture blocks expose real addon-style requirements
        // in opposite orders to the schematic printer and cannon.
        SchematicRequirementRegistries.BLOCKS.registerProvider(block ->
                block == Blocks.CUT_RED_SANDSTONE ? (state, be) -> addonCosts(false)
                        : block == Blocks.CHISELED_RED_SANDSTONE ? (state, be) -> addonCosts(true)
                        : block == Blocks.SMOOTH_SANDSTONE ? (state, be) -> stressCosts() : null);
        startStressPayment();
    }

    private static ItemStack nearlyWorn() {
        ItemStack stack = tool(0);
        stack.setDamageValue(stack.getMaxDamage() - 1);
        return stack;
    }

    private static ItemRequirement stressCosts() {
        return new ItemRequirement(java.util.List.of(
                new ItemRequirement.StackRequirement(counted(nearlyWorn(), 17), ItemRequirement.ItemUseType.CONSUME),
                new ItemRequirement.StackRequirement(counted(nearlyWorn(), 34), ItemRequirement.ItemUseType.DAMAGE)));
    }

    private void verifyGroupedWork() {
        var demands = TierMaterialAllocation.demands(stressCosts().getRequiredItems());
        var stock = java.util.stream.IntStream.range(0, 32).mapToObj(i -> nearlyWorn()).toList();
        var plan = TierMaterialAllocation.allocate(demands, stock);
        require(plan.supported() && !plan.complete(demands) && plan.total() == 49
                        && plan.groups() == 1 && plan.explored() <= 65 && plan.work() < 100_000,
                "32 identical nearly worn tools must not enumerate physical-slot permutations: " + plan);
        var hugeDemands = java.util.Collections.nCopies(1600, demands.get(0));
        var hugeStock = java.util.Collections.nCopies(1600, nearlyWorn());
        var unsupported = TierMaterialAllocation.allocate(hugeDemands, hugeStock);
        require(!unsupported.supported() && !unsupported.complete(hugeDemands)
                        && unsupported.total() == 0 && unsupported.assigned().length == 0,
                "An exhausted work budget advertised an unverified payment");
    }

    private void startStressPayment() {
        verifyGroupedWork();
        chest.clearContent();
        other.clearContent();
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, nearlyWorn());
        for (int i = 0; i < 32 - chest.getContainerSize(); i++) other.setItem(i, nearlyWorn());
        BlockPos source = at(1, 1, 3), target = at(2, 1, 3);
        helper.getLevel().setBlock(source, Blocks.SMOOTH_SANDSTONE.defaultBlockState(), 3);
        deploy(source, new Vec3i(1, 1, 1), target, () -> {
            var materials = ((TierMaterialChecklistAccess) cannon.checklist).createtiers$materials();
            var rows = materials.rows();
            require(rows.size() == 2 && rows.stream().mapToInt(r -> r.available()).sum() == 49,
                    "Stress checklist did not compute the bounded exact partial allocation");
            require(ClipboardEntry.readAll(cannon.checklist.createWrittenClipboard()).stream()
                            .flatMap(java.util.Collection::stream).anyMatch(entry -> !entry.checked),
                    "Stress clipboard falsely reported all mixed costs paid");
            require(SchematicCannonPlatform.bookData(cannon.checklist.createWrittenBook(), helper.getLevel())
                            .contains("createtiers.schematic.material.uses"),
                    "Stress material book omitted durability");
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> cannon.state == SchematicannonBlockEntity.State.PAUSED && cannon.missingItem != null,
                    100, "bounded insufficient 32-tool cannon payment", () -> {
                        require(helper.getLevel().isEmptyBlock(target) && countNearlyWorn() == 32,
                                "Insufficient mixed stress payment mutated stock or target");
                        int next = 32 - chest.getContainerSize();
                        other.setItem(next, nearlyWorn());
                        other.setItem(next + 1, nearlyWorn());
                        cannon.updateChecklist();
                        require(materials.rows().stream().allMatch(r -> r.missing() == 0),
                                "Stress checklist rejected the now-sufficient 34-tool stock");
                        await(this::finished, 140, "bounded sufficient 34-tool cannon payment", () -> {
                            require(helper.getLevel().getBlockState(target).is(Blocks.SMOOTH_SANDSTONE)
                                            && countNearlyWorn() == 0,
                                    "Stress payment failed to consume or wear the correct tools");
                            chest.clearContent();
                            other.clearContent();
                            helper.getLevel().setBlock(source, Blocks.AIR.defaultBlockState(), 3);
                            helper.getLevel().setBlock(target, Blocks.AIR.defaultBlockState(), 3);
                            startAddonOrder(false);
                        });
                    });
        });
    }

    private int countNearlyWorn() {
        int total = 0;
        ItemStack expected = nearlyWorn();
        for (ChestBlockEntity inv : new ChestBlockEntity[]{chest, other})
            for (int i = 0; i < inv.getContainerSize(); i++)
                if (ItemStack.matches(expected, inv.getItem(i))) total++;
        return total;
    }

    private void startAddonOrder(boolean reverse) {
        chest.clearContent();
        other.clearContent();
        BlockPos source = at(1, 1, 3), target = at(reverse ? 3 : 2, 1, 3);
        Block fixture = reverse ? Blocks.CHISELED_RED_SANDSTONE : Blocks.CUT_RED_SANDSTONE;
        helper.getLevel().setBlock(source, fixture.defaultBlockState(), 3);
        // One slot matches the broad consume and strict consume, the other
        // matches consume and damage. Independent simulations cannot spend both.
        chest.setItem(reverse ? 1 : 0, tool(1));
        chest.setItem(reverse ? 0 : 1, tool(2));
        deploy(source, new Vec3i(1, 1, 1), target, () -> {
            var materials = ((TierMaterialChecklistAccess) cannon.checklist).createtiers$materials();
            require(materials.rows().stream().anyMatch(row -> row.missing() > 0),
                    "Checklist double-counted a tool needed for consumption and durability");
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> cannon.state == SchematicannonBlockEntity.State.PAUSED && cannon.missingItem != null,
                    100, "mixed addon shot must reject insufficient tools", () -> {
                        require(helper.getLevel().isEmptyBlock(target)
                                        && chest.getItem(reverse ? 1 : 0).getDamageValue() == 1
                                        && chest.getItem(reverse ? 0 : 1).getDamageValue() == 2
                                        && !chest.getItem(0).isEmpty() && !chest.getItem(1).isEmpty(),
                                "Mixed unpaid shot mutated inventory or world");
                        other.setItem(0, tool(0));
                        cannon.updateChecklist();
                        require(materials.rows().stream().allMatch(row -> row.missing() == 0),
                                "Checklist rejects the same now-payable addon inventory");
                        await(this::finished, 140, "mixed addon shot with enough tools", () -> {
                            require(helper.getLevel().getBlockState(target).is(fixture),
                                    "Payable mixed addon shot did not place");
                            require(chest.getItem(reverse ? 1 : 0).isEmpty()
                                            && other.getItem(0).isEmpty()
                                            && chest.getItem(reverse ? 0 : 1).is(Items.IRON_PICKAXE)
                                            && chest.getItem(reverse ? 0 : 1).getDamageValue() == 3,
                                    "Mixed addon shot consumed the wrong tool or applied incorrect wear");
                            if (reverse) {
                                chest.clearContent();
                                other.clearContent();
                                helper.getLevel().setBlock(source, Blocks.AIR.defaultBlockState(), 3);
                                startShafts();
                            } else startAddonOrder(true);
                        });
                    });
        });
    }

    private void startFailedBelt(BlockPos source) {
        chest.clearContent();
        other.clearContent();
        chest.setItem(0, counted(first, 2));
        chest.setItem(1, second.copy());
        chest.setItem(2, intrinsic.copy());
        chest.setItem(3, connector.copy());
        BlockPos target = at(1, 1, 6);
        deploy(source, new Vec3i(5, 1, 1), target, () -> {
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> cannon.flyingBlocks.stream().anyMatch(LaunchedItem.ForBelt.class::isInstance),
                    120, "paid belt before destination changes", () -> {
                        require(count(first) == 0 && count(second) == 0 && count(intrinsic) == 0
                                        && count(connector) == 0,
                                "Failed-flight fixture did not actually collect the complete payment");
                        helper.getLevel().setBlock(target.east(2), Blocks.BEDROCK.defaultBlockState(), 3);
                        LaunchedItem restored = SchematicCannonPlatform.roundTrip(cannon.flyingBlocks.get(0), helper.getLevel());
                        // Exercise the actual flight update against an unloaded
                        // destination, then reload its persisted state at the original target.
                        BlockPos loadedTarget = restored.target;
                        int remaining = restored.ticksRemaining;
                        restored.target = loadedTarget.offset(16000, 0, 16000);
                        restored.ticksRemaining = 0;
                        require(!helper.getLevel().isLoaded(restored.target)
                                        && !restored.update(helper.getLevel()),
                                "Unloaded paid flight was incorrectly completed");
                        restored = SchematicCannonPlatform.roundTrip(restored, helper.getLevel());
                        restored.target = loadedTarget;
                        restored.ticksRemaining = remaining;
                        cannon.flyingBlocks.set(0, restored);
                        await(() -> cannon.flyingBlocks.isEmpty() && "schematicErrored".equals(cannon.statusMsg),
                                120, "changed destination must refund rather than vanish", () -> {
                                    for (int i = 0; i < 5; i++)
                                        require(i == 2 ? helper.getLevel().getBlockState(target.east(i)).is(Blocks.BEDROCK)
                                                        : helper.getLevel().isEmptyBlock(target.east(i)),
                                                "Failed flight modified the changed destination or left an unpaid partial belt");
                                    assertRefunds();
                                    helper.runAfterDelay(3, () -> {
                                        assertRefunds();
                                        startRemovedCannonBelt(source, false, false);
                                    });
                                });
                    });
        });
    }

    private boolean isBeltReceipt(ItemStack stack) {
        return sameMaterial(first, stack) || sameMaterial(second, stack)
                || sameMaterial(intrinsic, stack) || sameMaterial(connector, stack);
    }

    private void clearRecoveryDrops(BlockPos pos) {
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4)).stream()
                .filter(e -> isBeltReceipt(e.getItem()) || ItemStack.matches(tool(4), e.getItem()))
                .forEach(ItemEntity::discard);
    }

    private void recreateCannon(BlockPos pos) {
        helper.getLevel().setBlock(pos, AllBlocks.SCHEMATICANNON.getDefaultState(), 3);
        cannon = (SchematicannonBlockEntity) helper.getLevel().getBlockEntity(pos);
        cannon.inventory.setStackInSlot(4, new ItemStack(Items.GUNPOWDER, 16));
        cannon.replaceMode = 2;
        cannon.skipMissing = false;
        cannon.findInventories();
        require(cannon.attachedInventories.size() == 2, "Replacement cannon lost its survival inventories");
    }

    /** Test both a pending unloaded flight and a flight whose refund is already refused. */
    private void startRemovedCannonBelt(BlockPos source, boolean recovering, boolean handoff) {
        var level = helper.getLevel();
        BlockPos cannonPos = cannon.getBlockPos();
        clearRecoveryDrops(cannonPos);
        chest.clearContent();
        other.clearContent();
        chest.setItem(0, counted(first, 2));
        chest.setItem(1, second.copy());
        chest.setItem(2, intrinsic.copy());
        chest.setItem(3, connector.copy());
        BlockPos target = at(1, 1, 6);
        level.setBlock(target.east(2), Blocks.AIR.defaultBlockState(), 3);
        deploy(source, new Vec3i(5, 1, 1), target, () -> {
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> cannon.flyingBlocks.stream().anyMatch(LaunchedItem.ForBelt.class::isInstance),
                    120, "paid belt before cannon removal", () -> {
                        require(count(first) == 0 && count(second) == 0 && count(intrinsic) == 0
                                        && count(connector) == 0,
                                "Removal fixture did not collect its full payment");
                        LaunchedItem flight = SchematicCannonPlatform.roundTrip(cannon.flyingBlocks.get(0), level);
                        cannon.flyingBlocks.set(0, flight);
                        flight.ticksRemaining = 0;
                        if (handoff) {
                            var belt = (LaunchedItem.ForBelt) flight;
                            EscrowRecoveryGameTest.attached(level, cannonPos.above(8), belt);
                            try (var gate = SchematicCannonPlatform.denyRecoverySpawns(level, cannonPos.above(8),
                                    stack -> stack.is(Items.EMERALD))) {
                                EscrowRecoveryGameTest.betweenBatches(level, cannonPos.above(8), belt, true);
                                require(gate.attempts() > 0, "Expected a denied attached receipt spawn");
                            }
                            level.setBlock(target.east(2), Blocks.BEDROCK.defaultBlockState(), 3);
                            EscrowRecoveryGameTest.removeDuringSpawn(level, cannonPos, belt);
                            recreateCannon(cannonPos);
                            assertRefunds();
                            SchematicCannonPlatform.reloadRecovery(level);
                            TierSchematicEscrowData.tick(level);
                            assertRefunds();
                            startPartialRollback(source, PartialRollback.OWNED);
                            return;
                        }
                        try (var gate = SchematicCannonPlatform.denyRecoverySpawns(level, cannonPos,
                                s -> isBeltReceipt(s) || ItemStack.matches(tool(4), s))) {
                            if (recovering) {
                                level.setBlock(target.east(2), Blocks.BEDROCK.defaultBlockState(), 3);
                                require(!flight.update(level) && gate.attempts() > 0,
                                        "Expected an actual denied refund before cannon replacement");
                                // Replacement rather than a player break exercises the same lifecycle hook.
                                require(level.setBlock(cannonPos, Blocks.STONE.defaultBlockState(), 3),
                                        "Failed to replace the cannon");
                            } else {
                                flight.target = flight.target.offset(16000, 0, 16000);
                                require(!level.isLoaded(flight.target) && !flight.update(level),
                                        "Expected a pending unloaded paid flight");
                                SchematicCannonPlatform.verifyBlockedRollback(helper, cannon);
                                require(level.destroyBlock(cannonPos, true), "Failed to break the cannon");
                            }
                            require(TierSchematicEscrowData.get(level).pendingAt(cannonPos) == (recovering ? 1 : 2),
                                    "Cannon removal did not transfer all escrow to its dimension");
                            SchematicCannonPlatform.reloadRecovery(level);
                            TierSchematicEscrowData.tick(level);
                            require(gate.attempts() > 0
                                            && TierSchematicEscrowData.get(level).pendingAt(cannonPos) == (recovering ? 1 : 2),
                                    "Denied item spawns or serialization lost detached receipts");
                            require(level.getEntitiesOfClass(ItemEntity.class, new AABB(cannonPos).inflate(4)).stream()
                                            .noneMatch(e -> isBeltReceipt(e.getItem()) || ItemStack.matches(tool(4), e.getItem())),
                                    "Denied recovery incorrectly delivered an item");
                            // A new owner at the same position must not acquire or
                            // change the old flight's status when recovery resumes.
                            recreateCannon(cannonPos);
                            String status = cannon.statusMsg;
                            gate.close();
                            TierSchematicEscrowData.tick(level);
                            require(TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 0,
                                    "Detached receipt queue did not resume after the spawn denial ended");
                            require(status.equals(cannon.statusMsg), "Old escrow changed the replacement cannon");
                            assertRefunds();
                            require(rollbackToolDrops(cannonPos) == (recovering ? 0 : 1),
                                    "Rollback escrow did not return exactly one original undamaged tool");
                            SchematicCannonPlatform.reloadRecovery(level);
                            TierSchematicEscrowData.tick(level);
                            assertRefunds();
                            require(rollbackToolDrops(cannonPos) == (recovering ? 0 : 1)
                                            && TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 0,
                                    "Save/reload replayed an already delivered receipt");
                            for (int i = 0; i < 5; i++)
                                require(recovering && i == 2
                                                ? level.getBlockState(target.east(i)).is(Blocks.BEDROCK)
                                                : level.isEmptyBlock(target.east(i)),
                                        "Detached flight placed or modified a destination");
                        }
                        startRemovedCannonBelt(source, true, recovering);
                    });
        });
    }

    private enum PartialRollback { OWNED, REPLACED_BELT, REMOVED, REPLACED_BLOCK }

    private void startPartialRollback(BlockPos source, PartialRollback mode) {
        var level = helper.getLevel();
        BlockPos cannonPos = cannon.getBlockPos();
        clearRecoveryDrops(cannonPos);
        chest.clearContent();
        other.clearContent();
        chest.setItem(0, counted(first, 2));
        chest.setItem(1, second.copy());
        chest.setItem(2, intrinsic.copy());
        chest.setItem(3, connector.copy());
        BlockPos target = at(1, 1, 6);
        for (int i = 0; i < 5; i++)
            level.setBlock(target.east(i), Blocks.AIR.defaultBlockState(), 3);
        deploy(source, new Vec3i(5, 1, 1), target, () -> {
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> cannon.flyingBlocks.stream().anyMatch(LaunchedItem.ForBelt.class::isInstance),
                    120, "fully paid partial-placement fixture", () -> {
                        var flight = (LaunchedItem.ForBelt) SchematicCannonPlatform.roundTrip(cannon.flyingBlocks.get(0), level);
                        cannon.flyingBlocks.set(0, flight);
                        require(count(first) == 0 && count(second) == 0 && count(intrinsic) == 0
                                        && count(connector) == 0,
                                "Partial rollback fixture did not collect full payment");
                        var journal = flight.data.getList("CreateTiersPaidPulleys", net.minecraft.nbt.Tag.TAG_COMPOUND);
                        BlockPos staged = flight.target;
                        BlockState stagedState = flight.state;
                        boolean start = stagedState.getValue(BeltBlock.PART) == BeltPart.START;
                        BlockPos next = BeltBlock.nextSegmentPosition(stagedState, staged, start);
                        ItemStack shaft = start ? first : second;
                        // Use the actual flight's production stage primitive.
                        // A newly appeared BE rejects the second write after the
                        // first paid pulley is already installed.
                        require(TierSchematicBelts.stageSegment(level, staged, stagedState, shaft,
                                        flight.casings[0], journal.getCompound(0), cannon::setChanged),
                                "Could not stage the first paid pulley");
                        // In the still-owned case stage a second paid pulley so
                        // recovery can wait for another outstanding position.
                        BlockPos obstruction;
                        int refused;
                        if (mode == PartialRollback.OWNED) {
                            BlockPos secondSource = source.east(start ? 1 : 3);
                            BlockState secondState = level.getBlockState(secondSource);
                            ItemStack secondShaft = BeltPulleySourcePolicy.sourceStack(level.getBlockEntity(secondSource));
                            require(TierSchematicBelts.stageSegment(level, next, secondState, secondShaft,
                                            flight.casings[1], journal.getCompound(1), cannon::setChanged),
                                    "Could not stage the second paid pulley");
                            obstruction = BeltBlock.nextSegmentPosition(secondState, next, start);
                            refused = 2;
                        } else {
                            obstruction = next;
                            refused = 1;
                        }
                        level.setBlock(obstruction, Blocks.CHEST.defaultBlockState(), 3);
                        require(!TierSchematicBelts.stageSegment(level, obstruction,
                                        stagedState.setValue(BeltBlock.PART, BeltPart.PULLEY), ItemStack.EMPTY,
                                        flight.casings[refused], journal.getCompound(refused), cannon::setChanged),
                                "Partial-write fixture did not reject the next write");
                        require(TierSchematicWrite.owns(level, staged, journal.getCompound(0)),
                                "Actual staged BE was not leased by its flight");
                        SchematicCannonPlatform.reloadBelt(level, staged);
                        require(TierSchematicWrite.owns(level, staged, journal.getCompound(0)),
                                "Placement ownership did not survive block-entity NBT reload");
                        if (mode == PartialRollback.OWNED) {
                            SchematicCannonPlatform.reloadBelt(level, next);
                            require(TierSchematicWrite.owns(level, next, journal.getCompound(1)),
                                    "Second placement lease did not survive block-entity reload");
                        }
                        int conflicts = TierSchematicEscrowData.get(level).conflictsAt(cannonPos);
                        require(level.destroyBlock(cannonPos, true), "Could not detach a partially staged flight");
                        require(TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 1,
                                "Partial failed flight was not queued for deferred rollback");
                        SchematicCannonPlatform.reloadRecovery(level);

                        if (mode == PartialRollback.OWNED) {
                            verifyDeferredOwnedRollback(source, cannonPos, staged, next, obstruction, journal, conflicts);
                            return;
                        } else {
                            // An external break may have recovered paid shaft
                            // materials. Even the original AIR state is ambiguous.
                            require(level.destroyBlock(staged, true), "Could not externally remove staged pulley");
                            if (mode == PartialRollback.REPLACED_BELT) {
                                level.setBlock(next, Blocks.AIR.defaultBlockState(), 3);
                                placeShaft(staged, plain);
                                placeShaft(next, plain);
                                BeltConnectorItem.createBelts(level, start ? staged : next, start ? next : staged);
                                BeltBlock.initBelt(level, start ? staged : next);
                                require(level.getBlockState(staged) == stagedState
                                                && level.getBlockEntity(staged) instanceof TierStagedBeltAccess replacement
                                                && replacement.createtiers$placementOwner() == null,
                                        "Replacement belt must be unrelated but have the same block state");
                            } else if (mode == PartialRollback.REPLACED_BLOCK) {
                                level.setBlock(staged, Blocks.STONE.defaultBlockState(), 3);
                            }
                            BlockState external = level.getBlockState(staged);
                            BlockState externalNeighbor = level.getBlockState(next);
                            var externalEntity = level.getBlockEntity(staged);
                            var before = receiptCounts(cannonPos);
                            SchematicCannonPlatform.reloadRecovery(level);
                            TierSchematicEscrowData.tick(level);
                            require(level.getBlockState(staged) == external
                                            && level.getBlockState(next) == externalNeighbor
                                            && level.getBlockEntity(staged) == externalEntity,
                                    "Deferred rollback removed an unrelated replacement");
                            require(TierSchematicEscrowData.get(level).conflictsAt(cannonPos) == conflicts + 1
                                            && before.equals(receiptCounts(cannonPos)),
                                    "Ownership conflict paid twice or discarded its durable escrow");
                            SchematicCannonPlatform.reloadRecovery(level);
                            TierSchematicEscrowData.tick(level);
                            require(TierSchematicEscrowData.get(level).conflictsAt(cannonPos) == conflicts + 1
                                            && before.equals(receiptCounts(cannonPos)),
                                    "Quarantined conflict replayed after save/reload");
                        }
                        require(TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 0,
                                "Completed/conflicted rollback remained in automatic recovery");
                        recreateCannon(cannonPos);
                        if (mode == PartialRollback.REPLACED_BLOCK) {
                            blueprint.cleanup();
                            GameTestSupport.succeed(helper, "schematic-attached-tier-payment-and-safe-data");
                        } else startPartialRollback(source, PartialRollback.values()[mode.ordinal() + 1]);
                    });
        });
    }

    private void verifyDeferredOwnedRollback(BlockPos source, BlockPos cannonPos, BlockPos staged,
            BlockPos second, BlockPos obstruction, net.minecraft.nbt.ListTag journal, int conflicts) {
        var level = helper.getLevel();
        BlockPos unavailable = second.offset(16000, 0, 16000);
        require(!level.isLoaded(unavailable), "Rollback denial fixture unexpectedly loaded");
        // Both leases are real, paid, installed block entities. Substitute an
        // unavailable position for the second journal write solely in this
        // fixture, so the first loaded incomplete belt gets ordinary ticks
        // while production rollback encounters its actual WAIT branch.
        SchematicCannonPlatform.relocateRecoveryPosition(level, cannonPos, second, unavailable);
        var before = receiptCounts(cannonPos);
        int drops = beltMaterialDropsNear(staged);
        TierSchematicEscrowData.tick(level);
        require(TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 1
                        && TierSchematicWrite.owns(level, staged, journal.getCompound(0))
                        && TierSchematicWrite.owns(level, second, journal.getCompound(1)),
                "Temporary rollback denial did not retain the staged writes");

        // Do not call the block entities' tick methods ourselves. Allow the
        // server's normal block-entity and dimension recovery ticks to run.
        helper.runAfterDelay(8, () -> {
            require(!level.isLoaded(unavailable)
                            && TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 1
                            && TierSchematicEscrowData.get(level).conflictsAt(cannonPos) == conflicts,
                    "Deferred rollback was removed or incorrectly quarantined while waiting");
            require(TierSchematicWrite.owns(level, staged, journal.getCompound(0))
                            && TierSchematicWrite.owns(level, second, journal.getCompound(1))
                            && level.getBlockEntity(staged) instanceof BeltBlockEntity firstBelt && firstBelt.beltLength == 0
                            && level.getBlockEntity(second) instanceof BeltBlockEntity secondBelt && secondBelt.beltLength == 0,
                    "Ordinary ticking destroyed or initialized a leased incomplete belt");
            require(before.equals(receiptCounts(cannonPos)) && drops == beltMaterialDropsNear(staged),
                    "Staged belt emitted materials before rollback");

            // Restore the actual journal coordinate, then also deny the first
            // refund so we exercise the persisted restored-write path.
            SchematicCannonPlatform.relocateRecoveryPosition(level, cannonPos, unavailable, second);
            try (var gate = SchematicCannonPlatform.denyRecoverySpawns(level, cannonPos, this::isBeltReceipt)) {
                TierSchematicEscrowData.tick(level);
                require(level.isEmptyBlock(staged) && level.isEmptyBlock(second)
                                && level.getBlockState(obstruction).is(Blocks.CHEST)
                                && gate.attempts() > 0
                                && TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 1,
                        "Owned writes were not restored before the delayed refund");
                require(drops == beltMaterialDropsNear(staged),
                        "Restoring the staged writes emitted automatic block drops");
                SchematicCannonPlatform.reloadRecovery(level);
                gate.close();
                TierSchematicEscrowData.tick(level);
            }
            require(TierSchematicEscrowData.get(level).pendingAt(cannonPos) == 0
                            && TierSchematicEscrowData.get(level).conflictsAt(cannonPos) == conflicts,
                    "Recoverable rollback produced a false ownership conflict");
            assertRefunds();
            SchematicCannonPlatform.reloadRecovery(level);
            TierSchematicEscrowData.tick(level);
            assertRefunds();
            recreateCannon(cannonPos);
            startPartialRollback(source, PartialRollback.REPLACED_BELT);
        });
    }

    private int beltMaterialDropsNear(BlockPos pos) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).stream()
                .map(ItemEntity::getItem)
                .filter(stack -> BeltPulleySourcePolicy.isShaftStack(stack) || stack.is(connector.getItem()))
                .mapToInt(ItemStack::getCount).sum();
    }

    private java.util.List<Integer> receiptCounts(BlockPos pos) {
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6));
        return java.util.List.of(first, second, intrinsic, connector).stream()
                .map(expected -> drops.stream().map(ItemEntity::getItem)
                        .filter(stack -> sameMaterial(expected, stack)).mapToInt(ItemStack::getCount).sum()).toList();
    }

    private long rollbackToolDrops(BlockPos pos) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4)).stream()
                .filter(e -> ItemStack.matches(tool(4), e.getItem())).count();
    }

    private void assertRefunds() {
        java.util.List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(cannon.getBlockPos()).inflate(4));
        for (ItemStack expected : java.util.List.of(counted(first, 2), second, intrinsic, connector)) {
            int recovered = drops.stream().map(ItemEntity::getItem)
                    .filter(s -> sameMaterial(expected, s)).mapToInt(ItemStack::getCount).sum();
            require(recovered == expected.getCount(), "Failed belt did not recover exactly once: " + expected);
        }
    }

    private void startShafts() {
        placeShaft(at(1, 1, 1), first);
        placeShaft(at(2, 1, 1), second);
        placeShaft(at(3, 1, 1), plain);
        BlockPos gearPos = at(4, 1, 1);
        helper.getLevel().setBlock(gearPos, AllBlocks.GEARBOX.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Y), 3);
        ((IAttachedTierBlockEntity) helper.getLevel().getBlockEntity(gearPos)).setAttachedTier(firstTier);
        chest.setItem(0, counted(plain, 3));
        chest.setItem(3, gearbox.copy());
        deploy(at(1, 1, 1), new Vec3i(4, 1, 1), at(1, 1, 4), () -> {
            assertChecklist(first, 1, 0);
            assertChecklist(second, 1, 0);
            assertChecklist(plain, 1, 1);
            assertChecklist(gearbox, 1, 1);
            String book = SchematicCannonPlatform.bookData(cannon.checklist.createWrittenBook(), helper.getLevel());
            require(book.contains(TierRegistry.getId(firstTier).toString())
                    && book.contains(TierRegistry.getId(secondTier).toString())
                    && book.contains("createtiers.schematic.material.plain"), "Written book merged distinct tier requirements");
            cannon.state = SchematicannonBlockEntity.State.RUNNING;
            await(() -> missing(first), 100, "plain shaft must not pay for the first tier", () -> {
                require(count(plain) == 3 && count(first) == 0 && helper.getLevel().isEmptyBlock(at(1, 1, 4)),
                        "Plain stock was consumed or an unpaid shaft was printed");
                chest.setItem(1, second.copy());
                helper.runAfterDelay(5, () -> {
                    require(missing(first) && count(second) == 1 && helper.getLevel().isEmptyBlock(at(1, 1, 4)),
                            "Wrong-tier stock paid for a different tier");
                    cannon.updateChecklist();
                    assertChecklist(first, 1, 0);
                    assertChecklist(second, 1, 1);
                    chest.setItem(2, first.copy());
                    await(this::finished, 220, "exact-tier shaft/alias print", () -> {
                        assertTier(at(1, 1, 4), firstTier);
                        assertTier(at(2, 1, 4), secondTier);
                        require(AllBlocks.SHAFT.has(helper.getLevel().getBlockState(at(3, 1, 4))),
                                "Plain shaft was not printed");
                        assertTier(at(3, 1, 4), null);
                        assertTier(at(4, 1, 4), firstTier);
                        require(count(first) == 0 && count(second) == 0 && count(plain) == 2 && count(gearbox) == 0,
                                "Survival shaft/alias print consumed an incorrect identity or quantity");
                        startBelt();
                    });
                });
            });
        });
    }

    private void startBelt() {
        chest.clearContent();
        other.clearContent();
        BlockPos origin = at(1, 1, 2);
        placeShaft(origin, first);
        placeShaft(origin.east(), intrinsic);
        placeShaft(origin.east(3), first);
        placeShaft(origin.east(4), second);
        BeltConnectorItem.createBelts(helper.getLevel(), origin, origin.east(4));
        helper.runAfterDelay(3, () -> {
            assertPulley(origin, first);
            assertPulley(origin.east(), intrinsic);
            assertPulley(origin.east(3), first);
            assertPulley(origin.east(4), second);
            chest.setItem(0, counted(plain, 5));
            chest.setItem(1, connector.copy());
            chest.setItem(2, intrinsic.copy());
            chest.setItem(3, first.copy());
            other.setItem(0, second.copy());
            BlockPos target = at(1, 1, 5);
            deploy(origin, new Vec3i(5, 1, 1), target, () -> {
                assertChecklist(first, 2, 1);
                assertChecklist(second, 1, 1);
                assertChecklist(intrinsic, 1, 1);
                assertChecklist(connector, 1, 1);
                cannon.state = SchematicannonBlockEntity.State.RUNNING;
                await(() -> missing(first), 120, "whole belt must wait for both matching pulleys", () -> {
                    for (int i = 0; i < 5; i++)
                        require(helper.getLevel().isEmptyBlock(target.east(i)), "Belt partially printed before full payment");
                    require(count(plain) == 5 && count(first) == 1 && count(second) == 1
                            && count(intrinsic) == 1 && count(connector) == 1, "Incomplete belt payment consumed stock");
                    // Exact required quantity is split across adjacent inventories;
                    // the extra identical shaft must remain unconsumed.
                    other.setItem(1, counted(first, 2));
                    await(() -> cannon.flyingBlocks.stream().anyMatch(LaunchedItem.ForBelt.class::isInstance),
                            120, "fully paid belt flight", () -> {
                        require(cannon.flyingBlocks.size() == 1, "Tiered belt must launch exactly one flight");
                        LaunchedItem.ForBelt flight = (LaunchedItem.ForBelt) cannon.flyingBlocks.get(0);
                        require(TierSchematicBelts.hasPayload(flight), "Paid flight lacks pulley data");
                        LaunchedItem restored = SchematicCannonPlatform.roundTrip(flight, helper.getLevel());
                        require(restored instanceof LaunchedItem.ForBelt b && TierSchematicBelts.hasPayload(b),
                                "Paid pulley identity did not survive flight serialization");
                        cannon.flyingBlocks.set(0, restored);
                        await(this::finished, 160, "restored mixed belt flight placement", () -> {
                            assertPulley(target, first);
                            assertPulley(target.east(), intrinsic);
                            assertPulley(target.east(3), first);
                            assertPulley(target.east(4), second);
                            require(AllBlocks.BELT.has(helper.getLevel().getBlockState(target.east(2)))
                                    && helper.getLevel().getBlockState(target.east(2)).getValue(BeltBlock.PART) == BeltPart.MIDDLE,
                                    "Middle belt acquired an unpaid pulley");
                            require(count(plain) == 5 && count(first) == 1 && count(second) == 0
                                    && count(intrinsic) == 0 && count(connector) == 0,
                                    "Belt consumed an incorrect shaft identity or quantity");
                            // Commit releases every lease, and native ticking
                            // remains enabled on the initialized complete chain.
                            helper.runAfterDelay(3, () -> {
                                for (int i = 0; i < 5; i++) {
                                    var entity = helper.getLevel().getBlockEntity(target.east(i));
                                    require(entity instanceof BeltBlockEntity belt && belt.beltLength == 5
                                                    && entity instanceof TierStagedBeltAccess access
                                                    && access.createtiers$placementOwner() == null,
                                            "Committed belt did not retain native initialization and release its lease");
                                }
                                startFailedBelt(origin);
                            });
                        });
                    });
                });
            });
        });
    }

    private void deploy(BlockPos source, Vec3i size, BlockPos target, Runnable ready) {
        // Native paper/checklist ticks can reopen the file after the initial
        // ready state. Retain it through the complete shot and any reloads.
        // A failed flight can leave an old blueprint in the input. Create
        // reopens it on the paper tick, so explicitly unload it before swapping.
        require(cannon.flyingBlocks.isEmpty(), "Cannot replace a blueprint during a paid flight");
        cannon.inventory.setStackInSlot(0, ItemStack.EMPTY);
        cannon.printer.resetSchematic();
        if (blueprint != null) blueprint.cleanup();
        blueprint = SchematicCannonPlatform.blueprint(helper.getLevel(), source, size, target);
        cannon.inventory.setStackInSlot(1, ItemStack.EMPTY);
        cannon.inventory.setStackInSlot(0, blueprint.stack());
        cannon.state = SchematicannonBlockEntity.State.RUNNING;
        await(() -> cannon.printer.isLoaded() && cannon.state == SchematicannonBlockEntity.State.PAUSED
                        && "ready".equals(cannon.statusMsg),
                100, "deployed blueprint initialization", () -> {
                    cannon.updateChecklist();
                    ready.run();
                });
    }

    private void assertChecklist(ItemStack expected, int required, int available) {
        var materials = ((TierMaterialChecklistAccess) cannon.checklist).createtiers$materials();
        var matching = materials.rows().stream().filter(row -> sameMaterial(expected, row.stack())).toList();
        require(matching.size() == 1 && matching.get(0).required() == required
                        && matching.get(0).available() == available,
                "Checklist stock disagrees with exact cannon material: " + expected
                        + " expected " + available + "/" + required + " but got " + matching);
        var entries = ClipboardEntry.readAll(cannon.checklist.createWrittenClipboard()).stream()
                .flatMap(java.util.Collection::stream)
                .filter(entry -> entry.icon != null && sameMaterial(expected, entry.icon)).toList();
        require(entries.size() == 1 && entries.get(0).checked == (available == required)
                        && entries.get(0).itemAmount == required - available,
                "Written clipboard disagrees with the material matcher for " + expected);
    }

    private void assertPulley(BlockPos pos, ItemStack expected) {
        var state = helper.getLevel().getBlockState(pos);
        var entity = helper.getLevel().getBlockEntity(pos);
        require(AllBlocks.BELT.has(state) && state.getValue(BeltBlock.PART) != BeltPart.MIDDLE
                        && sameMaterial(expected, BeltPulleySourcePolicy.sourceStack(entity)),
                "Printed pulley lost its paid source identity at " + pos + " state=" + state
                        + " expected=" + expected + " status=" + cannon.statusMsg);
        var shaftDrops = Block.getDrops(state, helper.getLevel(), pos, entity).stream()
                .filter(BeltPulleySourcePolicy::isShaftStack).toList();
        require(shaftDrops.size() == 1 && shaftDrops.get(0).getCount() == 1 && sameMaterial(expected, shaftDrops.get(0)),
                "Printed pulley drops do not match the paid identity at " + pos);
    }

    private void assertTier(BlockPos pos, Tier expected) {
        require(helper.getLevel().getBlockEntity(pos) instanceof IAttachedTierBlockEntity tiered
                        && Objects.equals(expected, tiered.getAttachedTier()),
                "Incorrect placed attachment tier at " + pos);
    }

    private void placeShaft(BlockPos pos, ItemStack item) {
        Block block = ((BlockItem) item.getItem()).getBlock();
        helper.getLevel().setBlock(pos, block.defaultBlockState().setValue(ShaftBlock.AXIS, Direction.Axis.Z), 3);
        Tier tier = TierUpgradeItemData.getTier(item);
        if (tier != null) ((IAttachedTierBlockEntity) helper.getLevel().getBlockEntity(pos)).setAttachedTier(tier);
    }

    private static ItemStack counted(ItemStack stack, int count) {
        ItemStack result = stack.copy();
        result.setCount(count);
        return result;
    }

    private static boolean sameMaterial(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        boolean same = a.is(b.getItem()) || a.getItem() instanceof BlockItem first
                && b.getItem() instanceof BlockItem second && first.getBlock() == second.getBlock();
        return same && Objects.equals(TierUpgradeItemData.getTier(a), TierUpgradeItemData.getTier(b));
    }

    private int count(ItemStack expected) {
        int count = 0;
        for (ChestBlockEntity inventory : new ChestBlockEntity[]{chest, other})
            for (int i = 0; i < inventory.getContainerSize(); i++)
                if (sameMaterial(expected, inventory.getItem(i))) count += inventory.getItem(i).getCount();
        return count;
    }

    private boolean missing(ItemStack expected) {
        return cannon.state == SchematicannonBlockEntity.State.PAUSED && cannon.missingItem != null
                && sameMaterial(expected, cannon.missingItem);
    }

    private boolean finished() {
        return cannon.state == SchematicannonBlockEntity.State.STOPPED
                && cannon.flyingBlocks.isEmpty() && cannon.inventory.getStackInSlot(0).isEmpty();
    }

    private void await(BooleanSupplier condition, int remaining, String label, Runnable success) {
        if (condition.getAsBoolean()) { success.run(); return; }
        if (remaining <= 0) {
            helper.fail("Timed out: " + label + " (state=" + cannon.state + ", status=" + cannon.statusMsg + ")");
            return;
        }
        helper.runAfterDelay(1, () -> await(condition, remaining - 1, label, success));
    }

    private void require(boolean condition, String message) {
        if (!condition) helper.fail(message);
    }
}
