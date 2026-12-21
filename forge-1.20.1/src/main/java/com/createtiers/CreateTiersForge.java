package com.createtiers;

import com.createtiers.compat.AdditionalLogistics;
import net.minecraftforge.fml.ModList;
import com.createtiers.content.transmission.TransmissionDrive;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.api.TierRegistry;
import net.minecraftforge.network.NetworkRegistry;
import java.util.function.Predicate;
import com.createtiers.foundation.utility.TierSchematicEscrowData;
import net.minecraft.server.level.ServerLevel;
import com.createtiers.registry.ModBlocks;
import com.createtiers.registry.ModCreativeTabs;
import com.createtiers.registry.ModRecipes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(CreateTiers.MOD_ID)
public class CreateTiersForge {

    public CreateTiersForge(FMLJavaModLoadingContext context) {
        Compat.init(ResourceLocation::new);

        CreateTiers.PACK_FORMAT = SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES);
        CreateTiers.SERVER_PACK_FORMAT = SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA);

        IEventBus modEventBus = context.getModEventBus();

        ModList.get().getModContainerById(AdditionalLogistics.MOD)
                .ifPresent(mod -> AdditionalLogistics.install(mod.getModInfo().getVersion().toString()));
        ModCreativeTabs.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModRecipes.register(modEventBus);
        modEventBus.addListener(this::commonSetup);

        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.addListener((TickEvent.LevelTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel server) {
                TransmissionDrive.endLevelTick(server);
                TierSchematicEscrowData.tick(server);
            }
        });

        CreateTiers.LOGGER.info("Create Tiers (Forge 1.20.1) initialized");
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            TierUpgradeRegistry.validateTargets();
            // Forge can admit a player before recipe decoding sees a missing
            // tier. Negotiate the frozen gameplay registry during FML login.
            String version = TierRegistryProtocol.version(TierRegistry.getAllTierIds(),
                    TierRegistry::get, TierUpgradeRegistry.getAll());
            Predicate<String> matches = remote -> {
                if (version.equals(remote)) return true;
                // Forge probes channel optionality on every status refresh.
                // These sentinels are not a rejected client's registry.
                if (NetworkRegistry.ACCEPTVANILLA.equals(remote) || NetworkRegistry.ABSENT.version().equals(remote))
                    return false;
                CreateTiers.LOGGER.warn("createtiers:registry mismatch. Match the Create Tiers build, "
                        + "startup tier definitions and upgrades on both sides. Local protocol {}", version);
                return false;
            };
            NetworkRegistry.newSimpleChannel(new ResourceLocation(CreateTiers.MOD_ID, "registry"),
                    () -> version, matches, matches);
        });
    }
}
