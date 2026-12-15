package ctacceptance.observer;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.CompletableFuture;

/** Drive Create's hold handler, screen and packet in an isolated integrated world. */
public final class RpmInteractionChecks {
    private static final int[] STOCK = {-64, 256, -256};
    private static final int[] UPGRADED = {-64, 1, -1, 1024, -1024};
    private BlockPos origin;
    private int component, index;
    private CompletableFuture<Boolean> pending;
    private boolean opening, submitted, rendered;
    private long deadline;

    private BlockPos position() {
        return origin.east(component % 2 * 4).south(component / 2 * 3);
    }

    private static ScrollValueBehaviour control(Level level, BlockPos pos) {
        var be = level.getBlockEntity(pos);
        if (be instanceof CreativeMotorBlockEntity motor) return motor.generatedSpeed;
        if (be instanceof SpeedControllerBlockEntity controller) return controller.targetSpeed;
        return null;
    }

    private static Object attached(Object be) throws ReflectiveOperationException {
        return Class.forName("com.createtiers.api.IAttachedTierBlockEntity")
                .getMethod("getAttachedTier").invoke(be);
    }

    private static void place(Level level, BlockPos pos, boolean motor, boolean upgraded) {
        var state = motor ? AllBlocks.CREATIVE_MOTOR.getDefaultState()
                : AllBlocks.ROTATION_SPEED_CONTROLLER.getDefaultState();
        if (!level.setBlock(pos, state, 3)) throw new AssertionError("Cannot place RPM fixture " + pos);
        if (!upgraded) return;
        try {
            var tier = Class.forName("com.createtiers.api.TierRegistry").getMethod("get", ResourceLocation.class)
                    .invoke(null, ResourceLocation.tryParse("createtiers:acceptance_visual"));
            var be = level.getBlockEntity(pos);
            Class.forName("com.createtiers.api.IAttachedTierBlockEntity")
                    .getMethod("setAttachedTier", Class.forName("com.createtiers.api.Tier")).invoke(be, tier);
            level.sendBlockUpdated(pos, state, state, 3);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean advance(Minecraft mc) {
        if (component == 4) return true;
        var server = mc.getSingleplayerServer();
        if (origin == null) {
            if (mc.screen != null || server == null || !mc.player.onGround()) return false;
            origin = mc.player.blockPosition().above().west(2).north(2);
            deadline = System.nanoTime() + 60_000_000_000L;
            pending = server.submit(() -> {
                for (int i = 0; i < 4; i++)
                    place(server.overworld(), origin.east(i % 2 * 4).south(i / 2 * 3), i % 2 == 0, i >= 2);
                return true;
            });
            return false;
        }
        var pos = position();
        boolean upgraded = component >= 2;
        int[] values = upgraded ? UPGRADED : STOCK;
        int expected = values[index];
        if (System.nanoTime() > deadline)
            throw new AssertionError("RPM timeout at " + pos + " expected " + expected + " screen " + mc.screen);
        if (pending != null) {
            if (!pending.isDone()) return false;
            boolean confirmed = pending.join();
            pending = null;
            if (submitted && confirmed) {
                submitted = false;
                if (++index == values.length) {
                    component++;
                    index = 0;
                }
                return false;
            }
        }
        var behaviour = control(mc.level, pos);
        if (behaviour == null) return false;
        if (submitted) {
            if (behaviour.getValue() == expected)
                pending = server.submit(() -> control(server.overworld(), pos).getValue() == expected);
            return false;
        }
        if (!opening) {
            if (mc.screen != null) return false;
            try {
                if ((attached(mc.level.getBlockEntity(pos)) != null) != upgraded) return false;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            open(mc, pos, behaviour);
            opening = true;
            return false;
        }
        if (mc.screen == null) return false;
        if (!rendered) {
            rendered = true;
            return false;
        }
        if (upgraded) {
            var screen = mc.screen;
            if (!screen.getClass().getName().equals("com.createtiers.client.TieredSpeedControllerInputScreen")
                    || !(screen.getFocused() instanceof EditBox input))
                throw new AssertionError("Missing focused RPM editor " + screen);
            input.setValue("1025");
            screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            if (mc.screen != screen) throw new AssertionError("Accepted RPM above limit");
            input.setValue("");
            for (char c : Integer.toString(expected).toCharArray()) screen.charTyped(c, 0);
            screen.resize(mc, screen.width - 8, screen.height - 8);
            if (!Integer.toString(expected).equals(input.getValue()) || screen.getFocused() != input)
                throw new AssertionError("RPM edit lost on resize");
            screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        } else {
            if (!(mc.screen instanceof ValueSettingsScreen board))
                throw new AssertionError("Replaced untiered board " + mc.screen);
            var point = board.getCoordinateOfValue(expected < 0 ? 0 : 1, Math.abs(expected));
            board.mouseReleased(point.x, point.y, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        }
        if (mc.screen != null) throw new AssertionError("RPM submission did not close");
        opening = rendered = false;
        submitted = true;
        return false;
    }

    private static void open(Minecraft mc, BlockPos pos, ScrollValueBehaviour behaviour) {
        var slot = (ValueBoxTransform.Sided) behaviour.getSlotPositioning();
        var handler = CreateClient.VALUE_SETTINGS_HANDLER;
        var previousHit = mc.hitResult;
        boolean held = mc.options.keyUse.isDown();
        try {
            for (Direction face : Direction.values()) {
                var offset = slot.fromSide(face).getLocalOffset(mc.level, pos, mc.level.getBlockState(pos));
                if (offset == null) continue;
                var hit = Vec3.atLowerCornerOf(pos).add(offset);
                if (!behaviour.testHit(hit)) continue;
                mc.hitResult = new BlockHitResult(hit, face, pos, false);
                mc.options.keyUse.setDown(true);
                handler.startInteractionWith(pos, behaviour.getType(), InteractionHand.MAIN_HAND, face);
                for (int tick = 0; tick < 6; tick++) handler.tick();
                return;
            }
            throw new AssertionError("No valid control face at " + pos);
        } finally {
            handler.cancelInteraction();
            mc.options.keyUse.setDown(held);
            mc.hitResult = previousHit;
        }
    }
}
