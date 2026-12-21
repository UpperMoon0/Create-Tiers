package com.createtiers.compat;

import com.createtiers.api.CreateTiersAPI;
import com.createtiers.api.TierComponentAdapters;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Exact CAL 1.4.5 registry, including its itemless casing states. */
public final class AdditionalLogistics {
    public static final String MOD = "createadditionallogistics";
    public static final String VERSION = "1.4.5";
    public static final String BASE = "dev.khloeleclair.create.additionallogistics.common.content.kinetics.lazy.base.";
    private static final Map<ResourceLocation, ResourceLocation> SOURCES = new HashMap<>();
    private static volatile boolean enabled;

    private AdditionalLogistics() {}

    private static ResourceLocation id(String name) {
        return ResourceLocation.tryParse(MOD + ":" + name);
    }

    public static void install(String version) {
        if (!VERSION.equals(version)) return;
        List<String> names = new ArrayList<>(List.of("lazy_shaft", "lazy_cogwheel", "lazy_large_cogwheel", "flexible_shaft"));
        for (var dye : DyeColor.values()) names.add(dye.getName() + "_flexible_shaft");
        List<TierComponentAdapters.Adapter> adapters = new ArrayList<>();
        for (String name : names) {
            var source = id(name);
            CreateTiersAPI.registerComponent(source);
            SOURCES.put(source, source);
            adapters.add(new TierComponentAdapters.Adapter(source, TierComponentAdapters.VisualPolicy.PRESERVE, List.of()));
            for (String casing : List.of("andesite", "brass", "copper", "industrial_iron", "weathered_iron")) {
                var target = id(casing + "_encased_" + name);
                SOURCES.put(target, source);
                adapters.add(new TierComponentAdapters.Adapter(target, TierComponentAdapters.VisualPolicy.PRESERVE,
                        List.of(new TierComponentAdapters.Replacement(source))));
            }
        }
        var accelerator = id("package_accelerator");
        CreateTiersAPI.registerComponent(accelerator);
        adapters.add(new TierComponentAdapters.Adapter(accelerator, TierComponentAdapters.VisualPolicy.PRESERVE, List.of()));
        TierComponentAdapters.registerAll(adapters);
        enabled = true;
    }

    public static ResourceLocation source(Block block) {
        return enabled ? SOURCES.get(BuiltInRegistries.BLOCK.getKey(block)) : null;
    }

    /** Flexible shafts only have an entity when a port is active. Never change the live state. */
    public static BlockState validationState(Block block) {
        BlockState state = block.defaultBlockState();
        if (source(block) != null && block.getStateDefinition().getProperty("active") instanceof BooleanProperty active)
            return state.setValue(active, true);
        return state;
    }
}
