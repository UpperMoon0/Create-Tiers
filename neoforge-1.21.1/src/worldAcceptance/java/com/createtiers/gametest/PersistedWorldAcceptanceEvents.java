package com.createtiers.gametest;

import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
@EventBusSubscriber(modid = "createtiers")
public final class PersistedWorldAcceptanceEvents {
    private static PersistedWorldAcceptance probe;

    @SubscribeEvent
    public static void start(ServerStartedEvent event) throws java.io.IOException {
        probe = new PersistedWorldAcceptance(event.getServer());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (probe != null) probe.session(event.getEntity(), true);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (probe != null) probe.session(event.getEntity(), false);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (probe != null) probe.tick();
    }
}
