package com.createtiers.foundation.utility;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity.CasingType;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A tiered belt is one payment and one flight, not independent shaft payments.
 * Create's ordinary belt printer is unchanged. The flight's inherited Data tag
 * persists only the paid shaft identities, never a copied inventory or arbitrary BE data.
 */
public final class TierSchematicBelts {
    private static final String PAYLOAD = "CreateTiersPaidPulleys";

    private TierSchematicBelts() {}

    private record Segment(BlockPos pos, BlockState state, BeltBlockEntity entity, ItemStack shaft) {
        boolean pulley() { return state.getValue(BeltBlock.PART) != BeltPart.MIDDLE; }
        boolean tiered() {
            return !shaft.isEmpty() && (!shaft.is(AllBlocks.SHAFT.get().asItem())
                    || TierUpgradeItemData.getTier(shaft) != null
                    || entity instanceof IAttachedTierBlockEntity attached && attached.getAttachedTier() != null);
        }
    }

    public static Plan plan(Level schematic, BlockPos current) {
        if (schematic == null || current == null) return null;
        BlockState state = schematic.getBlockState(current);
        if (!AllBlocks.BELT.has(state)) return null;
        Segment origin = segment(schematic, current);
        if (origin == null) return null;
        List<Segment> chain = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        chain.add(origin);
        seen.add(current);
        boolean complete = true;
        for (boolean forward : new boolean[]{false, true}) {
            Segment previous = origin;
            while (true) {
                BlockPos next = BeltBlock.nextSegmentPosition(previous.state, previous.pos, forward);
                if (next == null) break;
                // Use the same geometric upper bound as Create's own belt connector.
                if (seen.size() > 1000 || !seen.add(next)) {
                    complete = false;
                    break;
                }
                Segment part = segment(schematic, next);
                if (part == null || !previous.pos.equals(BeltBlock.nextSegmentPosition(part.state, next, !forward))) {
                    complete = false;
                    break;
                }
                if (forward) chain.add(part); else chain.add(0, part);
                previous = part;
            }
        }
        if (chain.stream().noneMatch(Segment::tiered)) return null;
        if (!complete || chain.size() < 2 || chain.get(0).state.getValue(BeltBlock.PART) != BeltPart.START
                || chain.get(chain.size() - 1).state.getValue(BeltBlock.PART) != BeltPart.END)
            return Plan.INVALID;
        List<Segment> last = chain.stream()
                .filter(s -> AllBlocks.BELT.has(SchematicannonBlockEntity.stripBeltIfNotLast(s.state))).toList();
        if (last.size() != 1) return Plan.INVALID;
        if (last.get(0) == chain.get(chain.size() - 1)) Collections.reverse(chain);
        else if (last.get(0) != chain.get(0)) return Plan.INVALID;

        // The native flight rebuilds a straight belt. Reject malformed paths
        // before collecting payment, rather than projecting them onto other blocks.
        Segment endpoint = chain.get(0);
        BlockPos step = BeltBlock.nextSegmentPosition(endpoint.state, BlockPos.ZERO,
                endpoint.state.getValue(BeltBlock.PART) == BeltPart.START);
        if (step == null) return Plan.INVALID;
        for (int i = 0; i < chain.size(); i++) {
            Segment part = chain.get(i);
            if (!part.pos.equals(endpoint.pos.offset(step.getX() * i, step.getY() * i, step.getZ() * i))
                    || part.state.getValue(BeltBlock.SLOPE) != endpoint.state.getValue(BeltBlock.SLOPE)
                    || part.state.getValue(BeltBlock.HORIZONTAL_FACING) != endpoint.state.getValue(BeltBlock.HORIZONTAL_FACING))
                return Plan.INVALID;
        }

        List<ItemRequirement.StackRequirement> payment = new ArrayList<>();
        for (Segment part : chain) {
            ItemRequirement requirement = ItemRequirement.of(part.state, part.entity);
            if (requirement.isInvalid()) return Plan.INVALID;
            if (part.pulley() && (part.shaft.isEmpty()
                    || requirement.getRequiredItems().stream().filter(r -> r.matches(part.shaft))
                        .mapToInt(r -> r.stack.getCount()).sum() != 1))
                return Plan.INVALID;
            for (var required : requirement.getRequiredItems()) {
                // Durability is supported by the ordinary shot transaction, but
                // a belt's long-lived refundable escrow must contain physical items.
                if (required.usage != ItemRequirement.ItemUseType.CONSUME) return Plan.INVALID;
                if (!required.stack.isEmpty()) payment.add(required);
            }
        }
        return new Plan(List.copyOf(chain), new ItemRequirement(payment));
    }

