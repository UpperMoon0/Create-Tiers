package ctacceptance.observer;

import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

/** Exercise the real upstream transform only in a client with Flywheel's Mixins applied. */
public final class PartialOrientationChecks {
    private PartialOrientationChecks() {}

    public static void verify() {
        for (Direction.Axis axis : Direction.Axis.values()) {
            Direction facing = Direction.get(Direction.AxisDirection.POSITIVE, axis);
            var pose = CachedBuffers.rotateToFaceVertical(facing).get().last().pose();
            Vector3f direction = pose.transformDirection(new Vector3f(0, 1, 0));
            requireClose(direction.x(), facing.getStepX(), axis + " direction X");
            requireClose(direction.y(), facing.getStepY(), axis + " direction Y");
            requireClose(direction.z(), facing.getStepZ(), axis + " direction Z");

            Vector3f center = pose.transformPosition(new Vector3f(0.5f, 0.5f, 0.5f));
            requireClose(center.x(), 0.5f, axis + " center X");
            requireClose(center.y(), 0.5f, axis + " center Y");
            requireClose(center.z(), 0.5f, axis + " center Z");
        }
    }

    private static void requireClose(float actual, float expected, String description) {
        if (!Float.isFinite(actual) || Math.abs(actual - expected) > 0.00001f) {
            throw new AssertionError(description + ": expected " + expected + ", got " + actual);
        }
    }
}
