package com.createtiers.data;

import com.google.gson.JsonObject;
import com.createtiers.Compat;
import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierComponentFamily;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.registry.CreateEncasingVariants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Dynamic NeoForge 1.21.1 server data for registered tier components. */
public class DynamicServerPack implements PackResources {

    private static final String NAME = "createtiers:dynamic_server";
    private static final String BLOCK_TAG_ROOT = "tags/block";
    private static final String LOOT_TABLE_ROOT = "loot_table";
    private static final String RECIPE_ROOT = "recipe";

    private static final Map<ResourceLocation, JsonObject> TAGS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, JsonObject> LOOT_TABLES = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, JsonObject> RECIPES = new ConcurrentHashMap<>();
    private static volatile boolean resourcesGenerated = false;

    private final PackMetadataSection metadata;

    public DynamicServerPack() {
        this.metadata = new PackMetadataSection(
                Component.literal("Dynamic server data for Create Tiers"),
                CreateTiers.SERVER_PACK_FORMAT);
    }

    public static void generateResources() {
        if (resourcesGenerated || !TierRegistry.isFrozen() || !TierUpgradeRegistry.isFrozen()) {
            return;
        }

        synchronized (DynamicServerPack.class) {
            if (resourcesGenerated || !TierRegistry.isFrozen() || !TierUpgradeRegistry.isFrozen()) {
                return;
            }

            TAGS.clear();
            LOOT_TABLES.clear();
            RECIPES.clear();
            if (TierRegistry.size() > 0) {
                generateBlockTags();
                generateLootTables();
                generateDefaultTierUpgradeRecipes();
            }
            resourcesGenerated = true;
            CreateTiers.LOGGER.info(
                    "Dynamic server data generated from {} finalized tiers and {} tier upgrades. Tags: {}, Loot Tables: {}, Recipes: {}",
                    TierRegistry.size(), TierUpgradeRegistry.size(), TAGS.size(), LOOT_TABLES.size(), RECIPES.size());
        }
    }

    private static void ensureResourcesGenerated() {
        if (!resourcesGenerated && TierRegistry.isFrozen()) {
            generateResources();
        }
    }

    private static void generateBlockTags() {
        JsonObject mineablePickaxe = new JsonObject();
        mineablePickaxe.addProperty("replace", false);
        var blocks = new com.google.gson.JsonArray();
        for (Tier tier : TierRegistry.getAllTiers()) {
            addTierBlocks(blocks, tier);
        }
        TransmissionData.blocks().forEach(name -> blocks.add("createtiers:" + name));
        mineablePickaxe.add("values", blocks);
        TAGS.put(Compat.rl("minecraft", BLOCK_TAG_ROOT + "/mineable/pickaxe"), mineablePickaxe);

        JsonObject mineableAxe = new JsonObject();
        mineableAxe.addProperty("replace", false);
        var axeBlocks = new com.google.gson.JsonArray();
        for (Tier tier : TierRegistry.getAllTiers()) {
            addAxeOrPickaxeTierBlocks(axeBlocks, tier);
        }
        mineableAxe.add("values", axeBlocks);
        TAGS.put(Compat.rl("minecraft", BLOCK_TAG_ROOT + "/mineable/axe"), mineableAxe);

        JsonObject safeNbt = new JsonObject();
        safeNbt.addProperty("replace", false);
        var safeNbtBlocks = new com.google.gson.JsonArray();
        for (Tier tier : TierRegistry.getAllTiers()) {
            if (tier.generates(TierComponentFamily.CONTROLS))
                safeNbtBlocks.add("createtiers:rotation_speed_controller_" + tier.getName());
        }
        safeNbt.add("values", safeNbtBlocks);
        TAGS.put(Compat.rl("create", BLOCK_TAG_ROOT + "/safe_nbt"), safeNbt);

        for (Tier tier : TierRegistry.getAllTiers()) {
            if (!tier.generates(TierComponentFamily.SHAFTS)) continue;
            JsonObject shaftTag = new JsonObject();
            shaftTag.addProperty("replace", false);
            var values = new com.google.gson.JsonArray();
            values.add("createtiers:shaft_" + tier.getName());
            values.add("createtiers:powered_shaft_" + tier.getName());
            shaftTag.add("values", values);
            TAGS.put(Compat.rl(CreateTiers.MOD_ID, BLOCK_TAG_ROOT + "/" + tier.getName() + "_shafts"), shaftTag);
        }
    }

