package com.createtiers.content.transmission;

import com.createtiers.api.ITieredBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.Transmission;
import com.createtiers.api.TierNetworkPersistenceAccess;
import com.createtiers.foundation.utility.TierNetworkLookup;
import com.createtiers.registry.ModBlocks;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.List;

import static com.simibubi.create.content.kinetics.base.HorizontalKineticBlock.HORIZONTAL_FACING;

/** Two independent Create nodes. Only the clutch coordinates a loaded pair. */
public abstract class TransmissionDrive extends GeneratingKineticBlockEntity implements ITieredBlockEntity {
    public enum State { UNPAIRED, IDLE, RUNNING, DISCONNECTED, OVERLOADED, TRIPPED, CONFLICT }
    private State state = State.UNPAIRED;
    private float generated, supplied, billed;
    private int retry;
    private long lastControlTick = Long.MIN_VALUE;
    private float shownRPM, shownSU, shownCapacity;
    private boolean reverse;
    private float slide, previousSlide;

    protected TransmissionDrive(BlockPos pos, BlockState block) {
        super(ModBlocks.TRANSMISSION.get(), pos, block);
    }

    public TransmissionBlock part() { return (TransmissionBlock) getBlockState().getBlock(); }
    private Transmission mounted() { return part().mounted(getBlockState()); }
    @Override public Tier getTier() { return part().input() ? part().tier : mounted().output(); }
    @Override public float getGeneratedSpeed() { return generated; }
    @Override public float calculateStressApplied() { return lastStressApplied = billed; }
    @Override public float calculateAddedStressCapacity() { return lastCapacityProvided = supplied; }
    /** Used only by the isolated Ponder scene level. */
    public void preview(State next) {
        if (level != null && level.isClientSide) state = next;
    }

    public State status() { return state; }
    public float drawSU() { return shownSU; }
    public boolean reversed() { return reverse; }
    public float slide(float partial) { return previousSlide + partial * (slide - previousSlide); }

