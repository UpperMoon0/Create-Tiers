package com.createtiers.gametest;

import com.createtiers.CreateTiers;
import com.createtiers.content.kinetics.TieredGearboxBlock;
import com.createtiers.content.kinetics.TieredGearboxBlockEntity;
import com.createtiers.api.Tier;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalShaftHalvesBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.List;

@GameTestHolder(CreateTiers.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GearboxDirectionGameTests {
    private static final BlockPos TIERED = new BlockPos(2, 2, 2);
    private static final BlockPos CONTROL = new BlockPos(6, 2, 2);
    private static final int SETTLE = 20;

    private GearboxDirectionGameTests() {}

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 300)
    public static void signedOutputsX(GameTestHelper helper) {
        matrix(helper, Direction.Axis.X, 0, "gearbox-signed-outputs-x");
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 300)
    public static void signedOutputsY(GameTestHelper helper) {
        matrix(helper, Direction.Axis.Y, 0, "gearbox-signed-outputs-y");
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 300)
    public static void signedOutputsZ(GameTestHelper helper) {
        matrix(helper, Direction.Axis.Z, 0, "gearbox-signed-outputs-z");
    }

    private static Block tieredBlock(GameTestHelper helper) {
        Block block = BuiltInRegistries.BLOCK.get(CreateTiers.asResource("gearbox_gametest_native"));
        if (!(block instanceof TieredGearboxBlock)) {
            helper.fail("Missing registered tiered gearbox fixture");
        }
        return block;
    }

    private static List<Direction> ports(Direction.Axis axis) {
        return Arrays.stream(Direction.values()).filter(face -> face.getAxis() != axis).toList();
    }

    private static void matrix(GameTestHelper helper, Direction.Axis axis, int index, String marker) {
        if (index == 8) {
            GameTestSupport.succeed(helper, marker);
            return;
        }
        Direction source = ports(axis).get(index / 2);
        int rpm = index % 2 == 0 ? 16 : -16;
        placeNetwork(helper, TIERED, tieredBlock(helper), axis, source, rpm);
        placeNetwork(helper, CONTROL, AllBlocks.GEARBOX.get(), axis, source, rpm);
        helper.runAfterDelay(SETTLE, () -> {
            assertNetwork(helper, TIERED, axis, source, rpm);
            assertNetwork(helper, CONTROL, axis, source, rpm);
            for (Direction output : ports(axis)) {
                if (output != source) {
                    GameTestSupport.assertFloat(helper, kinetic(helper, CONTROL.relative(output)).getTheoreticalSpeed(),
                            kinetic(helper, TIERED.relative(output)).getTheoreticalSpeed(),
                            "Tiered vs ordinary gearbox: " + axis + "/" + source + "/" + output);
                }
            }
            clearNetwork(helper, TIERED, axis, source);
            clearNetwork(helper, CONTROL, axis, source);
            helper.runAfterDelay(4, () -> matrix(helper, axis, index + 1, marker));
        });
    }

    private static void placeNetwork(GameTestHelper helper, BlockPos center, Block gearbox,
            Direction.Axis axis, Direction source, int rpm) {
        GameTestSupport.placeBlockEntity(helper, center,
                gearbox.defaultBlockState().setValue(BlockStateProperties.AXIS, axis),
                DirectionalShaftHalvesBlockEntity.class);
        for (Direction face : ports(axis)) {
            if (face != source) {
                placeShaft(helper, center, face);
            }
        }
        placeMotor(helper, center, source, rpm);
    }

    private static void placeShaft(GameTestHelper helper, BlockPos center, Direction face) {
        GameTestSupport.placeBlockEntity(helper, center.relative(face),
                AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, face.getAxis()),
                KineticBlockEntity.class);
    }

    private static void placeMotor(GameTestHelper helper, BlockPos center, Direction source, int rpm) {
        CreativeMotorBlockEntity motor = GameTestSupport.placeBlockEntity(helper, center.relative(source),
                AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, source.getOpposite()),
                CreativeMotorBlockEntity.class);
        motor.generatedSpeed.setValue(16);
        if (motor.getGeneratedSpeed() != rpm) {
            motor.generatedSpeed.setValue(-16);
        }
        GameTestSupport.assertFloat(helper, rpm, motor.getGeneratedSpeed(), "Motor setup did not produce signed input");
        motor.updateGeneratedRotation();
    }

    private static KineticBlockEntity kinetic(GameTestHelper helper, BlockPos pos) {
        if (helper.getLevel().getBlockEntity(helper.absolutePos(pos)) instanceof KineticBlockEntity kinetic) {
            return kinetic;
        }
        helper.fail("Missing kinetic block at " + pos);
        throw new IllegalStateException("GameTest failure did not abort");
    }

    private static void assertNetwork(GameTestHelper helper, BlockPos center, Direction.Axis axis,
            Direction source, int rpm) {
        DirectionalShaftHalvesBlockEntity gearbox = (DirectionalShaftHalvesBlockEntity) kinetic(helper, center);
        if (!gearbox.hasSource() || gearbox.getSourceFacing() != source) {
            helper.fail("Wrong upstream source for " + axis + "/" + source);
        }
        GameTestSupport.assertFloat(helper, rpm, kinetic(helper, center.relative(source)).getTheoreticalSpeed(), "Input");
        GameTestSupport.assertFloat(helper, rpm, gearbox.getTheoreticalSpeed(), "Gearbox input");
        for (Direction output : ports(axis)) {
            if (output == source) continue;
            // Opposite face reverses; perpendicular faces reverse only if their axis directions agree.
            boolean reverses = output == source.getOpposite()
                    || output.getAxisDirection() == source.getAxisDirection();
            float expected = reverses ? -rpm : rpm;
            KineticBlockEntity shaft = kinetic(helper, center.relative(output));
            String label = axis + "/" + source + "/" + output + " input=" + rpm;
            GameTestSupport.assertFloat(helper, expected, shaft.getTheoreticalSpeed(), label + " theoretical");
            GameTestSupport.assertFloat(helper, expected, shaft.getSpeed(), label + " delivered");
        }
    }

    private static void remove(GameTestHelper helper, BlockPos relative) {
        helper.getLevel().setBlock(helper.absolutePos(relative), Blocks.AIR.defaultBlockState(), 3);
    }

    private static void clearNetwork(GameTestHelper helper, BlockPos center, Direction.Axis axis, Direction source) {
        remove(helper, center.relative(source));
        for (Direction face : ports(axis)) {
            if (face != source) remove(helper, center.relative(face));
        }
        remove(helper, center);
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 120)
    public static void sourceChange(GameTestHelper helper) {
        Direction.Axis axis = Direction.Axis.Y;
        Direction original = Direction.WEST;
        Direction replacement = Direction.NORTH;
        placeNetwork(helper, TIERED, tieredBlock(helper), axis, original, 16);
        helper.runAfterDelay(SETTLE, () -> {
            assertNetwork(helper, TIERED, axis, original, 16);
            remove(helper, TIERED.relative(original));
            helper.runAfterDelay(SETTLE, () -> {
                KineticBlockEntity gearbox = kinetic(helper, TIERED);
                GameTestSupport.assertFloat(helper, 0, gearbox.getTheoreticalSpeed(), "Disconnected gearbox");
                if (gearbox.hasSource()) helper.fail("Disconnected gearbox retained its upstream source");
                for (Direction face : ports(axis)) {
                    if (face != original) GameTestSupport.assertFloat(helper, 0,
                            kinetic(helper, TIERED.relative(face)).getTheoreticalSpeed(), "Disconnected output");
                }
                placeShaft(helper, TIERED, original);
                remove(helper, TIERED.relative(replacement));
                placeMotor(helper, TIERED, replacement, -16);
                helper.runAfterDelay(SETTLE, () -> {
                    assertNetwork(helper, TIERED, axis, replacement, -16);
                    GameTestSupport.succeed(helper, "gearbox-source-change");
                });
            });
        });
    }
    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 40)
    public static void tierIdentitySurvivesPersistenceAndWrench(GameTestHelper helper) {
        TieredGearboxBlock block = (TieredGearboxBlock) tieredBlock(helper);
        Tier tier = block.getTier();
        BlockPos absolute = helper.absolutePos(TIERED);
        var state = block.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        TieredGearboxBlockEntity original = GameTestSupport.placeBlockEntity(
                helper, TIERED, state, TieredGearboxBlockEntity.class);
        var saved = original.saveWithFullMetadata(helper.getLevel().registryAccess());
        BlockEntity restored = BlockEntity.loadStatic(absolute, state, saved, helper.getLevel().registryAccess());
        if (!(restored instanceof TieredGearboxBlockEntity gearbox)
                || gearbox.getType() != original.getType()
                || !tier.equals(gearbox.getTier())) {
            helper.fail("Reloaded gearbox lost its custom entity type or intrinsic tier");
        }
        helper.getLevel().removeBlockEntity(absolute);
        helper.getLevel().setBlockEntity(restored);

        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.EAST, absolute, false);
        block.onWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        var rotated = helper.getLevel().getBlockState(absolute);
        if (!rotated.is(block) || rotated.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y) {
            helper.fail("Wrench did not rotate the same tiered gearbox");
        }
        if (!(helper.getLevel().getBlockEntity(absolute) instanceof TieredGearboxBlockEntity reoriented)
                || reoriented.getType() != original.getType()
                || !tier.equals(reoriented.getTier())) {
            helper.fail("Wrench rotation lost the tiered gearbox type or tier");
        }
        GameTestSupport.succeed(helper, "gearbox-tier-wrench-persistence");
    }

}
