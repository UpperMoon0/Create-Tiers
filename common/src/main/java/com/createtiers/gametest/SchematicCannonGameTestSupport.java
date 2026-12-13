package com.createtiers.gametest;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierMaterialChecklistAccess;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.createtiers.foundation.utility.BeltPulleySourcePolicy;
import com.createtiers.foundation.utility.TierSchematicBelts;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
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
    private final SchematicannonBlockEntity cannon;
    private final ChestBlockEntity chest;
    private final ChestBlockEntity other;

    static void run(GameTestHelper helper, Tier firstTier, ItemStack intrinsic) {
        new SchematicCannonGameTestSupport(helper, firstTier, intrinsic).startShafts();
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
                            GameTestSupport.succeed(helper, "schematic-attached-tier-payment-and-safe-data");
                        });
                    });
                });
            });
        });
    }

    private void deploy(BlockPos source, Vec3i size, BlockPos target, Runnable ready) {
        SchematicCannonPlatform.Deployed deployed = SchematicCannonPlatform.blueprint(helper.getLevel(), source, size, target);
        cannon.inventory.setStackInSlot(1, ItemStack.EMPTY);
        cannon.inventory.setStackInSlot(0, deployed.stack());
        cannon.state = SchematicannonBlockEntity.State.RUNNING;
        await(() -> cannon.printer.isLoaded() && cannon.state == SchematicannonBlockEntity.State.PAUSED
                        && "ready".equals(cannon.statusMsg),
                100, "deployed blueprint initialization", () -> {
                    deployed.cleanup();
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
                "Printed pulley lost its paid source identity at " + pos);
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
