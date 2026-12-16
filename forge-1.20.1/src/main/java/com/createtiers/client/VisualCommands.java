package com.createtiers.client;

import com.createtiers.CreateTiers;
import net.minecraft.commands.Commands;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CreateTiers.MOD_ID, value = Dist.CLIENT)
public final class VisualCommands {
    private VisualCommands() {}

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("createtiers")
                .then(Commands.literal("visuals")
                        .then(Commands.literal("export").executes(ctx -> PartFinder.run(false)))
                        .then(Commands.literal("open").executes(ctx -> PartFinder.run(true)))));
    }
}