    private static Segment segment(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!AllBlocks.BELT.has(state) || !(level.getBlockEntity(pos) instanceof BeltBlockEntity entity))
            return null;
        return new Segment(pos.immutable(), state, entity, state.getValue(BeltBlock.PART) == BeltPart.MIDDLE
                ? ItemStack.EMPTY : BeltPulleySourcePolicy.sourceStack(entity));
    }

    public static final class Plan {
        static final Plan INVALID = new Plan(List.of(), ItemRequirement.INVALID);
        private final List<Segment> chain;
        private final ItemRequirement payment;

        private Plan(List<Segment> chain, ItemRequirement payment) {
            this.chain = chain;
            this.payment = payment;
        }

        public boolean isInvalid() { return payment.isInvalid(); }

        public boolean isFinal(BlockPos pos) {
            return !chain.isEmpty() && chain.get(0).pos.equals(pos);
        }

        public ItemRequirement requirement(BlockPos pos) {
            return isFinal(pos) ? payment : ItemRequirement.INVALID;
        }

        public boolean canPlace(BlockPos pos, Level world, SchematicPrinter.PlacementPredicate predicate) {
            if (!isFinal(pos)) return false;
            boolean different = false;
            for (Segment part : chain) {
                BlockPos at = part.pos;
                if (!world.isLoaded(at) || !world.getWorldBorder().isWithinBounds(at)) return false;
                BlockState existing = world.getBlockState(at);
                if (existing.getDestroySpeed(world, at) == -1) return false;
                if (existing != part.state || part.pulley() && !sameShaft(part.shaft,
                        BeltPulleySourcePolicy.sourceStack(world.getBlockEntity(at)))) different = true;
                if (!predicate.shouldPlace(at, part.state, part.entity, existing, null,
                        part.state.isRedstoneConductor(part.entity.getLevel(), at))) return false;
            }
            return different;
        }

        public CasingType[] casings() {
            return chain.stream().map(s -> s.entity.casing).toArray(CasingType[]::new);
        }

        public boolean allLoaded(Level world) {
            return chain.stream().allMatch(part -> world.isLoaded(part.pos));
        }

        public boolean requiresChanges(Level world) {
            return chain.stream().anyMatch(part -> world.getBlockState(part.pos) != part.state
                    || part.pulley() && !sameShaft(part.shaft,
                        BeltPulleySourcePolicy.sourceStack(world.getBlockEntity(part.pos))));
        }

        /** Existing block entities may have irreversible onRemove side effects. */
        public boolean canStage(Level world) {
            return chain.stream().noneMatch(part -> world.getBlockState(part.pos).hasBlockEntity()
                    || !world.getWorldBorder().isWithinBounds(part.pos)
                    || world.getBlockState(part.pos).getDestroySpeed(world, part.pos) == -1);
        }

        public CompoundTag flightData(Level world) {
            ListTag shafts = new ListTag();
            for (Segment part : chain) {
                CompoundTag identity = new CompoundTag();
                if (part.pulley()) {
                    identity.putString("Item", BuiltInRegistries.ITEM.getKey(part.shaft.getItem()).toString());
                    Tier tier = TierUpgradeItemData.getTier(part.shaft);
                    if (tier != null) identity.putString("Tier", TierRegistry.getId(tier).toString());
                }
                identity.put("State", NbtUtils.writeBlockState(part.state));
                identity.put("Previous", NbtUtils.writeBlockState(world.getBlockState(part.pos)));
                shafts.add(identity);
            }
            CompoundTag tag = new CompoundTag();
            tag.put(PAYLOAD, shafts);
            return tag;
        }
    }

    private static boolean sameShaft(ItemStack a, ItemStack b) {
        return a.is(b.getItem()) && Objects.equals(TierUpgradeItemData.getTier(a), TierUpgradeItemData.getTier(b));
    }

    public static boolean hasPayload(LaunchedItem.ForBelt flight) {
        return flight.data != null && flight.data.contains(PAYLOAD);
    }

    private static final String PAID = "CreateTiersPayment";
    private static final String ORIGIN = "CreateTiersOrigin";
    private static final String RECOVERING = "CreateTiersRecovering";
    private static final String ROLLBACK = "CreateTiersRollback";
    private static final String DETACHED = "CreateTiersDetached";
    private static final String POSITIONS = "CreateTiersRecoveryPositions";
    private static final String COMMITTED = "CreateTiersCommitted";
    static final String CONFLICT = "CreateTiersRollbackConflict";

    public static void recordPayment(Level world, LaunchedItem.ForBelt flight,
            BlockPos origin, List<ItemStack> paid) {
        flight.data.putIntArray(ORIGIN, new int[]{origin.getX(), origin.getY(), origin.getZ()});
        var id = ((com.createtiers.api.TierSchematicFlightAccess) flight).createtiers$flightTransaction();
        if (id != null) flight.data.putUUID("CreateTiersTransaction", id);
        ListTag receipts = new ListTag();
        for (ItemStack stack : paid) receipts.add(TierSchematicRecovery.save(world, stack));
        TierSchematicEscrow.assignReceiptIds(receipts, TierSchematicEscrow.transaction(flight.data));
        flight.data.put(PAID, receipts);
    }

    public static void detach(ServerLevel level, BlockPos owner, LaunchedItem.ForBelt flight) {
        if (!hasPayload(flight) || flight.data.getBoolean(COMMITTED) || flight.data.getBoolean(DETACHED)) return;
        CompoundTag data = flight.data;
        var id = ((com.createtiers.api.TierSchematicFlightAccess) flight).createtiers$flightTransaction();
        if (id != null) {
            if (data.hasUUID("CreateTiersTransaction") && !id.equals(data.getUUID("CreateTiersTransaction"))) {
                data.putUUID("CreateTiersConflictingTransaction", data.getUUID("CreateTiersTransaction"));
                conflict(data, owner, "Conflicting flight and payment identities", () -> {});
            }
            data.putUUID("CreateTiersTransaction", id);
        }
        if (!data.contains(PAID, Tag.TAG_LIST) && !data.contains(CONFLICT))
            conflict(data, owner, "Missing original payment receipts", () -> {});
        data.putBoolean(DETACHED, true);
        data.putBoolean(RECOVERING, true);
        data.putLongArray(POSITIONS, positions(flight).stream().mapToLong(BlockPos::asLong).toArray());
        ListTag segments = data.getList(PAYLOAD, Tag.TAG_COMPOUND);
        for (int i = 0; i < segments.size(); i++)
            if (segments.getCompound(i).getBoolean("Written")) data.putBoolean(ROLLBACK, true);
        TierSchematicEscrowData.get(level).holdFlight(level, owner, data);
        TierSchematicJournal.get(level).boundary("escrow-publication", TierSchematicEscrow.transaction(data));
    }

    static boolean recoverDetached(ServerLevel world, BlockPos origin, CompoundTag data, java.util.UUID owner, Runnable dirty,
                                   java.util.function.BooleanSupplier owned, java.util.function.Consumer<java.util.UUID> retire) {
        if (data.getBoolean(COMMITTED) || data.contains(CONFLICT)) return true;
        if (data.getBoolean(ROLLBACK)) {
            ListTag segments = data.getList(PAYLOAD, Tag.TAG_COMPOUND);
            List<BlockPos> positions = new ArrayList<>();
            for (long pos : data.getLongArray(POSITIONS)) positions.add(BlockPos.of(pos));
            // A partial construction is never refunded until its own writes
            // are restored. Unavailable chunks keep the detached escrow pending.
            if (positions.size() != segments.size()) {
                conflict(data, origin, "Missing recovery positions", dirty);
                return true;
            }
            Rollback result = rollback(world, positions, segments, data, dirty, owned);
            if (result == Rollback.WAIT) return false;
            if (result == Rollback.CONFLICT) return true;
            data.remove(ROLLBACK);
            dirty.run();
        }
        if (!data.contains(PAID, Tag.TAG_LIST)) return true;
        return TierSchematicEscrow.deliver(world, origin, data.getList(PAID, Tag.TAG_COMPOUND), TierSchematicEscrow.transaction(data), owner, dirty, owned, retire);
    }

    private static BlockPos origin(LaunchedItem.ForBelt flight) {
        int[] coordinates = flight.data.getIntArray(ORIGIN);
        return coordinates.length == 3 ? new BlockPos(coordinates[0], coordinates[1], coordinates[2]) : null;
    }

    private static SchematicannonBlockEntity cannon(Level world, LaunchedItem.ForBelt flight) {
        if (flight.data.getBoolean(DETACHED)) return null;
        BlockPos at = origin(flight);
        return at != null && world.isLoaded(at)
                && world.getBlockEntity(at) instanceof SchematicannonBlockEntity cannon ? cannon : null;
    }

    private static void updateStatus(Level world, LaunchedItem.ForBelt flight, String status, boolean failed) {
        SchematicannonBlockEntity cannon = cannon(world, flight);
        if (cannon == null) return;
        if (!failed && "targetNotLoaded".equals(status) && status.equals(cannon.statusMsg)) return;
        cannon.statusMsg = status;
        if (failed) {
            cannon.state = SchematicannonBlockEntity.State.STOPPED;
            cannon.positionNotLoaded = false;
            cannon.missingItem = null;
        }
        cannon.sendUpdate = true;
        cannon.setChanged();
    }

    private static ItemStack readShaft(CompoundTag identity) {
        if (!identity.contains("Item")) return ItemStack.EMPTY;
        ResourceLocation itemId = ResourceLocation.tryParse(identity.getString("Item"));
        if (itemId == null) return ItemStack.EMPTY;
        ItemStack shaft = new ItemStack(BuiltInRegistries.ITEM.get(itemId));
        if (!BeltPulleySourcePolicy.isShaftStack(shaft)) return ItemStack.EMPTY;
        if (identity.contains("Tier")) {
            ResourceLocation tierId = ResourceLocation.tryParse(identity.getString("Tier"));
            Tier tier = tierId == null ? null : TierRegistry.get(tierId);
            if (tier == null || !AttachedTierAuthorization.isRegisteredForItem(shaft.getItem(), tierId))
                return ItemStack.EMPTY;
            shaft = TierUpgradeItemData.upgradedCopy(shaft, tier);
        }
        return shaft;
    }

    private static List<BlockPos> positions(LaunchedItem.ForBelt flight) {
        if (flight.length < 2 || flight.length > 1000 || !AllBlocks.BELT.has(flight.state)) return List.of();
        BlockPos step = BeltBlock.nextSegmentPosition(flight.state, BlockPos.ZERO,
                flight.state.getValue(BeltBlock.PART) == BeltPart.START);
        if (step == null) return List.of();
        List<BlockPos> positions = new ArrayList<>();
        for (int i = 0; i < flight.length; i++)
            positions.add(flight.target.offset(step.getX() * i, step.getY() * i, step.getZ() * i));
        return positions;
    }

    /**
     * Called instead of Create's unconditional place/finish path once the flight
     * reaches its target. A false result retains the serialized escrow in flight.
     */
    public static boolean finishFlight(Level world, LaunchedItem.ForBelt flight) {
        if (!(world instanceof ServerLevel server)) return false;
        // The world queue is the sole owner after permanent cannon removal.
        if (flight.data.getBoolean(DETACHED) || flight.data.getBoolean(COMMITTED)) return true;
        var journal = TierSchematicJournal.get(server);
        var id = TierSchematicEscrow.transaction(flight.data);
        BlockPos ownerPosition = origin(flight);
        if (ownerPosition == null) ownerPosition = flight.target;
        if (journal.isDiscarded(id)) return true;
        if (journal.isAmbiguous(id) || journal.blockedAt(server, ownerPosition)) return false;
        if (!journal.isAdmitted(id) && !journal.admit(server, id, ownerPosition, flight.target, "belt-flight", flight.data.toString()).ready())
            return false;
        ListTag segments = flight.data.getList(PAYLOAD, Tag.TAG_COMPOUND);
        List<BlockPos> positions = positions(flight);
        if (flight.data.getBoolean(RECOVERING)) {
            if (flight.data.getBoolean(ROLLBACK)) {
                Runnable dirty = () -> markDirty(world, flight);
                Rollback result;
                if (positions.size() != segments.size()) {
                    conflict(flight.data, flight.target, "Missing recovery positions", dirty);
                    result = Rollback.CONFLICT;
                } else result = rollback(world, positions, segments, flight.data, dirty, () -> !flight.data.getBoolean(DETACHED));
                if (result == Rollback.WAIT) return false;
                if (result == Rollback.CONFLICT) {
                    updateStatus(world, flight, "createtiersRollbackConflict", true);
                    BlockPos owner = origin(flight);
                    if (owner == null) owner = flight.target;
                    detach(server, owner, flight);
                    return true;
                }
                flight.data.remove(ROLLBACK);
                markDirty(world, flight);
            }
            if (flight.data.getBoolean(DETACHED)) return true;
            return refund(server, flight);
        }

        if (positions.size() != segments.size() || positions.isEmpty()
                || flight.casings == null || flight.casings.length != segments.size())
            return fail(world, flight, false);
        for (BlockPos pos : positions)
            if (!world.isLoaded(pos)) {
                updateStatus(world, flight, "targetNotLoaded", false);
                return false;
            }

        List<ItemStack> shafts = new ArrayList<>();
        List<BlockState> desired = new ArrayList<>();
        for (int i = 0; i < positions.size(); i++) {
            BlockPos at = positions.get(i);
            CompoundTag identity = segments.getCompound(i);
            BlockState existing = world.getBlockState(at);
            // Never overwrite a destination that changed after admission, nor
            // remove an inventory or an existing connected belt as a side effect.
            if (!identity.contains("Previous", Tag.TAG_COMPOUND)
                    || !identity.contains("State", Tag.TAG_COMPOUND)
                    || !NbtUtils.writeBlockState(existing).equals(identity.getCompound("Previous"))
                    || !world.getWorldBorder().isWithinBounds(at)
                    || existing.getDestroySpeed(world, at) == -1 || existing.hasBlockEntity())
                return fail(world, flight, false);
            ItemStack shaft = readShaft(identity);
            BlockState state = TierSchematicRecovery.readState(world, identity.getCompound("State"));
            if (!AllBlocks.BELT.has(state)
                    || (state.getValue(BeltBlock.PART) == BeltPart.MIDDLE) != shaft.isEmpty()
                    || (i == 0 || i == positions.size() - 1) && shaft.isEmpty())
                return fail(world, flight, false);
            // Match native Create's destination-water handling, not copied fluid.
            state = state.setValue(BeltBlock.CASING, flight.casings[i] != CasingType.NONE)
                    .setValue(BlockStateProperties.WATERLOGGED, world.getFluidState(at).is(Fluids.WATER));
            shafts.add(shaft);
            desired.add(state);
        }
        // Validate the complete geometry before invoking native belt init.
        for (int i = 0; i < positions.size(); i++) {
            BlockPos at = positions.get(i);
            boolean forward = flight.state.getValue(BeltBlock.PART) == BeltPart.START;
            BlockPos next = BeltBlock.nextSegmentPosition(desired.get(i), at, forward);
            if (!Objects.equals(next, i + 1 == positions.size() ? null : positions.get(i + 1)))
                return fail(world, flight, false);
            BlockPos previous = BeltBlock.nextSegmentPosition(desired.get(i), at, !forward);
            if (!Objects.equals(previous, i == 0 ? null : positions.get(i - 1)))
                return fail(world, flight, false);
        }

        for (int i = 0; i < positions.size(); i++) {
            BlockPos at = positions.get(i);
            CompoundTag identity = segments.getCompound(i);
            if (!stageSegment(world, at, desired.get(i), shafts.get(i), flight.casings[i],
                    identity, () -> markDirty(world, flight)))
                return fail(world, flight, true);
            TierSchematicJournal.get(server).boundary("staging", id);
            if (flight.data.getBoolean(DETACHED)) return true;
        }

        BlockPos controller = flight.state.getValue(BeltBlock.PART) == BeltPart.START
                ? positions.get(0) : positions.get(positions.size() - 1);
        BeltBlock.initBelt(world, controller);
        if (flight.data.getBoolean(DETACHED)) return true;
        for (int i = 0; i < positions.size(); i++) {
            BlockPos at = positions.get(i);
            if (!TierSchematicWrite.unchanged(world, at, segments.getCompound(i))
                    || !matchesSegment(world, at, desired.get(i), shafts.get(i), flight.casings[i])
                    || !(world.getBlockEntity(at) instanceof BeltBlockEntity belt)
                    || belt.beltLength != positions.size() || !controller.equals(belt.getController()))
                return fail(world, flight, true);
        }
        // Commit before neighbor callbacks: a callback may destroy the cannon.
        // An already-committed belt must never enter the detached refund queue.
        flight.data.putBoolean(COMMITTED, true);
        flight.data.remove(PAID);
        markDirty(world, flight);
        TierSchematicJournal.get(server).boundary("commit", id);
        for (int i = 0; i < positions.size(); i++)
            TierSchematicWrite.release(world, positions.get(i), segments.getCompound(i));
        for (BlockPos at : positions)
            world.updateNeighborsAt(at, world.getBlockState(at).getBlock());
        updateStatus(world, flight, "placing", false);
        return true;
    }

    public static boolean stageSegment(Level world, BlockPos at, BlockState desired, ItemStack shaft,
            CasingType casing, CompoundTag journal, Runnable dirty) {
        if (!TierSchematicWrite.place(world, at, desired, journal, dirty)
                || !(world.getBlockEntity(at) instanceof BeltBlockEntity belt)) return false;
        if (!shaft.isEmpty()) BeltPulleySourcePolicy.restoreStack(world, at, shaft);
        belt.setCasingType(casing);
        if (!TierSchematicWrite.owns(world, at, journal)
                || !matchesSegment(world, at, desired, shaft, casing)) return false;
        TierSchematicWrite.recordIdentity(world, at, journal);
        dirty.run();
        return true;
    }

    private static boolean matchesSegment(Level world, BlockPos at, BlockState state, ItemStack shaft,
            CasingType casing) {
        return world.getBlockState(at) == state
                && world.getBlockEntity(at) instanceof BeltBlockEntity belt
                && belt.casing == casing
                && (shaft.isEmpty() || sameShaft(shaft, BeltPulleySourcePolicy.sourceStack(belt)));
    }

    private static boolean fail(Level world, LaunchedItem.ForBelt flight, boolean wrote) {
        if (flight.data.getBoolean(DETACHED)) return true;
        flight.data.putBoolean(RECOVERING, true);
        if (wrote) flight.data.putBoolean(ROLLBACK, true);
        updateStatus(world, flight, "schematicErrored", true);
        return finishFlight(world, flight);
    }

    private enum Rollback { COMPLETE, WAIT, CONFLICT }

    private static void conflict(CompoundTag data, BlockPos pos, String reason, Runnable dirty) {
        CompoundTag detail = new CompoundTag();
        detail.putLong("Position", pos.asLong());
        detail.putString("Reason", reason);
        data.put(CONFLICT, detail);
        dirty.run();
    }

    /**
     * Check all outstanding writes before restoring any. A matching state or
     * original coordinate alone proves nothing: an external break may already
     * have recovered paid materials. Only this attempt's persisted BE lease
     * authorizes removal. Successfully restored writes are journaled separately.
     */
    private static Rollback rollback(Level world, List<BlockPos> positions, ListTag segments,
            CompoundTag data, Runnable dirty, java.util.function.BooleanSupplier owned) {
        boolean waiting = false;
        for (int i = 0; i < positions.size(); i++) {
            CompoundTag entry = segments.getCompound(i);
            if (!entry.getBoolean("Written")) continue;
            BlockPos at = positions.get(i);
            if (!world.isLoaded(at)) {
                waiting = true;
                continue;
            }
            if (!TierSchematicWrite.unchanged(world, at, entry)) {
                conflict(data, at, "Staged belt was removed, replaced or changed externally", dirty);
                return Rollback.CONFLICT;
            }
        }
        if (waiting) return Rollback.WAIT;

        for (int i = 0; i < positions.size(); i++) {
            CompoundTag entry = segments.getCompound(i);
            if (!entry.getBoolean("Written")) continue;
            BlockPos at = positions.get(i);
            if (!owned.getAsBoolean() || !world.isLoaded(at)) return Rollback.WAIT;
            if (!TierSchematicWrite.unchanged(world, at, entry)) {
                conflict(data, at, "Staged belt changed during rollback", dirty);
                return Rollback.CONFLICT;
            }
            BlockState original = TierSchematicRecovery.readState(world, entry.getCompound("Previous"));
            if (!world.setBlock(at, original, TierSchematicWrite.FLAGS) || world.getBlockState(at) != original) {
                if (!TierSchematicWrite.unchanged(world, at, entry)) {
                    conflict(data, at, "Restore did not complete and the staged belt is no longer owned", dirty);
                    return Rollback.CONFLICT;
                }
                return Rollback.WAIT;
            }
            entry.remove("Written");
            entry.putBoolean("Restored", true);
            dirty.run();
        }
        return Rollback.COMPLETE;
    }

    private static void markDirty(Level world, LaunchedItem.ForBelt flight) {
        SchematicannonBlockEntity owner = cannon(world, flight);
        if (owner != null) owner.setChanged();
        else if (flight.data.getBoolean(DETACHED) && world instanceof ServerLevel server)
            TierSchematicEscrowData.get(server).setDirty();
    }

    private static boolean refund(ServerLevel world, LaunchedItem.ForBelt flight) {
        BlockPos origin = origin(flight);
        // Missing escrow is not permission to synthesize items.
        if (origin == null || !flight.data.contains(PAID, Tag.TAG_LIST)) return false;
        var id = TierSchematicEscrow.transaction(flight.data);
        boolean complete = TierSchematicEscrow.deliver(world, origin,
                flight.data.getList(PAID, Tag.TAG_COMPOUND), id, id,
                () -> markDirty(world, flight), () -> !flight.data.getBoolean(DETACHED), receipt -> {
                    if (flight.data.getBoolean(DETACHED))
                        TierSchematicEscrowData.get(world).retireTransferred(flight.data, receipt);
                });
        if (complete) updateStatus(world, flight, "schematicErrored", true);
        return complete || flight.data.getBoolean(DETACHED);
    }
}
