package ctacceptance.observer;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import java.util.HashSet;
import java.util.Set;

/** Exercise the real baked resources and Flywheel partials, not generated JSON alone. */
public final class VisualCustomizationChecks {
    private static final String GOLD = "minecraft:block/gold_block";
    private static final String DIAMOND = "minecraft:block/diamond_block";
    private VisualCustomizationChecks() {}

    private static Set<String> sprites(BakedModel model, BlockState state) {
        Set<String> result = new HashSet<>();
        for (Direction side : Direction.values()) {
            model.getQuads(state, side, RandomSource.create(71)).forEach(
                    quad -> result.add(quad.getSprite().contents().name().toString()));
        }
        model.getQuads(state, null, RandomSource.create(71)).forEach(
                quad -> result.add(quad.getSprite().contents().name().toString()));
        return result;
    }

    public static boolean verify(Minecraft mc, String controlTier) {
        ResourceLocation customId = ResourceLocation.tryParse("createtiers:shaft_acceptance_visual");
        if (!BuiltInRegistries.BLOCK.containsKey(customId)) {
            try {
                Class.forName("com.createtiers.api.TierVisuals");
                throw new AssertionError("New visual API present but fixture tier is missing");
            } catch (ClassNotFoundException historical) {
                return false;
            }
        }
        var custom = BuiltInRegistries.BLOCK.get(customId);
        var control = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("createtiers:shaft_" + controlTier));
        var customState = custom.defaultBlockState();
        var controlState = control.defaultBlockState();
        BakedModel customModel = mc.getBlockRenderer().getBlockModel(customState);
        BakedModel controlModel = mc.getBlockRenderer().getBlockModel(controlState);
        BakedModel customItem = mc.getItemRenderer().getModel(new ItemStack(custom), mc.level, mc.player, 0);
        BakedModel controlItem = mc.getItemRenderer().getModel(new ItemStack(control), mc.level, mc.player, 0);
        BakedModel missing = mc.getModelManager().getMissingModel();
        require(customModel != missing && controlModel != missing && customItem != missing && controlItem != missing,
                "Missing customized/control block or inventory model");
        require(sprites(customItem, null).contains(GOLD), "Customized inventory shaft did not use gold texture");
        require(!sprites(controlItem, null).contains(GOLD), "Customized texture leaked to control inventory shaft");
        require((mc.getBlockColors().getColor(customState, mc.level, BlockPos.ZERO, 0) & 0xffffff) == 0xffffff,
                "Disabled shaft tint was not neutral");
        try {
            Class<?> partials = Class.forName("com.createtiers.client.AllTieredPartialModels");
            var forTier = partials.getMethod("forTier", String.class);
            Object customPartials = forTier.invoke(null, "acceptance_visual");
            Object controlPartials = forTier.invoke(null, controlTier);
            require(customPartials != null && controlPartials != null, "Missing tier partial sets");
            PartialModel customShaft = (PartialModel) customPartials.getClass().getField("SHAFT").get(customPartials);
            PartialModel controlShaft = (PartialModel) controlPartials.getClass().getField("SHAFT").get(controlPartials);
            PartialModel half = (PartialModel) customPartials.getClass().getField("SHAFT_HALF").get(customPartials);
            // Invoke Flywheel's public baked-model getter directly (not Minecraft obfuscated reflection).
            require(sprites(customShaft.get(), customState).contains(GOLD), "Rotating shaft override missing");
            require(!sprites(controlShaft.get(), controlState).contains(GOLD), "Override leaked to control partial");
            require(sprites(half.get(), customState).contains(DIAMOND), "Full partial-model override missing");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not resolve actual tiered Flywheel partials", failure);
        }
        return true;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
