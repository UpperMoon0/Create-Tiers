package com.createtiers.content.transmission;

import com.createtiers.api.Tier;
import com.createtiers.api.Transmission;
import com.createtiers.registry.ModBlocks;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

/** Facing always points from the clutch to the cartridge. Only the two outer faces expose shafts. */
public final class TransmissionBlock extends HorizontalKineticBlock implements IBE<TransmissionEntity> {
    public final Tier tier;
    public final Transmission cartridge;

    public TransmissionBlock(Properties properties, Tier tier, Transmission cartridge) {
        super(properties.pushReaction(PushReaction.BLOCK));
        this.tier = tier;
        this.cartridge = cartridge;
    }

    public boolean input() { return cartridge == null; }

    public boolean matches(TransmissionBlock other) {
        return input() != other.input() && (input() ? other.cartridge.input() == tier : cartridge.input() == other.tier);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var pos = context.getClickedPos();
        var level = context.getLevel();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var neighbor = level.getBlockState(pos.relative(side));
            if (neighbor.getBlock() instanceof TransmissionBlock part && matches(part)) {
                var facing = input() ? side : side.getOpposite();
                if (neighbor.getValue(HORIZONTAL_FACING) == facing)
                    return defaultBlockState().setValue(HORIZONTAL_FACING, facing);
            }
        }
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection());
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        var entity = getBlockEntity(context.getLevel(), context.getClickedPos());
        if (entity != null && entity.resetTrip()) return InteractionResult.SUCCESS;
        return super.onWrenched(state, context);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction side) {
        var facing = state.getValue(HORIZONTAL_FACING);
        return side == (input() ? facing.getOpposite() : facing);
    }

    @Override public Class<TransmissionEntity> getBlockEntityClass() { return TransmissionEntity.class; }
    @Override public BlockEntityType<TransmissionEntity> getBlockEntityType() { return ModBlocks.TRANSMISSION.get(); }
}
