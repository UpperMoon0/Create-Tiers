package com.createtiers.client;

import com.createtiers.Compat;
import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierComponentFamily;
import com.createtiers.api.TieredNativeKineticBlock;
import com.createtiers.registry.CreateEncasingVariants;
import com.createtiers.registry.CreateRegistryReadiness;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.Util;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.Collections;
import java.util.function.Supplier;

public class TieredModelGenerator {

    public static void generateAllModels(ResourceManager resourceManager) {
        generateModels(false, () -> resourceManager);
    }

    static void ensureModelsGenerated(Supplier<ResourceManager> resourceManager) {
        generateModels(true, resourceManager);
    }

    private static void generateModels(boolean onlyIfMissing, Supplier<ResourceManager> resourceManager) {
        DynamicResourcePack.generateIfReady(onlyIfMissing, CreateRegistryReadiness::canGenerateModels,
                () -> generateRegisteredModels(resourceManager.get()));
    }

    private static void generateRegisteredModels(ResourceManager resourceManager) {
        CreateTiers.LOGGER.info("Generating tiered models with grayscale textures and tinting...");

        DynamicResourcePack.clear();

        Map<ResourceLocation, JsonElement> models = new HashMap<>();
        Map<ResourceLocation, JsonObject> blockstates = new HashMap<>();

        PartModels.reset();
        JsonObject catalog = Boolean.getBoolean("createtiers.dumpVisualRoles") ? new JsonObject() : null;
        for (Tier tier : TierRegistry.getAllTiers()) {
            Map<ResourceLocation, JsonElement> tierModels = new HashMap<>();
            generateTierModels(tier, tierModels, blockstates, resourceManager);
            if (catalog != null) catalog.add(tier.getName(), TierVisualOverrides.describe(tier.getName(), tierModels));
            TierVisualOverrides.apply(tier, tierModels, resourceManager);
            PartModels.generate(tier, tierModels, resourceManager,
                    catalog == null ? null : catalog.getAsJsonObject(tier.getName()));
            models.putAll(tierModels);
        }

        if (catalog != null) {
            PartModels.describeSources(catalog, resourceManager);
            TierVisualOverrides.dump(catalog);
        }
        models.forEach(DynamicResourcePack::addModel);
        blockstates.forEach(DynamicResourcePack::addBlockState);

        DynamicResourcePack.addTranslation("en_us", "itemGroup.createtiers", "Create Tiers");

        DynamicResourcePack.addTranslation("en_us", "createtiers.tooltip.tiered_max_rpm", "Maximum Speed");
        DynamicResourcePack.addTranslation("en_us", "createtiers.tooltip.tiered_max_su", "Maximum Stress Capacity");

        DynamicResourcePack.markGenerated();
    }

