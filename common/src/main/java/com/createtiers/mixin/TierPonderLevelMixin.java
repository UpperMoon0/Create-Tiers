package com.createtiers.mixin;

import com.createtiers.client.TierPonder;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;

@Mixin(value = PonderLevel.class, remap = false)
public abstract class TierPonderLevelMixin implements TierPonder.Preview {
    @Shadow protected Map<BlockPos, BlockState> originalBlocks;
    @Shadow protected Map<BlockPos, CompoundTag> originalBlockEntities;
    @Unique private TierPonder createtiers$preview;

    @Override
    public void createtiers$preview(TierPonder preview) {
        createtiers$preview = preview;
        preview.prepare(originalBlocks, originalBlockEntities);
    }

    // Scripts can introduce new blocks after the initial schematic was restored.
    @ModifyVariable(method = {"setBlock", "m_7731_"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockState createtiers$replacePlacement(BlockState state) {
        return createtiers$preview == null ? state : createtiers$preview.replace(state);
    }
}
