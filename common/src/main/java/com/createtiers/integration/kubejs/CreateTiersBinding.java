package com.createtiers.integration.kubejs;

import com.createtiers.Compat;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** KubeJS startup-script API for registering Create Tiers tiers. */
public class CreateTiersBinding {

    private static final Logger LOGGER = LoggerFactory.getLogger("CreateTiers/KubeJS");

    public static void registerTiers(List<Map<String, Object>> tiers) {
        if (tiers == null) {
            throw new IllegalArgumentException("CreateTiers.registerTiers requires a tier list");
        }

        Map<ResourceLocation, Tier> registrations = new LinkedHashMap<>();
        for (int index = 0; index < tiers.size(); index++) {
            Map<String, Object> tierData = tiers.get(index);
            if (tierData == null) {
                throw new IllegalArgumentException("Create Tiers tier entry #" + index + " cannot be null");
            }

            BatchRegistrationSchema.validateTier(tierData, index);
            String name = requireString(tierData, "name", index);
            Integer legacyLevel = null;
            if (tierData.containsKey("level")) {
                legacyLevel = requireNumber(tierData, "level", index);
                LOGGER.warn("Ignoring legacy 'level' for progression in tier entry #{} ({}). Remove 'level' from the startup script "
                        + "and restart the game and server. Progression uses maxRPM and maxSU.", index, name);
            }
            int maxRPM = requireNumber(tierData, "maxRPM", index);
            int maxSU = requireNumber(tierData, "maxSU", index);
            int shaftColor = optionalNumber(tierData, "shaftColor", 0xFFFFFF, index);
            int cogwheelColor = optionalNumber(tierData, "cogwheelColor", shaftColor, index);
            String displayName = optionalString(tierData, "displayName", name, index);

            ResourceLocation id = rl("createtiers", name);
            Tier tier = Tier.builder().legacyLevel(legacyLevel).name(name).maxRPM(maxRPM).maxSU(maxSU)
                    .shaftColor(shaftColor).cogwheelColor(cogwheelColor).displayName(displayName)
                    .specialized(optionalBoolean(tierData, "specialized", false, index))
                    .components(BatchRegistrationSchema.components(tierData, index))
                    .visuals(BatchRegistrationSchema.visuals(tierData, index)).build();
            if (registrations.putIfAbsent(id, tier) != null) {
                throw fieldError(index, "name", "duplicates another tier in this batch");
            }
        }

        TierRegistry.registerAll(registrations);
        LOGGER.info("Registered {} tiers via registerTiers batch call", tiers.size());
    }

    public static void registerTier(String name, int maxRPM, int maxSU) {
        registerTierStyled(name, maxRPM, maxSU, 0xFFFFFF, 0xFFFFFF, name);
    }

    // The old positional API always had level before RPM. Keep these arities
    // separate from registerTierStyled so an old argument cannot shift a limit.
    @Deprecated
    public static void registerTier(String name, int level, int rpm, int su) {
        registerTier(name, level, rpm, su, 0xffffff);
    }

    @Deprecated
    public static void registerTier(String name, int level, int rpm, int su, int color) {
        registerTier(name, level, rpm, su, color, color, name);
    }

    @Deprecated
    public static void registerTier(String name, int level, int rpm, int su, int color, String label) {
        registerTier(name, level, rpm, su, color, color, label);
    }

    @Deprecated
    public static void registerTier(String name, int level, int rpm, int su, int shaft, int cog) {
        registerTier(name, level, rpm, su, shaft, cog, name);
    }

    @Deprecated
    public static void registerTier(String name, int level, int rpm, int su, int shaft, int cog, String label) {
        requireDirectName(name, "name");
        LOGGER.warn("Legacy level for {}. Use registerTierStyled(name, rpm, su, shaft, cog, label) and restart.", name);
        TierRegistry.register(rl("createtiers", name), Tier.builder().name(name).legacyLevel(level)
                .maxRPM(rpm).maxSU(su).shaftColor(shaft).cogwheelColor(cog).displayName(label).build());
    }

    @Deprecated
    public static void registerCustomTier(String namespace, String name, int level, int rpm, int su, int color) {
        registerCustomTier(namespace, name, level, rpm, su, color, color);
    }

    @Deprecated
    public static void registerCustomTier(String namespace, String name, int level, int rpm, int su, int shaft, int cog) {
        requireDirectName(namespace, "namespace");
        requireDirectName(name, "name");
        LOGGER.warn("Legacy level for {}:{}. Use registerCustomTierStyled without level and restart.", namespace, name);
        TierRegistry.register(rl(namespace, name), Tier.builder().name(name).legacyLevel(level)
                .maxRPM(rpm).maxSU(su).shaftColor(shaft).cogwheelColor(cog).build());
    }