    public static void generateTierModels(Tier tier, Map<ResourceLocation, JsonElement> models,
            Map<ResourceLocation, JsonObject> blockstates, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        String tierName = tier.getName();
        generateShaftModels(tierName, models, resourceManager);
        generatePoweredShaftModel(tierName, models, resourceManager);
        generateCogwheelShaftModel(tierName, models, resourceManager);
        generateCogwheelModels(tierName, false, models, resourceManager);
        generateCogwheelModels(tierName, true, models, resourceManager);
        generateItemModels(tierName, models);
        if (tier.generates(TierComponentFamily.SHAFTS)) {
            generateShaftBlockstate(tierName, blockstates);
            generatePoweredShaftBlockstate(tierName, blockstates);
        }
        if (tier.generates(TierComponentFamily.COGWHEELS)) {
            generateCogwheelBlockstate(tierName, false, blockstates);
            generateCogwheelBlockstate(tierName, true, blockstates);
        }

        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.shaftVariants()) {
            generateEncasedShaftModels(tierName, variant.casingKey(), models, resourceManager);
            if (tier.generates(TierComponentFamily.SHAFTS)) generateEncasedShaftBlockstate(tierName, variant.casingKey(), blockstates);
        }
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.cogwheelVariants()) {
            generateEncasedCogwheelModels(tierName, variant.casingKey(), false, models, resourceManager);
            if (tier.generates(TierComponentFamily.COGWHEELS)) generateEncasedCogwheelBlockstate(tierName, variant.casingKey(), false, blockstates);
        }
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.largeCogwheelVariants()) {
            generateEncasedCogwheelModels(tierName, variant.casingKey(), true, models, resourceManager);
            if (tier.generates(TierComponentFamily.COGWHEELS)) generateEncasedCogwheelBlockstate(tierName, variant.casingKey(), true, blockstates);
        }

        generateGearboxModels(tierName, models, resourceManager);
        if (tier.generates(TierComponentFamily.GEARBOXES)) generateGearboxBlockstate(tierName, blockstates);

        generateEncasedItemModels(tierName, models);
        generateGearboxItemModels(tierName, models, resourceManager);
        generateNativeRelayAssets(tier, models, blockstates, resourceManager);
        generateTierLanguages(tier);
    }

    private static void generateNativeRelayAssets(Tier tier, Map<ResourceLocation, JsonElement> models,
            Map<ResourceLocation, JsonObject> blockstates,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof TieredNativeKineticBlock nativeBlock) || !nativeBlock.getTier().equals(tier)) {
                continue;
            }

            ResourceLocation outputId = BuiltInRegistries.BLOCK.getKey(block);
            ResourceLocation baseId = nativeBlock.getBaseBlockId();
            if (outputId == null || baseId == null) {
                continue;
            }

            JsonObject inheritedBlockstate = readJsonObject(resourceManager,
                    Compat.rl(baseId.getNamespace(), "blockstates/" + baseId.getPath() + ".json"));
            if (inheritedBlockstate != null) {
                blockstates.put(Compat.rl(CreateTiers.MOD_ID, "blockstates/" + outputId.getPath()),
                        inheritedBlockstate);
            }

            if (block.asItem() != Items.AIR) {
                JsonObject tieredItemModel = createTieredNativeItemModel(baseId, resourceManager);
                if (tieredItemModel != null) {
                    models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/" + outputId.getPath()),
                            tieredItemModel);
                } else {
                    JsonObject inheritedItemModel = readJsonObject(resourceManager,
                            Compat.rl(baseId.getNamespace(), "models/item/" + baseId.getPath() + ".json"));
                    if (inheritedItemModel != null) {
                        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/" + outputId.getPath()),
                                inheritedItemModel);
                    } else {
                        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/" + outputId.getPath()),
                                createParentModel(baseId.getNamespace() + ":item/" + baseId.getPath()));
                    }
                }
            }
        }
    }

    private static JsonObject createTieredNativeItemModel(ResourceLocation baseId,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        String path = baseId.getPath();
        ResourceLocation sourceModel;
        Map<String, String> textures = new HashMap<>();

        switch (path) {
            case "clutch", "gearshift", "encased_chain_drive" -> {
                sourceModel = Compat.rl("create", "block/" + path + "/item");
                textures.put("1_0", CreateTiers.MOD_ID + ":block/grayscale/axis");
                textures.put("1_1", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
            }
            case "adjustable_chain_gearshift" -> {
                // Create reuses the encased-chain-drive item model and only swaps its side texture.
                sourceModel = Compat.rl("create", "block/encased_chain_drive/item");
                textures.put("side", "create:block/adjustable_chain_gearshift");
                textures.put("1_0", CreateTiers.MOD_ID + ":block/grayscale/axis");
                textures.put("1_1", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
            }
            case "rotation_speed_controller" -> {
                sourceModel = Compat.rl("create", "block/rotation_speed_controller/item");
                textures.put("0", CreateTiers.MOD_ID + ":block/grayscale/axis");
                textures.put("3", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
            }
            default -> {
                return null;
            }
        }

        return mutateModel(sourceModel, textures, Map.of("Axis", 0), -1,
                Collections.emptySet(), resourceManager);
    }

    private static JsonObject readJsonObject(net.minecraft.server.packs.resources.ResourceManager resourceManager,
            ResourceLocation location) {
        try {
            var resource = resourceManager.getResource(location);
            if (resource.isEmpty()) {
                CreateTiers.LOGGER.warn("Could not inherit Create resource {}", location);
                return null;
            }
            try (var reader = new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (Exception e) {
            CreateTiers.LOGGER.error("Failed to inherit Create resource " + location, e);
            return null;
        }
    }

    private static void generateTierLanguages(Tier tier) {
        String tierName = tier.getName();
        String displayName = tier.getDisplayName();

        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "shaft_" + tierName)), displayName + " Shaft");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "powered_shaft_" + tierName)), displayName + " Powered Shaft");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "cogwheel_" + tierName)), displayName + " Cogwheel");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "large_cogwheel_" + tierName)), "Large " + displayName + " Cogwheel");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "gearbox_" + tierName)), displayName + " Gearbox");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("item", Compat.rl(CreateTiers.MOD_ID, "vertical_gearbox_" + tierName)),
                "Vertical " + displayName + " Gearbox");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "clutch_" + tierName)),
                displayName + " Clutch");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "gearshift_" + tierName)),
                displayName + " Gearshift");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "encased_chain_drive_" + tierName)),
                displayName + " Encased Chain Drive");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "adjustable_chain_gearshift_" + tierName)),
                displayName + " Adjustable Chain Gearshift");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "rotation_speed_controller_" + tierName)),
                displayName + " Rotation Speed Controller");
        DynamicResourcePack.addTranslation("en_us", Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, "metal_girder_encased_shaft_" + tierName)),
                "Metal Girder Encased " + displayName + " Shaft");

        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.shaftVariants()) {
            DynamicResourcePack.addTranslation("en_us",
                    Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, variant.sourcePath() + "_" + tierName)),
                    titleCase(variant.casingKey()) + " Encased " + displayName + " Shaft");
        }
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.cogwheelVariants()) {
            DynamicResourcePack.addTranslation("en_us",
                    Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, variant.sourcePath() + "_" + tierName)),
                    titleCase(variant.casingKey()) + " Encased " + displayName + " Cogwheel");
        }
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.largeCogwheelVariants()) {
            DynamicResourcePack.addTranslation("en_us",
                    Util.makeDescriptionId("block", Compat.rl(CreateTiers.MOD_ID, variant.sourcePath() + "_" + tierName)),
                    titleCase(variant.casingKey()) + " Encased Large " + displayName + " Cogwheel");
        }
    }

    private static void generateGearboxItemModels(String tierName, Map<ResourceLocation, JsonElement> models,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        Map<String, String> textures = new HashMap<>();
        textures.put("0", "create:block/andesite_casing");
        textures.put("1", "create:block/gearbox");
        textures.put("1_0", CreateTiers.MOD_ID + ":block/grayscale/axis");
        textures.put("1_1", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
        textures.put("particle", "create:block/andesite_casing");

        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/gearbox_" + tierName),
                mutateModel(Compat.rl("create", "block/gearbox/item"), textures, Map.of("Axis", 0), -1,
                        Collections.emptySet(), resourceManager));

        Map<String, String> verticalTextures = new HashMap<>();
        verticalTextures.put("0", CreateTiers.MOD_ID + ":block/grayscale/axis");
        verticalTextures.put("1", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
        verticalTextures.put("gearbox_top", "create:block/andesite_casing");
        verticalTextures.put("gearbox", "create:block/gearbox");
        verticalTextures.put("particle", CreateTiers.MOD_ID + ":block/grayscale/axis");
        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/vertical_gearbox_" + tierName),
                mutateModel(Compat.rl("create", "block/gearbox/item_vertical"), verticalTextures,
                        Map.of("Axis", 0), -1,
                        Collections.emptySet(), resourceManager));
    }

    private static void generateItemModels(String tierName, Map<ResourceLocation, JsonElement> models) {
        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/shaft_" + tierName),
                createParentModel(CreateTiers.MOD_ID + ":block/" + tierName + "/shaft"));
        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/cogwheel_" + tierName),
                createParentModel(CreateTiers.MOD_ID + ":block/" + tierName + "/cogwheel"));
        models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/large_cogwheel_" + tierName),
                createParentModel(CreateTiers.MOD_ID + ":block/" + tierName + "/large_cogwheel"));
    }

    private static void generateEncasedItemModels(String tierName, Map<ResourceLocation, JsonElement> models) {
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.shaftVariants()) {
            String name = variant.sourcePath();
            models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/" + name + "_" + tierName),
                    createParentModel(CreateTiers.MOD_ID + ":block/" + tierName + "/" + name));
        }
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.cogwheelVariants()) {
            String name = variant.sourcePath();
            models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/" + name + "_" + tierName),
                    createParentModel(CreateTiers.MOD_ID + ":block/" + tierName + "/" + name));
        }
        for (CreateEncasingVariants.Variant variant : CreateEncasingVariants.largeCogwheelVariants()) {
            String name = variant.sourcePath();
            models.put(Compat.rl(CreateTiers.MOD_ID, "models/item/" + name + "_" + tierName),
                    createParentModel(CreateTiers.MOD_ID + ":block/" + tierName + "/" + name));
        }
    }
    private static String titleCase(String id) {
        StringBuilder result = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return result.toString();
    }

    private static JsonObject createParentModel(String parent) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", parent);
        return model;
    }

    private static void generateShaftModels(String tierName, Map<ResourceLocation, JsonElement> models, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        Map<String, String> textures = Map.of(
                "0", CreateTiers.MOD_ID + ":block/grayscale/axis",
                "1", CreateTiers.MOD_ID + ":block/grayscale/axis_top",
                "particle", CreateTiers.MOD_ID + ":block/grayscale/axis");
        Map<String, Integer> tintMap = Map.of("Axis", 0);

        models.put(Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/shaft"),
                mutateModel(Compat.rl("create", "block/shaft"), textures, tintMap, 0, Collections.emptySet(), resourceManager));
        models.put(
                Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/shaft_half"),
                mutateModel(Compat.rl("create", "block/shaft_half"), textures, tintMap, 0, Collections.emptySet(), resourceManager));
    }

    private static void generatePoweredShaftModel(String tierName, Map<ResourceLocation, JsonElement> models,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        Map<String, String> textures = Map.of(
                "2", CreateTiers.MOD_ID + ":block/grayscale/axis_top",
                "3", CreateTiers.MOD_ID + ":block/grayscale/axis",
                "particle", CreateTiers.MOD_ID + ":block/grayscale/axis");
        models.put(Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/powered_shaft"),
                mutateModel(Compat.rl("create", "block/powered_shaft"), textures, Map.of(), 0,
                        Collections.emptySet(), resourceManager));
    }

    private static void generateCogwheelShaftModel(String tierName, Map<ResourceLocation, JsonElement> models, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        Map<String, String> textures = Map.of(
                "0", CreateTiers.MOD_ID + ":block/grayscale/axis_top",
                "1", CreateTiers.MOD_ID + ":block/grayscale/cogwheel_axis",
                "particle", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
        Map<String, Integer> tintMap = Collections.emptyMap();

        models.put(Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/cogwheel_shaft"),
                mutateModel(Compat.rl("create", "block/cogwheel_shaft"), textures, tintMap, 0, Collections.emptySet(), resourceManager));
    }

    private static void generateCogwheelModels(String tierName, boolean isLarge,
            Map<ResourceLocation, JsonElement> models, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        String suffix = isLarge ? "large_cogwheel" : "cogwheel";
        String gearTextureKey = isLarge ? "4" : "1_2";

        Map<String, String> textures = new HashMap<>();
        textures.put("0", CreateTiers.MOD_ID + ":block/grayscale/cogwheel_axis");
        textures.put("3", CreateTiers.MOD_ID + ":block/grayscale/axis_top");
        textures.put(gearTextureKey, CreateTiers.MOD_ID + ":block/grayscale/" + suffix);
        textures.put("particle", CreateTiers.MOD_ID + ":block/grayscale/" + suffix);

        Map<String, Integer> tintMap = new HashMap<>();
        tintMap.put("Axis", 0);
        tintMap.put("Gear", 1);
        tintMap.put("Gear2", 1);
        tintMap.put("Gear3", 1);
        tintMap.put("Gear4", 1);
        tintMap.put("Gear5", 1);
        tintMap.put("Gear6", 1);
        tintMap.put("Gear7", 1);
        tintMap.put("Gear8", 1);
        tintMap.put("GearCaseInner", 1);
        tintMap.put("GearCaseInnerRotated", 1);
        tintMap.put("GearCaseOuter", 1);

        models.put(Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/" + suffix),
                mutateModel(Compat.rl("create", "block/" + suffix), textures, tintMap, 1, Collections.emptySet(), resourceManager));

        ResourceLocation shaftlessModelLoc = Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/" + suffix + "_shaftless");
        models.put(shaftlessModelLoc,
                mutateModel(Compat.rl("create", "block/" + suffix + "_shaftless"), textures,
                        tintMap, 1, Collections.emptySet(), resourceManager));

        dev.engine_room.flywheel.lib.model.baked.PartialModel.of(Compat.rl(CreateTiers.MOD_ID, "block/" + tierName + "/" + suffix + "_shaftless"));
    }

    private static void generateEncasedShaftModels(String tierName, String casingType,
            Map<ResourceLocation, JsonElement> models, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        String createBaseModel = "block/encased_shaft/block_" + casingType;

        models.put(Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/" + casingType + "_encased_shaft"),
                mutateEncasedShaftModel(Compat.rl("create", createBaseModel), tierName, casingType, resourceManager));
    }

    private static JsonObject mutateEncasedShaftModel(ResourceLocation baseModel, String tierName, String casingType,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        try {
            ResourceLocation modelLoc = Compat.rl(baseModel.getNamespace(), "models/" + baseModel.getPath() + ".json");
            java.util.Optional<net.minecraft.server.packs.resources.Resource> resource = resourceManager.getResource(modelLoc);
            if (resource.isEmpty()) {
                CreateTiers.LOGGER.error("Could not find base encased shaft model: {}", modelLoc);
                return new JsonObject();
            }

            JsonObject model = JsonParser.parseReader(new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8))
                    .getAsJsonObject();

            String gearboxTexture = casingType.equals("brass") ? "create:block/brass_gearbox"
                    : "create:block/gearbox";

            JsonObject textures = new JsonObject();
            textures.addProperty("casing", "create:block/" + casingType + "_casing");
            textures.addProperty("opening", gearboxTexture);
            textures.addProperty("1", "#opening");
            textures.addProperty("particle", "create:block/" + casingType + "_casing");
            model.add("textures", textures);

            String parentPath = model.has("parent") ? model.get("parent").getAsString() : null;
            if (parentPath != null) {
                String[] parentParts = parentPath.split(":");
                String parentNamespace = parentParts.length > 1 ? parentParts[0] : baseModel.getNamespace();
                String parentModelPath = parentParts.length > 1 ? parentParts[1] : parentParts[0];
                ResourceLocation parentLoc = Compat.rl(parentNamespace, "models/" + parentModelPath + ".json");
                java.util.Optional<net.minecraft.server.packs.resources.Resource> parentResource = resourceManager.getResource(parentLoc);
                if (parentResource.isPresent()) {
                    JsonObject parentModel = JsonParser.parseReader(new InputStreamReader(parentResource.get().open(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                    if (parentModel.has("elements")) {
                        model.add("elements", parentModel.getAsJsonArray("elements"));
                        model.remove("parent");
                    }
                }
            }

            return model;
        } catch (Exception e) {
            CreateTiers.LOGGER.error("Failed to mutate encased shaft model: " + baseModel, e);
            return new JsonObject();
        }
    }

    private static void generateEncasedCogwheelModels(String tierName, String casingType, boolean isLarge,
            Map<ResourceLocation, JsonElement> models, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        String suffix = isLarge ? "large_cogwheel" : "cogwheel";
        String blockFolder = isLarge ? "encased_large_cogwheel" : "encased_cogwheel";
        String sideTexture = isLarge
                ? "create:block/" + casingType + "_encased_cogwheel_side_connected"
                : "create:block/" + casingType + "_encased_cogwheel_side";
        String woodTexture = casingType.equals("brass") ? "block/stripped_dark_oak_log_top" : "block/stripped_spruce_log_top";
        String gearboxTexture = casingType.equals("brass") ? "create:block/brass_gearbox" : "create:block/gearbox";

        for (String variant : new String[]{"", "_top", "_bottom", "_top_bottom"}) {
            String createBaseModel = "block/" + blockFolder + "/block" + variant;
            String outputName = casingType + "_encased_" + suffix + variant;

            models.put(Compat.rl(CreateTiers.MOD_ID, "models/block/" + tierName + "/" + outputName),
                    mutateEncasedCogwheelModel(
                            Compat.rl("create", createBaseModel),
                            casingType, sideTexture, woodTexture, gearboxTexture, resourceManager));
        }
    }

    private static JsonObject mutateEncasedCogwheelModel(ResourceLocation baseModel, String casingType,
            String sideTexture, String woodTexture, String gearboxTexture,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        try {
            ResourceLocation modelLoc = Compat.rl(baseModel.getNamespace(), "models/" + baseModel.getPath() + ".json");
            java.util.Optional<net.minecraft.server.packs.resources.Resource> resource = resourceManager.getResource(modelLoc);
            if (resource.isEmpty()) {
                CreateTiers.LOGGER.error("Could not find base encased cogwheel model: {}", modelLoc);
                return new JsonObject();
            }

            JsonObject model = JsonParser.parseReader(new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8))
                    .getAsJsonObject();

            if (!model.has("textures")) {
                return model;
            }

            JsonObject textures = model.getAsJsonObject("textures");
            if (textures.has("casing")) {
                textures.addProperty("casing", "create:block/" + casingType + "_casing");
            }
            if (textures.has("side")) {
                textures.addProperty("side", sideTexture);
            }
            if (textures.has("1")) {
                textures.addProperty("1", woodTexture);
            }
            if (textures.has("4")) {
                textures.addProperty("4", gearboxTexture);
            }
            if (textures.has("particle")) {
                textures.addProperty("particle", "create:block/" + casingType + "_casing");
            }

            model.addProperty("render_type", "cutout_mipped");

            return model;
        } catch (Exception e) {
            CreateTiers.LOGGER.error("Failed to mutate encased cogwheel model: " + baseModel, e);
            return new JsonObject();
        }
    }

    private static JsonObject mutateModel(ResourceLocation baseModel, Map<String, String> textures,
            Map<String, Integer> tintMap, int defaultTint, Set<String> excludeElements, net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        try {
            String[] parts = baseModel.toString().split(":");
            String namespace = parts[0];
            String path = parts[1];
            ResourceLocation modelLoc = Compat.rl(namespace, "models/" + path + ".json");
            java.util.Optional<net.minecraft.server.packs.resources.Resource> resource = resourceManager.getResource(modelLoc);
            if (resource.isEmpty()) {
                CreateTiers.LOGGER.error("Could not find base model to mutate: {}", modelLoc);
                return new JsonObject();
            }

            JsonObject model = JsonParser.parseReader(new InputStreamReader(resource.get().open(), StandardCharsets.UTF_8))
                    .getAsJsonObject();

            model = ModelInheritance.resolve(model, parent -> {
                ResourceLocation id = ResourceLocation.tryParse(parent);
                if (id == null) throw new IllegalArgumentException("Invalid model parent: " + parent);
                return readJsonObject(resourceManager,
                        Compat.rl(id.getNamespace(), "models/" + id.getPath() + ".json"));
            });

            JsonObject texturesObj = model.has("textures")
                    ? model.getAsJsonObject("textures").deepCopy()
                    : new JsonObject();
            textures.forEach(texturesObj::addProperty);
            model.add("textures", texturesObj);

            if (model.has("elements")) {
                JsonArray elements = model.getAsJsonArray("elements");
                JsonArray newElements = new JsonArray();
                for (JsonElement el : elements) {
                    JsonObject element = el.getAsJsonObject();
                    String name = element.has("name") ? element.get("name").getAsString() : "";

                    if (excludeElements.contains(name)) continue;

                    int tintIndex = tintMap.getOrDefault(name, defaultTint);

                    newElements.add(ModelFaceTint.apply(element, texturesObj, tintIndex));
                }
                model.add("elements", newElements);
            }

            return model;
        } catch (Exception e) {
            CreateTiers.LOGGER.error("Failed to mutate model: " + baseModel, e);
            return new JsonObject();
        }
    }

    private static void generateShaftBlockstate(String tierName, Map<ResourceLocation, JsonObject> blockstates) {
        ResourceLocation modelLocation = Compat.rl(CreateTiers.MOD_ID,
                "block/" + tierName + "/shaft");
        blockstates.put(Compat.rl(CreateTiers.MOD_ID, "blockstates/shaft_" + tierName),
                createAxisBlockstate(modelLocation));
    }

    private static void generatePoweredShaftBlockstate(String tierName,
            Map<ResourceLocation, JsonObject> blockstates) {
        ResourceLocation model = Compat.rl(CreateTiers.MOD_ID, "block/" + tierName + "/powered_shaft");
        JsonObject root = new JsonObject();
        JsonObject variants = new JsonObject();

        JsonObject x = new JsonObject();
        x.addProperty("model", model.toString());
        x.addProperty("x", 90);
        x.addProperty("y", 90);
        variants.add("axis=x", x);

        JsonObject y = new JsonObject();
        y.addProperty("model", model.toString());
        variants.add("axis=y", y);

        JsonObject z = new JsonObject();
        z.addProperty("model", model.toString());
        z.addProperty("x", 90);
        z.addProperty("y", 180);
        variants.add("axis=z", z);

        root.add("variants", variants);
        blockstates.put(Compat.rl(CreateTiers.MOD_ID, "blockstates/powered_shaft_" + tierName), root);
    }

    private static void generateCogwheelBlockstate(String tierName, boolean isLarge,
            Map<ResourceLocation, JsonObject> blockstates) {
        String suffix = isLarge ? "large_cogwheel" : "cogwheel";
        ResourceLocation modelLocation = Compat.rl(CreateTiers.MOD_ID,
                "block/" + tierName + "/" + suffix);
        blockstates.put(
                Compat.rl(CreateTiers.MOD_ID, "blockstates/" + suffix + "_" + tierName),
                createAxisBlockstate(modelLocation));
    }

    private static void generateEncasedShaftBlockstate(String tierName, String casingType,
            Map<ResourceLocation, JsonObject> blockstates) {
        String blockName = casingType + "_encased_shaft_" + tierName;
        ResourceLocation modelLocation = Compat.rl(CreateTiers.MOD_ID,
                "block/" + tierName + "/" + casingType + "_encased_shaft");
        blockstates.put(Compat.rl(CreateTiers.MOD_ID, "blockstates/" + blockName),
                createAxisBlockstateNoWaterlogged(modelLocation));
    }

    private static void generateEncasedCogwheelBlockstate(String tierName, String casingType, boolean isLarge,
            Map<ResourceLocation, JsonObject> blockstates) {
        String suffix = isLarge ? "large_cogwheel" : "cogwheel";
        String blockName = casingType + "_encased_" + suffix + "_" + tierName;
        String modelPrefix = CreateTiers.MOD_ID + ":block/" + tierName + "/" + casingType + "_encased_" + suffix;
        blockstates.put(
                Compat.rl(CreateTiers.MOD_ID, "blockstates/" + blockName),
                createEncasedCogwheelBlockstate(modelPrefix));
    }

    private static void generateGearboxModels(String tierName, Map<ResourceLocation, JsonElement> models,
            net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        String prefix = "block/" + tierName + "/";

        Map<String, String> textures = new HashMap<>();
        textures.put("0", "create:block/andesite_casing");
        textures.put("1", "create:block/gearbox");
        textures.put("particle", "create:block/andesite_casing");

        models.put(Compat.rl(CreateTiers.MOD_ID, "models/" + prefix + "gearbox"),
                mutateModel(Compat.rl("create", "block/gearbox/block"), textures, Map.of(), 0, Collections.emptySet(), resourceManager));
    }

    private static void generateGearboxBlockstate(String tierName, Map<ResourceLocation, JsonObject> blockstates) {
        ResourceLocation modelLocation = Compat.rl(CreateTiers.MOD_ID,
                "block/" + tierName + "/gearbox");
        blockstates.put(Compat.rl(CreateTiers.MOD_ID, "blockstates/gearbox_" + tierName),
                createAxisBlockstateNoWaterlogged(modelLocation));
    }

    private static JsonObject createAxisBlockstate(ResourceLocation model) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();
        for (Direction.Axis axis : Direction.Axis.values()) {
            for (boolean waterlogged : new boolean[]{false, true}) {
                JsonObject variant = new JsonObject();
                variant.addProperty("model", model.toString());
                if (axis == Direction.Axis.X) {
                    variant.addProperty("x", 90);
                    variant.addProperty("y", 90);
                } else if (axis == Direction.Axis.Z) {
                    variant.addProperty("x", 90);
                }
                variants.add("axis=" + axis.getName() + ",waterlogged=" + waterlogged, variant);
            }
        }
        blockstate.add("variants", variants);
        return blockstate;
    }

    private static JsonObject createAxisBlockstateNoWaterlogged(ResourceLocation model) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();
        for (Direction.Axis axis : Direction.Axis.values()) {
            JsonObject variant = new JsonObject();
            variant.addProperty("model", model.toString());
            if (axis == Direction.Axis.X) {
                variant.addProperty("x", 90);
                variant.addProperty("y", 90);
            } else if (axis == Direction.Axis.Z) {
                variant.addProperty("x", 90);
            }
            variants.add("axis=" + axis.getName(), variant);
        }
        blockstate.add("variants", variants);
        return blockstate;
    }

    private static JsonObject createEncasedCogwheelBlockstate(String modelPrefix) {
        JsonObject blockstate = new JsonObject();
        JsonObject variants = new JsonObject();
        for (Direction.Axis axis : Direction.Axis.values()) {
            for (boolean topShaft : new boolean[]{false, true}) {
                for (boolean bottomShaft : new boolean[]{false, true}) {
                    String suffix = (topShaft ? "_top" : "") + (bottomShaft ? "_bottom" : "");
                    JsonObject variant = new JsonObject();
                    variant.addProperty("model", modelPrefix + suffix);
                    if (axis == Direction.Axis.X) {
                        variant.addProperty("x", 90);
                        variant.addProperty("y", 90);
                    } else if (axis == Direction.Axis.Z) {
                        variant.addProperty("x", 90);
                    }
                    variants.add("axis=" + axis.getName() + ",top_shaft=" + topShaft + ",bottom_shaft=" + bottomShaft, variant);
                }
            }
        }
        blockstate.add("variants", variants);
        return blockstate;
    }
}
