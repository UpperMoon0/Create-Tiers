package com.createtiers.gametest;

import com.createtiers.content.transmission.TransmissionDrive;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

import java.lang.reflect.Modifier;
import java.util.List;

final class TransmissionBoundaryChecks {
    static void schedule(GameTestHelper h, BlockPos input, BlockPos output, BlockPos shaft) {
        var clutch = (TransmissionDrive) h.getBlockEntity(input);
        var cartridge = (TransmissionDrive) h.getBlockEntity(output);
        var load = (KineticBlockEntity) h.getBlockEntity(shaft);
        pause(h, clutch, cartridge, load, true);
        h.runAfterDelay(5, () -> restoreDemand(h, load));
        h.runAfterDelay(8, () -> {
            checkRecovery(h, clutch, load);
            pause(h, clutch, cartridge, load, false);
        });
        h.runAfterDelay(13, () -> restoreDemand(h, load));
        h.runAfterDelay(16, () -> {
            checkRecovery(h, clutch, load);
            load.getOrCreateNetwork().updateStressFor(load, 0);
        });
        h.runAfterDelay(19, () -> {
            checkIdleRotation(h, clutch, load);
            pause(h, clutch, cartridge, load, true);
        });
        h.runAfterDelay(27, () -> {
            checkIdleRotation(h, clutch, load);
            GameTestSupport.succeed(h, "mechanical-transmission");
        });
    }

    // Suppress only this rig's tickers, leaving its consumer and the level tick hook live.
    // Moving actual chunk tickets would also suspend unrelated GameTests in this batch.
    private static void pause(GameTestHelper h, TransmissionDrive clutch, TransmissionDrive cartridge,
                              KineticBlockEntity load, boolean both) {
        var tickers = activeTickers(h, clutch.getBlockPos());
        var paused = tickers.stream().filter(t -> t.getPos().equals(clutch.getBlockPos())
                || both && t.getPos().equals(cartridge.getBlockPos())).toList();
        if (paused.size() != (both ? 2 : 1)) h.fail("Missing transmission tickers");
        tickers.removeAll(paused);
        h.runAfterDelay(2, () -> {
            paused.forEach(h.getLevel()::addBlockEntityTicker);
            if (clutch.drawSU() != 0 || clutch.getOrCreateNetwork().calculateStress() != 0
                    || load.getSpeed() != 0 || (load.hasNetwork() && load.getOrCreateNetwork().calculateCapacity() != 0))
                h.fail("Stale transmission power with " + paused.size() + " suspended tickers");
        });
    }

    // Detachment discards the synthetic stress assigned to this normally idle shaft.
    private static void restoreDemand(GameTestHelper h, KineticBlockEntity load) {
        if (!load.hasNetwork() || Math.abs(load.getSpeed()) != 128)
            h.fail("Transmission did not reconnect the shaft");
        load.getOrCreateNetwork().updateStressFor(load, 4);
    }

    private static void checkIdleRotation(GameTestHelper h, TransmissionDrive clutch, KineticBlockEntity load) {
        if (Math.abs(load.getSpeed()) != 128 || clutch.drawSU() != 0
                || load.getOrCreateNetwork().calculateStress() != 0)
            h.fail("Expected a spinning shaft with zero demand");
    }

    private static void checkRecovery(GameTestHelper h, TransmissionDrive clutch, KineticBlockEntity load) {
        if (Math.abs(load.getSpeed()) != 128 || clutch.drawSU() != 512
                || clutch.getOrCreateNetwork().calculateStress() != 512)
            h.fail("Transmission did not recover after resuming tickers");
    }

    // Find the active list by membership, independent of runtime mappings and pending lists.
    @SuppressWarnings("unchecked")
    private static List<TickingBlockEntity> activeTickers(GameTestHelper h, BlockPos pos) {
        for (var field : Level.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !List.class.isAssignableFrom(field.getType())) continue;
            try {
                field.setAccessible(true);
                if (field.get(h.getLevel()) instanceof List<?> list && list.stream()
                        .anyMatch(value -> value instanceof TickingBlockEntity ticker && ticker.getPos().equals(pos)))
                    return (List<TickingBlockEntity>) list;
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("No active ticker for " + pos);
    }
}
