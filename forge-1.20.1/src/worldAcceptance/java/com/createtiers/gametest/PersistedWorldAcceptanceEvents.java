package com.createtiers.gametest;

import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid = "createtiers")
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
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && probe != null) probe.tick();
    }
}
