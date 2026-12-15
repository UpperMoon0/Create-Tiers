package ctacceptance.fixture;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.common.Mod;

/** Isolated fixture used with both historical and current production JARs. */
@Mod("ct_acceptance_fixture")
public final class ConstructorFixture {
    public ConstructorFixture() {
        if (Boolean.getBoolean("ct.acceptance.seedTier")) {
            try {
                // The 0.2.4 and current public tier APIs have the same signature.
                // Reflection keeps the no-Create-Tiers control independent.
                Class<?> tier = Class.forName("com.createtiers.api.Tier");
                Object value = tier.getConstructor(String.class, int.class, int.class,
                        int.class, int.class, String.class)
                        .newInstance("acceptance", 128, 512, 0x66CCFF, 0x44AAEE, "Acceptance");
                Class.forName("com.createtiers.api.TierRegistry")
                        .getMethod("register", ResourceLocation.class, tier)
                        .invoke(null, ResourceLocation.fromNamespaceAndPath("createtiers", "acceptance"), value);
                if (!Boolean.getBoolean("ct.acceptance.failConstructor")) {
                    VisualFixtureTier.register();
                    // The healthy case uses only the candidate; historical error controls
                    // must never depend on the newer attached-upgrade API.
                    var register = Class.forName("com.createtiers.api.TierUpgradeRegistry")
                            .getMethod("register", ResourceLocation.class, ResourceLocation.class, boolean.class);
                    ResourceLocation tierId = ResourceLocation.fromNamespaceAndPath("createtiers", "acceptance");
                    for (String item : new String[] {"shaft", "cogwheel", "vertical_gearbox"}) {
                        register.invoke(null, ResourceLocation.fromNamespaceAndPath("create", item), tierId, false);
                    }
                }
                System.out.println("CT_ACCEPTANCE_TIER_SEEDED");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("CT_ACCEPTANCE_FIXTURE_SETUP_FAILED", e);
            }
        }
        if (Boolean.getBoolean("ct.acceptance.failConstructor")) {
            throw new IllegalStateException("CT_SENTINEL_CONSTRUCTOR_FAILURE");
        }
    }
}
