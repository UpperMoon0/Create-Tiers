package com.createtiers.registry;

import com.createtiers.CreateTiers;
import com.createtiers.foundation.utility.WorldTierRegistryManifest;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = CreateTiers.MOD_ID)
public final class WorldTierRegistryEvents {
    private WorldTierRegistryEvents() {}

    @SubscribeEvent
    public static void beforeWorldLoad(ServerAboutToStartEvent event) {
        WorldTierRegistryManifest.checkWorld(event.getServer());
        com.createtiers.foundation.utility.TierSchematicJournal.open(event.getServer());
    }
}
