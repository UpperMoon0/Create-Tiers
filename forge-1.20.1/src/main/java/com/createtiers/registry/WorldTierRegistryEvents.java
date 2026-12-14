package com.createtiers.registry;

import com.createtiers.CreateTiers;
import com.createtiers.foundation.utility.WorldTierRegistryManifest;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;

@Mod.EventBusSubscriber(modid = CreateTiers.MOD_ID)
public final class WorldTierRegistryEvents {
    private WorldTierRegistryEvents() {}

    @SubscribeEvent
    public static void beforeWorldLoad(ServerAboutToStartEvent event) {
        WorldTierRegistryManifest.checkWorld(event.getServer());
        com.createtiers.foundation.utility.TierSchematicJournal.open(event.getServer());
    }

    @SubscribeEvent
    public static void missingMappings(MissingMappingsEvent event) {
        event.getMappings(ForgeRegistries.Keys.BLOCKS, CreateTiers.MOD_ID).forEach(mapping -> mapping.fail());
        event.getMappings(ForgeRegistries.Keys.ITEMS, CreateTiers.MOD_ID).forEach(mapping -> mapping.fail());
    }
}
