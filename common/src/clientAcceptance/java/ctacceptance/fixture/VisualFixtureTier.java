package ctacceptance.fixture;

import net.minecraft.resources.ResourceLocation;
import java.util.Map;

/** The historical controls must still load without the new API. */
public final class VisualFixtureTier {
    private VisualFixtureTier() {}

    public static boolean register() throws ReflectiveOperationException {
        Class<?> visuals;
        try {
            visuals = Class.forName("com.createtiers.api.TierVisuals");
        } catch (ClassNotFoundException historical) {
            return false;
        }
        Object style = visuals.getConstructor(Map.class, Map.class, Map.class, boolean.class, boolean.class)
                .newInstance(Map.of("shaft_side", ResourceLocation.tryParse("minecraft:block/gold_block"),
                                     "shaft_end", ResourceLocation.tryParse("minecraft:block/gold_block")),
                        Map.of("block/shaft_half", ResourceLocation.tryParse("minecraft:block/diamond_block")),
                        Map.of(), false, true);
        Class<?> tier = Class.forName("com.createtiers.api.Tier");
        Object builder = tier.getMethod("builder").invoke(null);
        Class<?> b = builder.getClass();
        b.getMethod("name", String.class).invoke(builder, "acceptance_visual");
        b.getMethod("maxRPM", int.class).invoke(builder, 1024);
        b.getMethod("maxSU", int.class).invoke(builder, 1024);
        b.getMethod("color", int.class).invoke(builder, 0x113355);
        b.getMethod("visuals", visuals).invoke(builder, style);
        Object custom = b.getMethod("build").invoke(builder);
        Class.forName("com.createtiers.api.TierRegistry").getMethod("register", ResourceLocation.class, tier)
                .invoke(null, ResourceLocation.tryParse("createtiers:acceptance_visual"), custom);
        var register = Class.forName("com.createtiers.api.TierUpgradeRegistry")
                .getMethod("register", ResourceLocation.class, ResourceLocation.class, boolean.class);
        for (String block : new String[]{"creative_motor", "rotation_speed_controller"})
            register.invoke(null, ResourceLocation.tryParse("create:" + block),
                    ResourceLocation.tryParse("createtiers:acceptance_visual"), false);
        return true;
    }
}
