package ctacceptance.observer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

final class BodyChecks {
    static void verify(Minecraft mc, BlockPos mixer) {
        var state = mc.level.getBlockState(mixer);
        var body = mc.getBlockRenderer().getBlockModel(state);
        var data = body.getModelData(mc.level, mixer, state, net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
        var faces = body.getQuads(state, null, RandomSource.create(71), data, null);
        if (faces.stream().noneMatch(face -> face.getSprite().contents().name().toString().equals("minecraft:block/lapis_block")))
            throw new AssertionError("Mixer body override is missing");
    }
}
