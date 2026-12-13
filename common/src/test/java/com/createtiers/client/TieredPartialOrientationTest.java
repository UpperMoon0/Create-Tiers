package com.createtiers.client;

import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TieredPartialOrientationTest {
    @Test
    void verticalPartialOrientationAlignsSourceYWithEveryPositiveBlockAxis() {
        for (Direction.Axis axis : Direction.Axis.values()) {
            Direction facing = Direction.get(Direction.AxisDirection.POSITIVE, axis);
            var pose = CachedBuffers.rotateToFaceVertical(facing).get().last().pose();
            Vector3f actual = pose.transformDirection(new Vector3f(0, 1, 0));
            assertEquals(facing.getStepX(), actual.x(), 0.00001f, axis.toString());
            assertEquals(facing.getStepY(), actual.y(), 0.00001f, axis.toString());
            assertEquals(facing.getStepZ(), actual.z(), 0.00001f, axis.toString());

            Vector3f center = pose.transformPosition(new Vector3f(0.5f, 0.5f, 0.5f));
            assertEquals(0.5f, center.x(), 0.00001f);
            assertEquals(0.5f, center.y(), 0.00001f);
            assertEquals(0.5f, center.z(), 0.00001f);
        }
    }
}
