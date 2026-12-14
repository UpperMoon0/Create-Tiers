package com.createtiers.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid = "createtiers", value = Dist.CLIENT)
public final class WorldHandshakeClientEvents {
    private static WorldHandshakeClient client;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws java.io.IOException {
        if (event.phase != TickEvent.Phase.END) return;
        tick();
    }

    private static void tick() throws java.io.IOException {
        if (client == null) client = new WorldHandshakeClient(new WorldHandshakeClient.Connection() {
            @Override public void join(Minecraft mc, String address) { ConnectScreen.startConnecting(mc.screen, mc, ServerAddress.parseString(address), new ServerData("Acceptance", address, false), false); }
            @Override public void disconnect(Minecraft mc) { mc.clearLevel(new TitleScreen()); }
        });
        client.tick();
    }
}
