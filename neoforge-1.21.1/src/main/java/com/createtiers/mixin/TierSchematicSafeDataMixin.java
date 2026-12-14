package com.createtiers.mixin;

import com.createtiers.foundation.utility.TierSchematicData;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SmartBlockEntity.class, remap = false)
public abstract class TierSchematicSafeDataMixin {
    @Inject(method = "writeSafe", at = @At("TAIL"))
    private void createtiers$writePaidIdentity(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        TierSchematicData.write((BlockEntity) (Object) this, tag);
    }
}