    private static void addTierBlocks(com.google.gson.JsonArray blocks, Tier tier) {
        addFamilyBlocks(blocks, tier, false);
    }

    private static void addAxeOrPickaxeTierBlocks(com.google.gson.JsonArray blocks, Tier tier) {
        addFamilyBlocks(blocks, tier, true);
    }

    private static void addFamilyBlocks(com.google.gson.JsonArray blocks, Tier tier, boolean axe) {
        String suffix = "_" + tier.getName();
        if (tier.generates(TierComponentFamily.SHAFTS)) {
            if (!axe) {
                blocks.add("createtiers:shaft" + suffix);
                blocks.add("createtiers:powered_shaft" + suffix);
                blocks.add("createtiers:metal_girder_encased_shaft" + suffix);
            }
            CreateEncasingVariants.shaftVariants().forEach(v -> blocks.add("createtiers:" + v.sourcePath() + suffix));
        }
        if (tier.generates(TierComponentFamily.COGWHEELS)) {
            blocks.add("createtiers:cogwheel" + suffix);
            blocks.add("createtiers:large_cogwheel" + suffix);
            CreateEncasingVariants.cogwheelVariants().forEach(v -> blocks.add("createtiers:" + v.sourcePath() + suffix));
            CreateEncasingVariants.largeCogwheelVariants().forEach(v -> blocks.add("createtiers:" + v.sourcePath() + suffix));
        }
        if (tier.generates(TierComponentFamily.GEARBOXES)) blocks.add("createtiers:gearbox" + suffix);
        if (tier.generates(TierComponentFamily.CONTROLS)) {
            blocks.add("createtiers:clutch" + suffix);
            blocks.add("createtiers:gearshift" + suffix);
            blocks.add("createtiers:encased_chain_drive" + suffix);
            blocks.add("createtiers:adjustable_chain_gearshift" + suffix);
            blocks.add("createtiers:rotation_speed_controller" + suffix);
        }
    }

    private static void generateLootTables() {
        TransmissionData.blocks().forEach(DynamicServerPack::generateBlockLootTable);
        for (Tier tier : TierRegistry.getAllTiers()) {
            String name = tier.getName();
            if (tier.generates(TierComponentFamily.SHAFTS)) {
                generateBlockLootTable("shaft_" + name);
                generateReplacementLootTable("powered_shaft_" + name, "shaft_" + name);
                for (var variant : CreateEncasingVariants.shaftVariants())
                    generateReplacementLootTable(variant.sourcePath() + "_" + name, "shaft_" + name);
                generateMultiDropLootTable("metal_girder_encased_shaft_" + name,
                        "create:metal_girder", CreateTiers.MOD_ID + ":shaft_" + name);
            }
            if (tier.generates(TierComponentFamily.COGWHEELS)) {
                generateBlockLootTable("cogwheel_" + name);
                generateBlockLootTable("large_cogwheel_" + name);
                for (var variant : CreateEncasingVariants.cogwheelVariants())
                    generateReplacementLootTable(variant.sourcePath() + "_" + name, "cogwheel_" + name);
                for (var variant : CreateEncasingVariants.largeCogwheelVariants())
                    generateReplacementLootTable(variant.sourcePath() + "_" + name, "large_cogwheel_" + name);
            }
            if (tier.generates(TierComponentFamily.GEARBOXES)) generateBlockLootTable("gearbox_" + name);
            if (tier.generates(TierComponentFamily.CONTROLS)) {
                generateBlockLootTable("clutch_" + name);
                generateBlockLootTable("gearshift_" + name);
                generateBlockLootTable("encased_chain_drive_" + name);
                generateBlockLootTable("adjustable_chain_gearshift_" + name);
                generateBlockLootTable("rotation_speed_controller_" + name);
            }
        }
    }

