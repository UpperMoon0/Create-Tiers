package com.createtiers.foundation.utility;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Scoped metadata for the single native failed-placement drop invocation. */
public final class ContraptionTierDrops {
    private ContraptionTierDrops() {}

    private static final ThreadLocal<Capture> CURRENT = new ThreadLocal<>();

    private static final class Capture {
        final LevelAccessor world;
        final BlockPos pos;
        final BlockState state;
        final StructureBlockInfo captured;
        boolean consumed;

        Capture(LevelAccessor world, BlockPos pos, BlockState state, StructureBlockInfo captured) {
            this.world = world;
            this.pos = pos.immutable();
            this.state = state;
            this.captured = captured;
        }
    }

    public static void withCapture(LevelAccessor world, BlockPos pos, BlockState state,
            StructureBlockInfo captured, Runnable drop) {
        Capture previous = CURRENT.get();
        CURRENT.set(new Capture(world, pos, state, captured));
        try {
            drop.run();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    public static void preserve(BlockState state, LootParams.Builder params, List<ItemStack> drops) {
        Capture capture = CURRENT.get();
        if (capture == null || capture.consumed || capture.world != params.getLevel()
                || capture.state != state
                || params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) != null) return;
        Vec3 origin = params.getOptionalParameter(LootContextParams.ORIGIN);
        if (origin == null || !capture.pos.equals(BlockPos.containing(origin))) return;
        capture.consumed = true;
        AttachedTierDrops.preserveCaptured(state, capture.captured.state(), capture.captured.nbt(), drops);
    }
}