    @Deprecated
    public static Tier getTierByLevel(int level) {
        return TierRegistry.getAllTiers().stream().filter(tier -> Integer.valueOf(level).equals(tier.getTier()))
                .findFirst().orElse(null);
    }

    public static void registerTierStyled(String name, int maxRPM, int maxSU, int color, String displayName) {
        registerTierStyled(name, maxRPM, maxSU, color, color, displayName);
    }

    public static void registerTierStyled(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor,
            String displayName) {
        requireDirectName(name, "name");
        ResourceLocation id = rl("createtiers", name);
        Tier tier = createTier(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName);

        TierRegistry.register(id, tier);
        LOGGER.info("Registered tier '{}' via KubeJS: maxRPM={}, maxSU={}", name, maxRPM, maxSU);
    }

    /**
     * Registers a custom lookup id. Generated component registry names still use {@code name},
     * so names must remain globally unique across all tier namespaces.
     */
    public static void registerCustomTier(String namespace, String name, int maxRPM, int maxSU) {
        registerCustomTierStyled(namespace, name, maxRPM, maxSU, 0xFFFFFF, 0xFFFFFF, name);
    }

    public static void registerCustomTierStyled(String namespace, String name, int maxRPM, int maxSU, int color,
            String displayName) {
        registerCustomTierStyled(namespace, name, maxRPM, maxSU, color, color, displayName);
    }

    public static void registerCustomTierStyled(String namespace, String name, int maxRPM, int maxSU,
            int shaftColor, int cogwheelColor, String displayName) {
        requireDirectName(namespace, "namespace");
        requireDirectName(name, "name");
        ResourceLocation id = rl(namespace, name);
        Tier tier = createTier(name, maxRPM, maxSU, shaftColor, cogwheelColor, displayName);

        TierRegistry.register(id, tier);
        LOGGER.info("Registered custom tier '{}:{}' via KubeJS: maxRPM={}, maxSU={}",
                namespace, name, maxRPM, maxSU);
    }

    public static void registerTierUpgrade(String item, String tier) {
        registerTierUpgrade(item, tier, true);
    }

    public static void registerTierUpgrade(String item, String tier, boolean defaultRecipe) {
        ResourceLocation itemId = parseResourceLocation(item, "item", false);
        ResourceLocation tierId = parseResourceLocation(tier, "tier", true);
        TierUpgradeRegistry.register(itemId, tierId, defaultRecipe);
        LOGGER.info("Registered tier upgrade '{} -> {}' (defaultRecipe={})", itemId, tierId, defaultRecipe);
    }

    public static void registerTierUpgrades(List<Map<String, Object>> upgrades) {
        if (upgrades == null) {
            throw new IllegalArgumentException("CreateTiers.registerTierUpgrades requires an upgrade list");
        }

        List<TierUpgradeRegistry.Registration> registrations = new java.util.ArrayList<>(upgrades.size());
        for (int index = 0; index < upgrades.size(); index++) {
            Map<String, Object> data = upgrades.get(index);
            if (data == null) {
                throw new IllegalArgumentException("Create Tiers tier upgrade entry #" + index + " cannot be null");
            }
            BatchRegistrationSchema.validateUpgrade(data, index);
            registrations.add(new TierUpgradeRegistry.Registration(
                    parseUpgradeId(data, "item", index, false),
                    parseUpgradeId(data, "tier", index, true),
                    optionalBoolean(data, "defaultRecipe", true, index)));
        }

        TierUpgradeRegistry.registerAll(registrations);
        LOGGER.info("Registered {} tier upgrades via registerTierUpgrades batch call", registrations.size());
    }

    /**
     * Build a registered tiered item for use as the output of any KubeJS recipe type.
     */
    public static ItemStack tieredItem(String item, String tier) {
        ResourceLocation itemId = parseResourceLocation(item, "item", false);
        ResourceLocation tierId = parseResourceLocation(tier, "tier", true);

        if (!TierUpgradeRegistry.isRegistered(itemId, tierId)) {
            throw new IllegalArgumentException(
                    "No tier upgrade is registered for item '" + itemId + "' and tier '" + tierId + "'");
        }

        Item input = BuiltInRegistries.ITEM.get(itemId);
        if (!itemId.equals(BuiltInRegistries.ITEM.getKey(input))) {
            throw new IllegalArgumentException("Unknown tier upgrade item: " + itemId);
        }
        Tier resolvedTier = TierRegistry.get(tierId);
        if (resolvedTier == null) {
            throw new IllegalArgumentException("Unknown Create Tiers tier: " + tierId);
        }
        return TierUpgradeItemData.upgradedCopy(new ItemStack(input), resolvedTier);
    }