    private static void generateDefaultTierUpgradeRecipes() {
        TransmissionData.recipes(RECIPES, true);
        for (TierUpgradeRegistry.Registration upgrade : TierUpgradeRegistry.getAll()) {
            if (!upgrade.defaultRecipe()) continue;
            Tier tier = TierRegistry.get(upgrade.tierId());
            if (tier == null) {
                throw new IllegalStateException("Tier upgrade references missing finalized tier: " + upgrade.tierId());
            }

            TierUpgradeRegistry.validateDefaultRecipe(upgrade, tier);
            JsonObject recipe = new JsonObject();
            recipe.addProperty("type", CreateTiers.MOD_ID + ":tier_upgrade");
            recipe.addProperty("tier", upgrade.tierId().toString());
            recipe.addProperty("input", upgrade.itemId().toString());

            var ingredients = new com.google.gson.JsonArray();
            JsonObject shaft = new JsonObject();
            shaft.addProperty("item", CreateTiers.MOD_ID + ":shaft_" + tier.getName());
            ingredients.add(shaft);
            recipe.add("ingredients", ingredients);

            String path = RECIPE_ROOT + "/" + GeneratedUpgradeRecipeIds.path(upgrade.tierId(), upgrade.itemId());
            ResourceLocation id = Compat.rl(CreateTiers.MOD_ID, path);
            if (RECIPES.putIfAbsent(id, recipe) != null) {
                throw new IllegalStateException("Duplicate generated tier upgrade recipe: " + id);
            }
        }
    }

    private static void generateBlockLootTable(String blockName) {
        LOOT_TABLES.put(
                Compat.rl(CreateTiers.MOD_ID, LOOT_TABLE_ROOT + "/blocks/" + blockName),
                createSingleDropLootTable(CreateTiers.MOD_ID + ":" + blockName));
    }

    private static void generateReplacementLootTable(String encasedBlockName, String dropBlockName) {
        LOOT_TABLES.put(
                Compat.rl(CreateTiers.MOD_ID, LOOT_TABLE_ROOT + "/blocks/" + encasedBlockName),
                createSingleDropLootTable(CreateTiers.MOD_ID + ":" + dropBlockName));
    }

    private static void generateMultiDropLootTable(String blockName, String... itemIds) {
        LOOT_TABLES.put(
                Compat.rl(CreateTiers.MOD_ID, LOOT_TABLE_ROOT + "/blocks/" + blockName),
                createMultiDropLootTable(itemIds));
    }

    private static JsonObject createSingleDropLootTable(String itemId) {
        return createMultiDropLootTable(itemId);
    }

    private static JsonObject createMultiDropLootTable(String... itemIds) {
        JsonObject lootTable = new JsonObject();
        lootTable.addProperty("type", "minecraft:block");

        var pools = new com.google.gson.JsonArray();
        for (String itemId : itemIds) {
            var pool = new JsonObject();
            pool.addProperty("rolls", 1);
            pool.addProperty("bonus_rolls", 0);

            var entries = new com.google.gson.JsonArray();
            var entry = new JsonObject();
            entry.addProperty("type", "minecraft:item");
            entry.addProperty("name", itemId);
            entries.add(entry);
            pool.add("entries", entries);

            var conditions = new com.google.gson.JsonArray();
            var condition = new JsonObject();
            condition.addProperty("condition", "minecraft:survives_explosion");
            conditions.add(condition);
            pool.add("conditions", conditions);
            pools.add(pool);
        }

        lootTable.add("pools", pools);
        return lootTable;
    }

    public static void clear() {
        TAGS.clear();
        LOOT_TABLES.clear();
        RECIPES.clear();
        resourcesGenerated = false;
    }

    public static boolean isResourcesGenerated() {
        return resourcesGenerated;
    }

    public static Map<ResourceLocation, JsonObject> getTags() {
        return TAGS;
    }

    public static Map<ResourceLocation, JsonObject> getLootTables() {
        return LOOT_TABLES;
    }

    public static Map<ResourceLocation, JsonObject> getRecipes() {
        return RECIPES;
    }

    @Override
    public PackLocationInfo location() {
        return new PackLocationInfo(
                NAME,
                Component.literal("Create Tiers Dynamic Data"),
                PackSource.BUILT_IN,
                java.util.Optional.empty());
    }

