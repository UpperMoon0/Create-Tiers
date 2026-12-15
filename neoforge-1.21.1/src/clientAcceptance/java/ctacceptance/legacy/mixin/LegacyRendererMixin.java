package ctacceptance.legacy.mixin;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "com.createtiers.client.TieredKineticBlockEntityRenderer", remap = false)
abstract class LegacyRendererMixin {
    @Redirect(method = {"renderShaft", "renderPoweredShaft", "renderCogwheel", "renderEncasedShaft"},
            at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/render/CachedBuffers;partial("
                    + "Ldev/engine_room/flywheel/lib/model/baked/PartialModel;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;"),
            require = 1)
    private SuperByteBuffer legacyPartial(PartialModel model, BlockState state) {
        return CachedBuffers.partial(model, state);
    }
}
