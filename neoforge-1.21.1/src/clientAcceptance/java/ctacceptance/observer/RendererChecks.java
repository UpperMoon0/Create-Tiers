package ctacceptance.observer;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/** Independent live gearbox networks. The client must see the signed output on every port. */
final class RendererChecks {
    private final Map<BlockPos, Integer> expected = new LinkedHashMap<>();
    private final String mode = System.getProperty("ct.acceptance.renderer", "");

    void place(ServerLevel level, BlockPos origin) {
        if (mode.isEmpty()) return;
        MachinePartChecks.place(level, origin.above(2).south(3));
        var gearbox = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("createtiers:gearbox_acceptance"));
        var shaft = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("createtiers:shaft_acceptance"));
        int row = 0;
        for (var axis : Direction.Axis.values()) {
            Direction source = switch (axis) {
                case X -> Direction.DOWN;
                case Y -> Direction.NORTH;
                case Z -> Direction.WEST;
            };
            for (int rpm : new int[]{16, -16}) {
                BlockPos center = origin.offset(row * 4 - 4, rpm > 0 ? 0 : 4, 0);
                level.setBlockAndUpdate(center, gearbox.defaultBlockState().setValue(BlockStateProperties.AXIS, axis));
                expected.put(center, rpm);
                for (Direction face : Direction.values()) {
                    if (face == source || face.getAxis() == axis) continue;
                    var pos = center.relative(face);
                    level.setBlockAndUpdate(pos, shaft.defaultBlockState().setValue(BlockStateProperties.AXIS, face.getAxis()));
                    boolean reverse = face == source.getOpposite() || face.getAxisDirection() == source.getAxisDirection();
                    expected.put(pos, reverse ? -rpm : rpm);
                }
                var input = center.relative(source);
                level.setBlockAndUpdate(input, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                        .setValue(CreativeMotorBlock.FACING, source.getOpposite()));
                var motor = (CreativeMotorBlockEntity) level.getBlockEntity(input);
                motor.generatedSpeed.setValue(rpm);
                if (motor.getGeneratedSpeed() != rpm) motor.generatedSpeed.setValue(-rpm);
                motor.updateGeneratedRotation();
            }
            row++;
        }
    }

    void verify(ClientLevel level) {
        if (mode.isEmpty()) return;
        if (VisualizationManager.supportsVisualization(level) != mode.equals("flywheel"))
            throw new AssertionError("Expected active renderer " + mode);
        if (expected.size() != 24) throw new AssertionError("Incomplete gearbox fixture");
        expected.forEach((pos, rpm) -> {
            if (!(level.getBlockEntity(pos) instanceof KineticBlockEntity be) || be.getSpeed() != rpm)
                throw new AssertionError("Expected " + rpm + " RPM at " + pos + ", got " + level.getBlockEntity(pos));
        });
    }
}
