package com.createtiers.gametest;

import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.content.transmission.TransmissionEntity;
import com.createtiers.content.transmission.TransmissionDrive;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class TransmissionChecks {
    // GameTest force-loads its chunks. Skip just the controller ticker to model the
    // loaded, non-ticking side of simulation distance without changing world tickets.
    private static void checkSimulationBoundary(GameTestHelper h, TransmissionDrive clutch, TransmissionDrive cartridge) {
        var level = h.getLevel();
        var origin = clutch.getBlockPos().above(12);
        var input = origin.east(7 - ((origin.getX() + 8) & 15));
        var output = input.east();
        var motor = input.west();
        level.setBlockAndUpdate(input, clutch.getBlockState());
        level.removeBlockEntity(input);
        class PausableClutch extends TransmissionEntity {
            boolean paused;
            PausableClutch() { super(input, clutch.getBlockState()); }
            @Override public void tick() {
                if (!paused) super.tick();
            }
        }
        var controller = new PausableClutch();
        level.setBlockEntity(controller);
        level.setBlockAndUpdate(output, cartridge.getBlockState());
        var driven = (TransmissionDrive) level.getBlockEntity(output);
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        var source = (CreativeMotorBlockEntity) level.getBlockEntity(motor);
        source.generatedSpeed.setValue(64);
        source.updateGeneratedRotation();
        h.runAfterDelay(10, () -> {
            if (Math.abs(driven.getSpeed()) != 32) h.fail("Cross-chunk transmission did not start");
            driven.getOrCreateNetwork().updateStressFor(driven, 2);
        });
        h.runAfterDelay(15, () -> {
            if (controller.drawSU() <= 0) h.fail("Missing cross-chunk input bill");
            controller.paused = true;
        });
        h.runAfterDelay(19, () -> {
            if (level.getBlockEntity(input) != controller || driven.getGeneratedSpeed() != 0
                    || driven.calculateAddedStressCapacity() != 0 || controller.calculateStressApplied() != 0)
                h.fail("Non-ticking controller retained power or demand");
            controller.paused = false;
        });
        h.runAfterDelay(26, () -> {
            if (Math.abs(driven.getSpeed()) != 32) h.fail("Cross-chunk transmission did not restart");
            for (var pos : new BlockPos[]{motor, input, output})
                level.removeBlock(pos, false);
        });
    }

    static void run(GameTestHelper h) {
        var recipes = h.getLevel().getRecipeManager();
        if (recipes.byKey(CreateTiers.asResource("transmission_input_gametest_native")).isEmpty()
                || recipes.byKey(CreateTiers.asResource("transmission_cartridge_test_reducer")).isEmpty()
                || recipes.byKey(CreateTiers.asResource("transmission_cartridge_test_trip")).isPresent())
            h.fail("Unexpected transmission crafting recipes");
        var autoId = CreateTiers.asResource("transmission_cartridge_auto_auto_ulow__gametest_unative");
        if (recipes.byKey(autoId).isEmpty() || recipes.byKey(CreateTiers.asResource("transmission_input_auto_low")).isEmpty()
                || BuiltInRegistries.BLOCK.containsKey(CreateTiers.asResource(
                        "transmission_cartridge_auto_auto_ulow__gametest_ushaft_uonly")))
            h.fail("Missing automatic recipe or ignored pair exclusion");
        var motor = new BlockPos(1, 2, 1);
        var input = motor.east();
        var output = input.east();
        var shaft = output.east();
        h.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
        var source = (CreativeMotorBlockEntity) h.getBlockEntity(motor);
        source.generatedSpeed.setValue(64);
        source.updateGeneratedRotation();
        h.setBlock(input, BuiltInRegistries.BLOCK.get(CreateTiers.asResource("transmission_input_gametest_native"))
                .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        h.setBlock(output, BuiltInRegistries.BLOCK.get(CreateTiers.asResource("transmission_cartridge_test_reducer"))
                .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        var load = GameTestSupport.placeTieredKinetic(h, shaft, new Tier("weak_shaft", 256, 128));
        var clutch = (TransmissionDrive) h.getBlockEntity(input);
        var cartridge = (TransmissionDrive) h.getBlockEntity(output);
        checkSimulationBoundary(h, clutch, cartridge);
        h.runAfterDelay(10, () -> {
            if (!clutch.hasNetwork() || !cartridge.hasNetwork() || clutch.network.equals(cartridge.network)
                    || Math.abs(load.getSpeed()) != 32)
                h.fail("Failed transmission " + clutch.status() + " speeds " + clutch.getSpeed() + "/"
                        + cartridge.getSpeed() + "/" + load.getSpeed());
            var persistence = (com.createtiers.api.TierNetworkPersistenceAccess) load.getOrCreateNetwork();
            if (persistence.createtiers$snapshotFor(load).snapshot().rawCapacity() != 0
                    || persistence.createtiers$snapshotFor(cartridge).member().rawCapacity() != 0)
                h.fail("Borrowed generation leaked into offline storage");
            load.getOrCreateNetwork().updateStressFor(load, 4);
        });
        h.runAfterDelay(15, () -> {
            if (Math.abs(clutch.drawSU() - 160) > .01 || Math.abs(clutch.getOrCreateNetwork().calculateStress() - 160) > .01)
                h.fail("Wrong efficiency bill " + clutch.drawSU() + "/" + clutch.getOrCreateNetwork().calculateStress());
            load.getOrCreateNetwork().updateStressFor(load, 8);
        });
        h.runAfterDelay(20, () -> {
            if (!load.isOverStressed() || clutch.isOverStressed() || clutch.drawSU() != 0
                    || clutch.status() != TransmissionDrive.State.OVERLOADED
                    || clutch.getOrCreateNetwork().calculateStress() != 0)
                h.fail("Overload was not isolated");
            load.getOrCreateNetwork().updateStressFor(load, 0);
        });
        h.runAfterDelay(25, () -> {
            if (load.getSpeed() == 0 || clutch.status() != TransmissionDrive.State.RUNNING)
                h.fail("Did not recover");
            h.setBlock(input.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        h.runAfterDelay(30, () -> {
            if (load.getSpeed() != 0 || clutch.drawSU() != 0) h.fail("Redstone did not disconnect");
            h.setBlock(input.above(), Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(35, () -> {
            if (load.getSpeed() == 0) h.fail("Did not resume after redstone");
            h.setBlock(input, Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(40, () -> {
            if (load.getSpeed() != 0) h.fail("Orphaned cartridge still generates");
            h.setBlock(output, BuiltInRegistries.BLOCK.get(CreateTiers.asResource("transmission_cartridge_test_trip"))
                    .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            h.setBlock(input, clutch.getBlockState());
        });
        h.runAfterDelay(47, () -> {
            if (Math.abs(load.getSpeed()) != 64) h.fail("Replacement did not switch ratio");
            load.getOrCreateNetwork().updateStressFor(load, 4);
        });
        h.runAfterDelay(54, () -> {
            var controller = (TransmissionDrive) h.getBlockEntity(input);
            if (controller.status() != TransmissionDrive.State.TRIPPED || load.getSpeed() != 0
                    || !controller.resetTrip()) h.fail("Manual overload latch failed");
        });
        h.runAfterDelay(58, () -> {
            if (Math.abs(load.getSpeed()) != 64) h.fail("Manual reset failed");
            load.getOrCreateNetwork().updateStressFor(load, 4);
        });
        h.runAfterDelay(61, () -> {
            var controller = (TransmissionDrive) h.getBlockEntity(input);
            if (controller.status() != TransmissionDrive.State.TRIPPED) h.fail("Expected another trip");
            h.setBlock(output, Blocks.AIR.defaultBlockState());
            h.setBlock(output, cartridge.getBlockState());
        });
        h.runAfterDelay(66, () -> {
            if (Math.abs(load.getSpeed()) != 32) h.fail("Replacement inherited a manual trip");
            h.setBlock(motor, Blocks.AIR.defaultBlockState());
            h.setBlock(output, Blocks.AIR.defaultBlockState());
            h.setBlock(shaft, Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(70, () -> {
            h.setBlock(output, cartridge.getBlockState());
            h.setBlock(motor, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
            h.setBlock(shaft, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.WEST));
            var back = (CreativeMotorBlockEntity) h.getBlockEntity(shaft);
            back.generatedSpeed.setValue(32);
            back.updateGeneratedRotation();
        });
        h.runAfterDelay(78, () -> {
            var controller = (TransmissionDrive) h.getBlockEntity(input);
            if (!controller.reversed() || Math.abs(controller.getSpeed()) != 64)
                h.fail("Inverse drive failed " + controller.status() + " at " + controller.getSpeed());
            var goggles = new java.util.ArrayList<net.minecraft.network.chat.Component>();
            controller.addToGoggleTooltip(goggles, false);
            if (!goggles.get(goggles.size() - 1).getString().contains("\u00d72.000"))
                h.fail("Reverse goggles displayed the forward ratio");
            h.setBlock(shaft, Blocks.AIR.defaultBlockState());
            h.setBlock(output, Blocks.AIR.defaultBlockState());
            // Swap from reverse drive to a matching-speed input motor in the same tick.
            h.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
            var forward = (CreativeMotorBlockEntity) h.getBlockEntity(motor);
            forward.generatedSpeed.setValue(64);
            forward.updateGeneratedRotation();
            h.setBlock(output, BuiltInRegistries.BLOCK.get(autoId).defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        });
        h.runAfterDelay(95, () -> {
            var mounted = (TransmissionDrive) h.getBlockEntity(output);
            if (Math.abs(mounted.getSpeed()) != 32 || !mounted.getTier().getName().equals("auto_low"))
                h.fail("Swapped cartridge failed " + mounted.status() + "/" + mounted.getSpeed()
                        + " tier " + mounted.getTier().getName() + " input "
                        + ((TransmissionDrive) h.getBlockEntity(input)).getSpeed());
            h.setBlock(input, BuiltInRegistries.BLOCK.get(CreateTiers.asResource("transmission_input_auto_low"))
                    .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        });
        h.runAfterDelay(109, () -> {
            var mounted = (TransmissionDrive) h.getBlockEntity(output);
            if (Math.abs(mounted.getSpeed()) != 128 || !mounted.getTier().getName().equals("gametest_native"))
                h.fail("Remounted cartridge failed " + mounted.status() + "/" + mounted.getSpeed());
            h.setBlock(shaft, AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
            h.setBlock(shaft.east(), BuiltInRegistries.BLOCK.get(CreateTiers.asResource("shaft_test_bottleneck"))
                    .defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        });
        h.runAfterDelay(114, () -> {
            var consumer = (KineticBlockEntity) h.getBlockEntity(shaft);
            consumer.getOrCreateNetwork().updateStressFor(consumer, 4); // 512 SU, below cartridge but above shaft
        });
        h.runAfterDelay(120, () -> {
            var controller = (TransmissionDrive) h.getBlockEntity(input);
            if (controller.status() != TransmissionDrive.State.OVERLOADED || controller.drawSU() != 0
                    || !((KineticBlockEntity) h.getBlockEntity(shaft)).isOverStressed())
                h.fail("Downstream limit did not isolate input billing");
            h.setBlock(shaft.east(), Blocks.AIR.defaultBlockState());
        });
        h.runAfterDelay(127, () -> {
            var controller = (TransmissionDrive) h.getBlockEntity(input);
            if (controller.status() != TransmissionDrive.State.RUNNING || controller.drawSU() != 512)
                h.fail("Removing downstream limit did not restore transfer");
            TransmissionBoundaryChecks.schedule(h, input, output, shaft);
        });
    }
}
