package com.createtiers.mixin;

import com.createtiers.client.PartRendering;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.SuperByteBufferCache;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = CachedBuffers.class, remap = false)
abstract class FallbackPartsMixin {
    @Inject(method = "block(Lnet/createmod/catnip/render/SuperByteBufferCache$Compartment;"
            + "Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;",
            at = @At("HEAD"), cancellable = true)
    private static void createtiers$shaft(SuperByteBufferCache.Compartment<BlockState> cache, BlockState state,
            CallbackInfoReturnable<SuperByteBuffer> result) {
        var shaft = PartRendering.shaft(state);
        if (shaft != null) result.setReturnValue(CachedBuffers.partialFacingVertical(shaft, state,
                Direction.get(Direction.AxisDirection.POSITIVE, state.getValue(BlockStateProperties.AXIS))));
    }

    @ModifyVariable(method = {"partial", "partialFacing", "partialFacingVertical", "partialDirectional"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static PartialModel createtiers$part(PartialModel model) {
        return PartRendering.select(model);
    }
}