    private TransmissionDrive partner() {
        var facing = getBlockState().getValue(HORIZONTAL_FACING);
        var pos = worldPosition.relative(part().input() ? facing : facing.getOpposite());
        if (level == null || !level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof TransmissionDrive other)
                || other.isRemoved() || other.getBlockState().getValue(HORIZONTAL_FACING) != facing
                || !part().matches(other.part())) return null;
        return other;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || isRemoved()) return;
        if (level.isClientSide) {
            previousSlide = slide;
            slide = Math.max(0, Math.min(1, slide + (state == State.RUNNING ? -.125f : .125f)));
            return;
        }
        var mate = partner();
        if (mate == null) {
            if (retry != 0 && level.hasChunkAt(worldPosition.relative(getBlockState().getValue(HORIZONTAL_FACING)))) {
                retry = 0;
                setChanged();
            }
            stop(State.UNPAIRED);
            return;
        }
        long now = level.getGameTime();
        if (!part().input()) {
            // Across simulation distance the clutch can remain loaded without ticking.
            // Allow cartridge-first tick order, but never persist a controller heartbeat.
            if (mate.lastControlTick < now - 1 || mate.lastControlTick > now)
                halt(mate, State.IDLE);
            return;
        }
        lastControlTick = now;
        var profile = mate.mounted();
        // Cartridge-first placement and clutch replacement can change the receiving tier.
        if (profile.input() != getTier()) {
            halt(mate, State.IDLE);
            level.setBlockAndUpdate(mate.worldPosition, mate.getBlockState().cycle(TransmissionBlock.SWAPPED));
            mate.networkDirty = true;
            return;
        }
        if (retry != 0) {
            if (retry > 0) retry--;
            halt(mate, State.TRIPPED);
            return;
        }
        if (profile.redstoneControl() && (level.hasNeighborSignal(worldPosition)
                || level.hasNeighborSignal(mate.worldPosition))) {
            halt(mate, State.DISCONNECTED);
            return;
        }
        boolean backwards = !hasSource() && mate.hasSource() && profile.allowReverse();
        var from = backwards ? mate : this;
        var to = backwards ? this : mate;
        if (to.hasSource() || (hasNetwork() && network.equals(mate.network))) {
            halt(mate, State.CONFLICT);
            return;
        }
        if (!from.hasSource() || !from.hasNetwork() || from.getTheoreticalSpeed() == 0) {
            halt(mate, State.IDLE);
            return;
        }
        var destination = TierNetworkLookup.find(to);
        if (!rooted(from, to) || (destination != null && destination.sources.keySet().stream()
                .anyMatch(source -> source != to && !source.isRemoved() && source.isSource()))) {
            halt(mate, State.CONFLICT);
            return;
        }
        float rpm = from.getTheoreticalSpeed();
        float previous = from.billed * Math.abs(rpm);
        float demand = to.hasNetwork() ? to.stress : 0;
        var raw = profile.plan(backwards, rpm, from.capacity, from.stress, previous, demand);
        var flow = destination == null ? raw : raw.limitedBy(
                ((TierNetworkPersistenceAccess) destination).createtiers$tierLimit(), demand);
        if (flow.rpm() == 0 || (flow.overload() && profile.trip())) {
            level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE,
                    net.minecraft.sounds.SoundSource.BLOCKS, .6f, .85f);
            retry = profile.autoRestart() ? 40 : -1;
            setChanged();
            halt(mate, State.TRIPPED);
            return;
        }
        if (from.stress - previous > from.capacity || raw.available() <= 0) {
            halt(mate, State.OVERLOADED);
            return;
        }
        from.bill(flow.draw() / Math.abs(rpm));
        to.drive(flow.rpm(), raw.available() / Math.abs(flow.rpm()));
        var next = flow.overload() ? State.OVERLOADED : State.RUNNING;
        from.display(next, backwards, flow.rpm(), flow.draw(), flow.available());
        to.display(next, backwards, flow.rpm(), flow.draw(), flow.available());
    }

    // Follow only actual source edges. No global network scans or chunk tickets.
    private static boolean rooted(TransmissionDrive input, TransmissionDrive output) {
        var seen = new HashSet<Long>();
        if (output.network != null) seen.add(output.network);
        while (input != null && input.network != null && seen.add(input.network)) {
            var net = TierNetworkLookup.find(input);
            if (net == null || net.sources.isEmpty()) return false;
            TransmissionDrive upstream = null;
            boolean independent = false;
            for (var source : net.sources.keySet()) {
                if (source.isRemoved() || !source.isSource()) continue;
                if (!(source instanceof TransmissionDrive drive)) {
                    independent = true;
                    continue;
                }
                if (upstream != null) return false;
                upstream = drive;
            }
            if (independent) return upstream == null;
            if (upstream == null || upstream.supplied <= 0) return false;
            input = upstream.partner();
        }
        return false;
    }

    @Override
    public void remove() {
        // Withdraw the partner's generation before a replacement motor can join
        // the old output in the same tick, including when driven in reverse.
        if (level != null && !level.isClientSide) {
            var mate = partner();
            if (mate != null) mate.stop(State.UNPAIRED);
        }
        super.remove();
    }

    public void suspendTransfer() {
        if (level == null || level.isClientSide || !hasNetwork()) return;
        bill(0);
        if (supplied != 0) {
            supplied = 0;
            notifyStressCapacityChange(calculateAddedStressCapacity());
        }
    }

    private void bill(float rate) {
        if (billed == rate) return;
        billed = rate;
        var net = TierNetworkLookup.find(this);
        if (net != null && net.members.containsKey(this)) net.updateStressFor(this, calculateStressApplied());
        setChanged();
    }

    private void drive(float rpm, float rate) {
        boolean change = generated != rpm || (rpm != 0 && (!hasNetwork() || getTheoreticalSpeed() != rpm));
        if (!change && supplied == rate) return;
        generated = rpm;
        supplied = rate;
        if (change) updateGeneratedRotation();
        else if (hasNetwork()) notifyStressCapacityChange(calculateAddedStressCapacity());
        setChanged();
    }

    private void halt(TransmissionDrive mate, State reason) {
        stop(reason);
        mate.stop(reason);
    }

    private void stop(State reason) {
        bill(0);
        drive(0, 0);
        display(reason, false, 0, 0, 0);
    }

    private void display(State next, boolean backwards, float rpm, float draw, float available) {
        if (state == next && reverse == backwards && shownRPM == rpm && shownSU == draw && shownCapacity == available)
            return;
        state = next;
        reverse = backwards;
        shownRPM = rpm;
        shownSU = draw;
        shownCapacity = available;
        sendData();
    }

    public boolean resetTrip() {
        if (state != State.TRIPPED) return false;
        var control = part().input() ? this : partner();
        if (control != null && level != null && !level.isClientSide) {
            control.retry = 0;
            control.setChanged();
        }
        return true;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> lines, boolean sneaking) {
        lines.add(Component.literal("Transmission · " + state + (reverse ? " (reverse)" : "")));
        lines.add(Component.literal(String.format(java.util.Locale.ROOT, "Output %.2f RPM · %.1f SU available", shownRPM, shownCapacity)));
        lines.add(Component.literal(String.format(java.util.Locale.ROOT, "Input load %.1f SU", shownSU)));
        var mate = partner();
        var p = part().input() ? (mate == null ? null : mate.mounted()) : mounted();
        if (p != null) lines.add(Component.literal(String.format(java.util.Locale.ROOT,
                "%s → %s · ×%.3f · %.1f%% · %d SU", p.input().getDisplayName(), p.output().getDisplayName(),
                p.ratio(), p.efficiency() * 100, p.maxTransferSU())));
        return true;
    }

    protected void writeDrive(CompoundTag tag, boolean packet) {
        tag.putInt("TripDelay", retry);
        tag.putFloat("DriveRPM", generated);
        tag.putFloat("DriveCapacity", supplied);
        tag.putFloat("DriveLoad", billed);
        if (!packet) return;
        tag.putString("DriveState", state.name());
        tag.putBoolean("Reverse", reverse);
        tag.putFloat("OutputRPM", shownRPM);
        tag.putFloat("InputSU", shownSU);
        tag.putFloat("AvailableSU", shownCapacity);
    }

    protected void readDrive(CompoundTag tag, boolean packet) {
        retry = tag.getInt("TripDelay");
        generated = tag.getFloat("DriveRPM");
        supplied = packet ? tag.getFloat("DriveCapacity") : 0;
        billed = packet ? tag.getFloat("DriveLoad") : 0;
        if (!packet) return;
        if (tag.contains("DriveState")) state = State.valueOf(tag.getString("DriveState"));
        reverse = tag.getBoolean("Reverse");
        shownRPM = tag.getFloat("OutputRPM");
        shownSU = tag.getFloat("InputSU");
        shownCapacity = tag.getFloat("AvailableSU");
    }
}
