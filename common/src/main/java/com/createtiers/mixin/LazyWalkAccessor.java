package com.createtiers.mixin;

import com.createtiers.compat.AdditionalLogistics;
import com.createtiers.compat.LazyTierStore;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Set;
import java.util.TreeMap;

@Pseudo
@Mixin(targets = AdditionalLogistics.BASE + "AbstractLowEntityKineticBlockEntity$WalkResult", remap = false)
public interface LazyWalkAccessor extends LazyTierStore.Walk {
    @Accessor("visited") Set<BlockPos> createtiers$visited();
    @Accessor("entities") TreeMap<BlockPos, KineticBlockEntity> createtiers$entities();
}