    public static void configureTransformers(Map<String, Object> options) {
        com.createtiers.api.Transmission.configure(options);
    }

    public static void registerTransformer(Map<String, Object> definition) {
        com.createtiers.api.Transmission.register(definition);
    }

    public static Tier getTier(String name) {
        return TierRegistry.get(rl("createtiers", name));
    }

    public static Collection<Tier> getAllTiers() {
        return TierRegistry.getAllTiers();
    }

    public static boolean tierExists(String name) {
        return TierRegistry.exists(rl("createtiers", name));
    }

    private static Tier createTier(String name, int maxRPM, int maxSU, int shaftColor, int cogwheelColor,
            String displayName) {
        return Tier.builder()
                .name(name)
                .maxRPM(maxRPM)
                .maxSU(maxSU)
                .shaftColor(shaftColor)
                .cogwheelColor(cogwheelColor)
                .displayName(displayName)
                .build();
    }

    private static String requireString(Map<String, Object> data, String key, int index) {
        Object value = data.get(key);
        if (!(value instanceof String string) || string.isBlank()) {
            throw fieldError(index, key, "must be a non-empty string");
        }
        return string;
    }

    private static String optionalString(Map<String, Object> data, String key, String fallback, int index) {
        if (!data.containsKey(key)) {
            return fallback;
        }
        return requireString(data, key, index);
    }

    private static int requireNumber(Map<String, Object> data, String key, int index) {
        Object value = data.get(key);
        if (!(value instanceof Number number)) {
            throw fieldError(index, key, "must be a number");
        }
        try {
            return new BigDecimal(number.toString()).intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw fieldError(index, key, "must be a whole 32-bit integer");
        }
    }

    private static int optionalNumber(Map<String, Object> data, String key, int fallback, int index) {
        if (!data.containsKey(key)) {
            return fallback;
        }
        return requireNumber(data, key, index);
    }

    private static String requireUpgradeString(Map<String, Object> data, String key, int index) {
        Object value = data.get(key);
        if (!(value instanceof String string) || string.isBlank()) {
            throw upgradeFieldError(index, key, "must be a non-empty string");
        }
        return string;
    }

    private static ResourceLocation parseUpgradeId(Map<String, Object> data, String field,
            int index, boolean defaultTierNamespace) {
        String value = requireUpgradeString(data, field, index);
        try {
            return parseResourceLocation(value, field, defaultTierNamespace);
        } catch (IllegalArgumentException e) {
            throw upgradeFieldError(index, field, e.getMessage());
        }
    }

    private static boolean optionalBoolean(Map<String, Object> data, String key, boolean fallback, int index) {
        if (!data.containsKey(key)) {
            return fallback;
        }
        Object value = data.get(key);
        if (!(value instanceof Boolean bool)) {
            throw upgradeFieldError(index, key, "must be a boolean");
        }
        return bool;
    }

    private static ResourceLocation parseResourceLocation(String value, String field, boolean defaultTierNamespace) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Create Tiers " + field + " cannot be blank");
        }
        String normalized = defaultTierNamespace && value.indexOf(':') < 0 ? "createtiers:" + value : value;
        ResourceLocation id = ResourceLocation.tryParse(normalized);
        if (id == null) {
            throw new IllegalArgumentException("Invalid Create Tiers " + field + " id: " + value);
        }
        return id;
    }

    private static IllegalArgumentException upgradeFieldError(int index, String field, String reason) {
        return new IllegalArgumentException(
                "Create Tiers tier upgrade entry #" + index + " field '" + field + "' " + reason);
    }

    private static IllegalArgumentException fieldError(int index, String field, String reason) {
        return new IllegalArgumentException("Create Tiers tier entry #" + index + " field '" + field + "' " + reason);
    }

    private static void requireDirectName(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Create Tiers " + field + " cannot be blank");
        }
    }

    private static ResourceLocation rl(String namespace, String path) {
        try {
            return Compat.rl(namespace, path);
        } catch (IllegalStateException e) {
            return new ResourceLocation(namespace, path);
        }
    }
}
