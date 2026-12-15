package com.createtiers.mixin;

import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.TorquePropagator;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(value = TorquePropagator.class, remap = false)
public interface TorquePropagatorNetworkAccessor {
    @Accessor("networks")
    static Map<LevelAccessor, Map<Long, KineticNetwork>> createtiers$networks() {
        throw new AssertionError("TorquePropagator accessor not applied");
    }
}
