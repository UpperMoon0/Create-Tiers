package com.createtiers.mixin;

import com.createtiers.compat.AdditionalLogistics;
import com.createtiers.compat.LazyTierData;
import com.createtiers.compat.LazyTierStore;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = AdditionalLogistics.BASE + "AbstractLowEntityKineticBlockEntity", remap = false)
public abstract class LazyEndpointMixin implements LazyTierStore.Endpoint {
    @Shadow protected boolean lazyDirty;
    @Unique private boolean createtiers$firstTick = true;

    @Unique private LazyTierStore.Boundary createtiers$boundary;

    @Override public void createtiers$watch(LazyTierStore.Boundary boundary) {
        createtiers$boundary = boundary;
    }

    // CAL persists offsets. A restored endpoint can otherwise skip its first graph walk.
    @Inject(method = "tick", at = @At("HEAD"), require = 1)
    private void createtiers$refreshOnLoad(CallbackInfo ci) {
        if (!createtiers$firstTick && createtiers$boundary == null) return;
        KineticBlockEntity self = (KineticBlockEntity) (Object) this;
        if (self.getLevel() instanceof ServerLevel level && (createtiers$firstTick
                || (level.getGameTime() % 10 == 0 && createtiers$boundary.changed(level)))) lazyDirty = true;
        createtiers$firstTick = false;
    }

    @Unique private int createtiers$lazyRpm = Integer.MAX_VALUE;
    @Unique private int createtiers$lazySu = -1;

    @Override public int createtiers$rpm() { return createtiers$lazyRpm; }
    @Override public int createtiers$su() { return createtiers$lazySu; }

    @Override public void createtiers$limits(int rpm, int su) {
        if (createtiers$lazyRpm == rpm && createtiers$lazySu == su) return;
        createtiers$lazyRpm = rpm;
        createtiers$lazySu = su;
        KineticBlockEntity self = (KineticBlockEntity) (Object) this;
        self.networkDirty = true;
        if (self.getLevel() instanceof ServerLevel) self.setChanged();
    }

    @Inject(method = "walkBlocks(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Ldev/khloeleclair/create/additionallogistics/common/content/kinetics/lazy/base/AbstractLowEntityKineticBlockEntity$WalkResult;",
            at = @At("RETURN"), require = 1)
    private static void createtiers$walk(Level world, BlockPos pos, CallbackInfoReturnable<Object> cir) {
        if (world instanceof ServerLevel level && cir.getReturnValue() instanceof LazyTierStore.Walk walk
                && AdditionalLogistics.source(level.getBlockState(pos).getBlock()) != null)
            LazyTierData.get(level).reconcile(level, walk);
    }
}
