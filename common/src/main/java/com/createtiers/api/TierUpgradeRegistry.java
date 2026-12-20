package com.createtiers.api;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.fluids.hosePulley.HosePulleyBlockEntity;
import com.createtiers.compat.AdditionalLogistics;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.content.kinetics.gauge.GaugeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Startup registry of item/tier variants that Create Tiers is allowed to create.
 *
 * <p>Registration authorizes a variant; it does not prescribe how a pack obtains it.
 * A registration may optionally request the built-in fallback recipe, while KubeJS
 * and other integrations can use the same registered output in any recipe type.</p>
 */
public final class TierUpgradeRegistry {

    public record Registration(ResourceLocation itemId, ResourceLocation tierId, boolean defaultRecipe) {
        public Registration {
            Objects.requireNonNull(itemId, "Tier upgrade item id cannot be null");
            Objects.requireNonNull(tierId, "Tier upgrade tier id cannot be null");
        }
    }

    public static void validateDefaultRecipe(Registration upgrade, Tier tier) {
        if (upgrade.defaultRecipe() && !tier.generates(TierComponentFamily.SHAFTS))
            throw new IllegalArgumentException("Tier upgrade for '" + upgrade.itemId() + "' with tier '"
                    + upgrade.tierId() + "' requires the shafts component for its default recipe. "
                    + "Set defaultRecipe=false and supply a custom recipe.");
    }

    private record Key(ResourceLocation itemId, ResourceLocation tierId) {
    }

    private static final Map<Key, Registration> UPGRADES = new LinkedHashMap<>();
    private static boolean frozen;
    private static boolean targetsStable;
    private static volatile Map<Item, BlockEntityType<?>> validatedTypes = Map.of();
    private static volatile Map<Block, Set<ResourceLocation>> frozenAliases;

    private TierUpgradeRegistry() {
    }

    public static synchronized Registration register(ResourceLocation itemId, ResourceLocation tierId,
            boolean defaultRecipe) {
        Registration registration = new Registration(itemId, tierId, defaultRecipe);
        registerAll(List.of(registration));
        return registration;
    }

    /** Atomically register a collection of legal item/tier variants. */
    public static synchronized List<Registration> registerAll(Collection<Registration> registrations) {
        Objects.requireNonNull(registrations, "Tier upgrade registrations cannot be null");
        validateMutable();

        List<Registration> pending = new ArrayList<>(registrations);
        Set<Key> keys = new HashSet<>(UPGRADES.keySet());

        for (Registration registration : pending) {
            Objects.requireNonNull(registration, "Tier upgrade registration cannot be null");
            if (!TierRegistry.exists(registration.tierId())) {
                throw new IllegalArgumentException(
                        "Tier upgrade references unknown tier '" + registration.tierId() + "'");
            }
            validateDefaultRecipe(registration, TierRegistry.get(registration.tierId()));
            Key key = key(registration);
            if (!keys.add(key)) {
                throw new IllegalArgumentException(
                        "Tier upgrade for item '" + registration.itemId() + "' and tier '"
                                + registration.tierId() + "' is already registered");
            }
        }

        for (Registration registration : pending) {
            UPGRADES.put(key(registration), registration);
        }
        return List.copyOf(pending);
    }

    /**
     * Resolve and validate one upgrade target. Call only after item/block registries are stable.
     */
    public static void validateTarget(ResourceLocation itemId) {
        resolveKineticType(requireItem(itemId));
    }

    private static Item requireItem(ResourceLocation itemId) {
        Item item = BuiltInRegistries.ITEM.get(itemId);
        if (!itemId.equals(BuiltInRegistries.ITEM.getKey(item))) {
            throw new IllegalArgumentException("Unknown tier upgrade item '" + itemId + "'");
        }
        return item;
    }

    /** Recipe previews run before a client has loaded the world's server config. */
    public static BlockEntityType<?> requireKineticType(Item item) {
        BlockEntityType<?> type = validatedTypes.get(item);
        return type != null ? type : resolveKineticType(item);
    }

    private static BlockEntityType<?> resolveKineticType(Item item) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        if (!(item instanceof BlockItem blockItem)) {
            throw new IllegalArgumentException(
                    "Tier upgrade item '" + itemId + "' must be a block item");
        }

        var block = blockItem.getBlock();
        if (block instanceof GaugeBlock) {
            throw new IllegalArgumentException(
                    "Tier upgrade item '" + itemId + "' is a Create gauge; observation devices cannot be tier-upgraded");
        }
        if (block instanceof TieredNativeKineticBlock) {
            throw new IllegalArgumentException(
                    "Tier upgrade item '" + itemId + "' is already an intrinsic Create Tiers block");
        }
        if (!(block instanceof EntityBlock entityBlock)) {
            throw new IllegalArgumentException(
                    "Tier upgrade item '" + itemId + "' must have a block entity");
        }

