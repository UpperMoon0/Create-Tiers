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
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.simpleRelays.AbstractSimpleShaftBlock;
import com.simibubi.create.content.schematics.SchematicPrinter;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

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
                if (!merge(payment, required)) return Plan.INVALID;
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

    /** Aggregate equivalent costs before Create's simulate-then-extract loop.
     * Reject ambiguous addon predicates instead of allowing overlapping simulations to double spend.
     */
    private static boolean merge(List<ItemRequirement.StackRequirement> payment,
            ItemRequirement.StackRequirement required) {
        if (required.usage != ItemRequirement.ItemUseType.CONSUME || required.stack.isEmpty()) return false;
        boolean tiered = required instanceof TierSchematicRequirements.TierRequirement;
        if (tiered && !((TierSchematicRequirements.TierRequirement) required).hasStandardPredicate()
                || !tiered && required.getClass() != ItemRequirement.StackRequirement.class)
            return false;
        for (var existing : payment) {
            boolean same = existing instanceof TierSchematicRequirements.TierRequirement a
                    && required instanceof TierSchematicRequirements.TierRequirement b && a.sameMaterial(b)
                    || existing.getClass() == ItemRequirement.StackRequirement.class
                    && required.getClass() == ItemRequirement.StackRequirement.class
                    && existing.stack.is(required.stack.getItem());
            if (same) {
                existing.stack.grow(required.stack.getCount());
                return true;
            }
            if (existing.matches(required.stack) || required.matches(existing.stack)) return false;
        }
        payment.add(tiered ? ((TierSchematicRequirements.TierRequirement) required).withCount(required.stack.getCount())
                : new ItemRequirement.StackRequirement(required.stack.copy(), required.usage));
        return true;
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

        public CompoundTag flightData() {
            ListTag shafts = new ListTag();
            for (Segment part : chain) {
                CompoundTag identity = new CompoundTag();
                if (part.pulley()) {
                    identity.putString("Item", BuiltInRegistries.ITEM.getKey(part.shaft.getItem()).toString());
                    Tier tier = TierUpgradeItemData.getTier(part.shaft);
                    if (tier != null) identity.putString("Tier", TierRegistry.getId(tier).toString());
                }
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

    /** Server-only placement of the already-paid and persisted payload. */
    public static void place(Level world, LaunchedItem.ForBelt flight) {
        if (world.isClientSide) return;
        ListTag encoded = flight.data.getList(PAYLOAD, Tag.TAG_COMPOUND);
        if (flight.length < 2 || encoded.size() != flight.length || flight.casings.length != flight.length) return;
        List<ItemStack> shafts = new ArrayList<>();
        BlockPos offset = BeltBlock.nextSegmentPosition(flight.state, BlockPos.ZERO,
                flight.state.getValue(BeltBlock.PART) == BeltPart.START);
        if (offset == null) return;
        for (int i = 0; i < encoded.size(); i++) {
            CompoundTag identity = encoded.getCompound(i);
            BlockPos at = flight.target.offset(offset.getX() * i, offset.getY() * i, offset.getZ() * i);
            if (!world.isLoaded(at) || !world.getWorldBorder().isWithinBounds(at)
                    || world.getBlockState(at).getDestroySpeed(world, at) == -1) return;
            if (!identity.contains("Item")) {
                if (i == 0 || i == encoded.size() - 1) return;
                shafts.add(ItemStack.EMPTY);
                continue;
            }
            ResourceLocation itemId = ResourceLocation.tryParse(identity.getString("Item"));
            if (itemId == null) return;
            ItemStack shaft = new ItemStack(BuiltInRegistries.ITEM.get(itemId));
            if (!BeltPulleySourcePolicy.isShaftStack(shaft)) return;
            if (identity.contains("Tier")) {
                ResourceLocation tierId = ResourceLocation.tryParse(identity.getString("Tier"));
                Tier tier = tierId == null ? null : TierRegistry.get(tierId);
                if (tier == null || !AttachedTierAuthorization.isRegisteredForItem(shaft.getItem(), tierId)) return;
                shaft = TierUpgradeItemData.upgradedCopy(shaft, tier);
            }
            shafts.add(shaft);
        }
        Direction.Axis axis = flight.state.getValue(BeltBlock.SLOPE) == BeltSlope.SIDEWAYS ? Direction.Axis.Y
                : flight.state.getValue(BeltBlock.HORIZONTAL_FACING).getClockWise().getAxis();
        for (int i = 0; i < shafts.size(); i++) {
            BlockPos at = flight.target.offset(offset.getX() * i, offset.getY() * i, offset.getZ() * i);
            ItemStack shaft = shafts.get(i);
            if (shaft.isEmpty()) {
                // An existing shaft here must not silently add an unpaid pulley.
                if (world.getBlockState(at).getBlock() instanceof AbstractSimpleShaftBlock)
                    world.destroyBlock(at, false);
                continue;
            }
            Block block = ((BlockItem) shaft.getItem()).getBlock();
            world.setBlockAndUpdate(at, block.defaultBlockState().setValue(AbstractSimpleShaftBlock.AXIS, axis));
            BeltPulleySourcePolicy.restoreStack(world, at, shaft);
        }
        int last = shafts.size() - 1;
        BeltConnectorItem.createBelts(world, flight.target,
                flight.target.offset(offset.getX() * last, offset.getY() * last, offset.getZ() * last));
        for (int i = 0; i < shafts.size(); i++) {
            BlockPos at = flight.target.offset(offset.getX() * i, offset.getY() * i, offset.getZ() * i);
            BlockEntity entity = world.getBlockEntity(at);
            if (entity instanceof BeltBlockEntity belt) {
                if (!shafts.get(i).isEmpty()) BeltPulleySourcePolicy.restoreStack(world, at, shafts.get(i));
                belt.setCasingType(flight.casings[i]);
            }
        }
    }
}
