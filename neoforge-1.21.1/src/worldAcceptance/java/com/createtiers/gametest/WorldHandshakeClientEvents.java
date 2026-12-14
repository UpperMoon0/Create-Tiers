package com.createtiers.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
@EventBusSubscriber(modid = "createtiers", value = Dist.CLIENT)
public final class WorldHandshakeClientEvents {
    private static WorldHandshakeClient client;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws java.io.IOException { tick(); }

    private static void tick() throws java.io.IOException {
        if (client == null) client = new WorldHandshakeClient(new WorldHandshakeClient.Connection() {
            @Override public void join(Minecraft mc, String address) { ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(address), new ServerData("Acceptance", address, ServerData.Type.OTHER), false, null); }
            @Override public void disconnect(Minecraft mc) { mc.disconnect(new TitleScreen()); }
        });
        client.tick();
    }
}