        if (isConfigDependentNativeBlock(block)) return ((IBE<?>) block).getBlockEntityType();
        BlockEntity blockEntity = entityBlock.newBlockEntity(BlockPos.ZERO, AdditionalLogistics.validationState(block));
        if (!(blockEntity instanceof KineticBlockEntity kinetic)) {
            throw new IllegalArgumentException(
                    "Tier upgrade item '" + itemId + "' must be backed by a Create KineticBlockEntity");
        }
        if (kinetic instanceof ITieredBlockEntity tiered && tiered.getTier() != null) {
            throw new IllegalArgumentException(
                    "Tier upgrade item '" + itemId + "' already has an intrinsic Create Tiers tier");
        }
        return kinetic.getType();
    }

    // Both native entities access server config while constructing their behaviours.
    // Common setup runs before the client has that config. Check exact registered types
    // here and keep the full construction check for other blocks, including addons.
    static boolean isConfigDependentNativeBlock(Block block) {
        Class<? extends KineticBlockEntity> expected;
        if (block == AllBlocks.ROTATION_SPEED_CONTROLLER.get()) expected = SpeedControllerBlockEntity.class;
        else if (block == AllBlocks.HOSE_PULLEY.get()) expected = HosePulleyBlockEntity.class;
        else return false;
        if (!(block instanceof IBE<?> provider) || provider.getBlockEntityClass() != expected
                || !provider.getBlockEntityType().isValid(block.defaultBlockState()))
            throw new IllegalArgumentException("Invalid native block entity type for " + block);
        return true;
    }

    /**
     * Validate every registered target against the finalized Minecraft/Create registries.
     * Loader common-setup hooks call this before gameplay or generated recipes can consume
     * the registrations.
     */
    public static synchronized void validateTargets() {
        AddonRegistration.validate();
        TierComponentAdapters.finalizeAdapters();
        Map<Item, BlockEntityType<?>> validated = new IdentityHashMap<>();
        for (Registration registration : UPGRADES.values()) {
            Item item = requireItem(registration.itemId());
            if (validated.containsKey(item)) continue;
            validated.put(item, resolveKineticType(item));
            if (item instanceof BlockItem blockItem) {
                ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock());
                if (blockId != null && !"create".equals(blockId.getNamespace())
                        && TierComponentAdapters.get(blockItem.getBlock()) == null)
                    com.createtiers.CreateTiers.LOGGER.warn(
                            "Explicit upgrade {} has no addon adapter; only generic attached tier behavior is supported",
                            registration.itemId());
            }
        }
        validatedTypes = Collections.unmodifiableMap(validated);
        targetsStable = true;
        if (frozen) publishAliases();
    }

    private static void publishAliases() {
        Map<Block, Set<ResourceLocation>> aliases = new IdentityHashMap<>();
        for (Registration registration : UPGRADES.values()) {
            Item item = BuiltInRegistries.ITEM.get(registration.itemId());
            if (item instanceof BlockItem blockItem) {
                aliases.computeIfAbsent(blockItem.getBlock(), ignored -> new HashSet<>())
                        .add(registration.tierId());
            }
        }
        aliases.replaceAll((block, tiers) -> Set.copyOf(tiers));
        frozenAliases = Collections.unmodifiableMap(aliases);
    }

    /**
     * Authorize all item aliases of the same placed block, preserving identity
     * semantics. Never resolve an incomplete item registry into a frozen index.
     */
    public static boolean isRegisteredBlockAlias(Block block, ResourceLocation tierId) {
        if (block == null || tierId == null) return false;
        Map<Block, Set<ResourceLocation>> aliases = frozenAliases;
        if (aliases != null) return aliases.getOrDefault(block, Set.of()).contains(tierId);
        synchronized (TierUpgradeRegistry.class) {
            for (Registration registration : UPGRADES.values()) {
                if (!registration.tierId().equals(tierId)) continue;
                Item item = BuiltInRegistries.ITEM.get(registration.itemId());
                if (item instanceof BlockItem blockItem && blockItem.getBlock() == block) return true;
            }
        }
        return false;
    }

    private static Key key(Registration registration) {
        return new Key(registration.itemId(), registration.tierId());
    }

    private static void validateMutable() {
        if (frozen) {
            throw new IllegalStateException(
                    "Tier upgrade registry is frozen. Upgrade variants must be registered during startup scripts.");
        }
    }

    public static synchronized boolean isRegistered(ResourceLocation itemId, ResourceLocation tierId) {
        return UPGRADES.containsKey(new Key(itemId, tierId));
    }

    public static synchronized Registration get(ResourceLocation itemId, ResourceLocation tierId) {
        return UPGRADES.get(new Key(itemId, tierId));
    }

    public static synchronized List<Registration> getAll() {
        return List.copyOf(UPGRADES.values());
    }

    public static synchronized int size() {
        return UPGRADES.size();
    }

    public static synchronized void freeze() {
        frozen = true;
        if (targetsStable) publishAliases();
    }

    public static synchronized boolean isFrozen() {
        return frozen;
    }

    /** Testing only. */
    public static synchronized void unfreeze() {
        validatedTypes = Map.of();
        frozenAliases = null;
        frozen = false;
    }

    /** Testing only. */
    public static synchronized void clear() {
        validatedTypes = Map.of();
        frozenAliases = null;
        targetsStable = false;
        UPGRADES.clear();
        frozen = false;
    }
}
