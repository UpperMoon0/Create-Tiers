package ctacceptance.fixture;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Test-only addon providers before and after Create Tiers' normal-priority handler. */
@EventBusSubscriber(modid = "ct_acceptance_fixture", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ColorProviderFixture {
    private ColorProviderFixture() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeTierRegistration(RegisterColorHandlersEvent.Item event) {
        register(event, "shaft");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterTierRegistration(RegisterColorHandlersEvent.Item event) {
        register(event, "cogwheel");
    }

    private static void register(RegisterColorHandlersEvent.Item event, String item) {
        if (!"healthy".equals(System.getProperty("ct.acceptance.mode"))) return;
        event.register((stack, channel) -> switch (channel) {
            case 0 -> 0xA13457;
            case 1 -> 0xB24668;
            case 2 -> 0xC35779;
            default -> throw new AssertionError("Synthetic tier channel reached addon provider: " + channel);
        }, BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", item)));
    }
}
