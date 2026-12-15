package com.createtiers.data;

import com.createtiers.CreateTiers;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.recipe.TierUpgradeRecipe;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.function.BiFunction;

/** Disposable profile runner only. The witness belongs to the exact reload future. */
public final class ProfileReload {
    private ProfileReload() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                BiFunction<MinecraftServer, ResourceLocation, Object> lookup) {
        String nonce = System.getenv("CT_PROFILE_RELOAD_NONCE");
        if (nonce == null || !nonce.matches("[a-f0-9]{32}")) return;
        dispatcher.register(Commands.literal("ct_profile_reload")
                .requires(source -> source.hasPermission(4) && source.getEntity() == null)
                .executes(context -> {
                    var server = context.getSource().getServer();
                    server.reloadResources(server.getPackRepository().getSelectedIds())
                            .thenRunAsync(() -> {
                                if ("1".equals(System.getenv("CT_PROFILE_SCRIPTED"))) verify(server, lookup);
                                CreateTiers.LOGGER.info("CT_PROFILE_RELOAD_OK_{}", nonce);
                            }, server).exceptionally(error -> {
                                CreateTiers.LOGGER.error("CT_PROFILE_RELOAD_FAILED_" + nonce, error);
                                return null;
                            });
                    return 1;
                }));
    }

    private static void verify(MinecraftServer server, BiFunction<MinecraftServer, ResourceLocation, Object> lookup) {
        var item = ResourceLocation.tryParse("create:shaft");
        for (String name : new String[]{"ct_profile_low", "ct_profile_high"}) {
            var tier = ResourceLocation.tryParse("createtiers:" + name);
            var upgrade = TierUpgradeRegistry.get(item, tier);
            boolean expected = name.equals("ct_profile_low");
            if (upgrade == null || upgrade.defaultRecipe() != expected)
                throw new IllegalStateException("Missing or changed authorization for " + tier);
            var id = ResourceLocation.tryParse("createtiers:" + GeneratedUpgradeRecipeIds.path(tier, item));
            Object recipe = lookup.apply(server, id);
            if (expected ? !(recipe instanceof TierUpgradeRecipe actual && tier.equals(actual.tierId())
                    && item.equals(actual.inputId())) : recipe != null)
                throw new IllegalStateException("Unexpected live recipe after reload for " + id);
        }
    }
}