    @Override
    public @NotNull String packId() {
        return NAME;
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getRootResource(String... elements) {
        return null;
    }

    @Override
    public @Nullable IoSupplier<InputStream> getResource(@NotNull PackType type, @NotNull ResourceLocation location) {
        if (type != PackType.SERVER_DATA) {
            return null;
        }

        String namespace = location.getNamespace();
        String path = location.getPath();
        if (path.equals(PackResources.PACK_META)) {
            JsonObject packJson = new JsonObject();
            JsonObject packMeta = new JsonObject();
            packMeta.addProperty("description", "Dynamic server data for Create Tiers");
            packMeta.addProperty("pack_format", CreateTiers.SERVER_PACK_FORMAT);
            packJson.add("pack", packMeta);
            return () -> stream(packJson);
        }

        ensureResourcesGenerated();

        if (!namespace.equals(CreateTiers.MOD_ID) && !namespace.equals("minecraft") && !namespace.equals("create")) {
            return null;
        }

        if (path.startsWith(BLOCK_TAG_ROOT + "/") && path.endsWith(".json")) {
            JsonObject json = TAGS.get(Compat.rl(namespace, path.substring(0, path.length() - 5)));
            return json == null ? null : () -> stream(json);
        }
        if (namespace.equals(CreateTiers.MOD_ID) && path.startsWith(LOOT_TABLE_ROOT + "/") && path.endsWith(".json")) {
            JsonObject json = LOOT_TABLES.get(Compat.rl(namespace, path.substring(0, path.length() - 5)));
            return json == null ? null : () -> stream(json);
        }
        if (namespace.equals(CreateTiers.MOD_ID) && path.startsWith(RECIPE_ROOT + "/") && path.endsWith(".json")) {
            JsonObject json = RECIPES.get(Compat.rl(namespace, path.substring(0, path.length() - 5)));
            return json == null ? null : () -> stream(json);
        }
        return null;
    }

    @Override
    public void listResources(@NotNull PackType type, @NotNull String namespace, @NotNull String path,
            @NotNull ResourceOutput output) {
        if (type != PackType.SERVER_DATA) {
            return;
        }
        ensureResourcesGenerated();

        if (!namespace.equals(CreateTiers.MOD_ID) && !namespace.equals("minecraft") && !namespace.equals("create")) {
            return;
        }

        if (path.startsWith(BLOCK_TAG_ROOT + "/") || path.equals(BLOCK_TAG_ROOT) || path.equals("tags")) {
            TAGS.forEach((loc, json) -> {
                if (loc.getNamespace().equals(namespace) && loc.getPath().startsWith(path)) {
                    output.accept(Compat.withSuffix(loc, ".json"), () -> stream(json));
                }
            });
        }
        if (namespace.equals(CreateTiers.MOD_ID)
                && (path.startsWith(LOOT_TABLE_ROOT + "/") || path.equals(LOOT_TABLE_ROOT))) {
            LOOT_TABLES.forEach((loc, json) -> {
                if (loc.getPath().startsWith(path)) {
                    output.accept(Compat.withSuffix(loc, ".json"), () -> stream(json));
                }
            });
        }
        if (namespace.equals(CreateTiers.MOD_ID)
                && (path.startsWith(RECIPE_ROOT + "/") || path.equals(RECIPE_ROOT))) {
            RECIPES.forEach((loc, json) -> {
                if (loc.getPath().startsWith(path)) {
                    output.accept(Compat.withSuffix(loc, ".json"), () -> stream(json));
                }
            });
        }
    }

    private static ByteArrayInputStream stream(JsonObject json) {
        return new ByteArrayInputStream(json.toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public @NotNull Set<String> getNamespaces(@NotNull PackType type) {
        return type == PackType.SERVER_DATA ? Set.of(CreateTiers.MOD_ID, "minecraft", "create") : Set.of();
    }

    @SuppressWarnings("unchecked")
    @Override
    public @Nullable <T> T getMetadataSection(@NotNull MetadataSectionSerializer<T> serializer) throws IOException {
        return serializer == PackMetadataSection.TYPE ? (T) metadata : null;
    }

    @Override
    public void close() {
    }
}
