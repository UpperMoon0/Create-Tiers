package com.createtiers.client;

import com.createtiers.api.Tier;
import com.createtiers.content.kinetics.TieredCogwheelBlock;
import com.createtiers.content.kinetics.TieredEncasedCogwheelBlock;
import com.createtiers.content.kinetics.TieredEncasedShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlockEntity;
import com.createtiers.content.kinetics.TieredPoweredShaftBlock;
import com.createtiers.content.kinetics.TieredCogwheelBlockEntity;
import com.createtiers.content.kinetics.TieredGearboxBlock;
import com.createtiers.content.kinetics.TieredGearboxBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import com.simibubi.create.content.kinetics.simpleRelays.SimpleKineticBlockEntity;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.data.Iterate;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.block.state.BlockState;

public class TieredKineticBlockEntityRenderer<T extends KineticBlockEntity> extends KineticBlockEntityRenderer<T> {

    public TieredKineticBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(T be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        if (VisualizationManager.supportsVisualization(be.getLevel())) return;

        BlockState state = be.getBlockState();
        if (state.getBlock() instanceof TieredGearboxBlock gearbox) {
            renderGearbox(be, gearbox, ms, buffer, light);
        } else if (state.getBlock() instanceof TieredEncasedShaftBlock encasedShaft) {
            renderEncasedShaft(be, encasedShaft, ms, buffer, light);
        } else if (state.getBlock() instanceof TieredEncasedCogwheelBlock encasedCog) {
            renderEncasedCogwheel(be, encasedCog, ms, buffer, light);
        } else if (state.getBlock() instanceof TieredShaftBlock shaftBlock) {
            renderShaft(be, shaftBlock, ms, buffer, light);
        } else if (state.getBlock() instanceof TieredPoweredShaftBlock poweredShaft) {
            renderPoweredShaft(be, poweredShaft, ms, buffer, light);
        } else if (state.getBlock() instanceof TieredCogwheelBlock cogBlock) {
            renderCogwheel(be, cogBlock, ms, buffer, light);
        } else {
            super.renderSafe(be, partialTicks, ms, buffer, light, overlay);
        }
    }

    private void renderGearbox(T be, TieredGearboxBlock block, PoseStack ms, MultiBufferSource buffer, int light) {
        Tier tier = block.getTier();
        AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(tier);
        Axis boxAxis = be.getBlockState().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS);
        BlockPos pos = be.getBlockPos();

        float time = AnimationTickHolder.getRenderTime(be.getLevel());

        VertexConsumer vc = buffer.getBuffer(RenderType.solid());

        for (Direction direction : Iterate.directions) {
            Axis axis = direction.getAxis();
            if (boxAxis == axis)
                continue;

            SuperByteBuffer shaft = CachedBuffers.partialFacing(partials.SHAFT_HALF, be.getBlockState(), direction);
            float offset = getRotationOffsetForPosition(be, pos, axis);
            float angle = (time * be.getSpeed() * 3f / 10) % 360;

            if (be.getSpeed() != 0 && be.hasSource()) {
                BlockPos source = be.source.subtract(be.getBlockPos());
                Direction sourceFacing = Direction.getNearest(source.getX(), source.getY(), source.getZ());
                angle = TieredGearboxVisual.getDirectionalSpeed(angle, sourceFacing, direction);
            }

            float finalAngle = (angle + offset) / 180f * (float) Math.PI;
            kineticRotationTransform(shaft, be, axis, finalAngle, light);
            applyColor(be, shaft, PartRendering.color(be, tier, "shaft_half", tier.getRenderedShaftColor()));
            shaft.renderInto(ms, vc);
        }
    }

    private void renderShaft(T be, TieredShaftBlock block, PoseStack ms, MultiBufferSource buffer, int light) {
        AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(block.getTier());
        SuperByteBuffer superBuffer = CachedBuffers.partialFacingVertical(partials.SHAFT, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
        Direction.Axis axis = getRotationAxisOf(be);
        BlockPos pos = be.getBlockPos();
        if (pos == null) return;
        float angle = getAngleForBe(be, pos, axis);

        transformAndRender(be, superBuffer, axis, angle, light, PartRendering.color(be, block.getTier(), "shaft", block.getTier().getRenderedShaftColor()), ms, buffer.getBuffer(getRenderType(be, be.getBlockState())));
    }

    private void renderPoweredShaft(T be, TieredPoweredShaftBlock block, PoseStack ms,
            MultiBufferSource buffer, int light) {
        AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(block.getTier());
        SuperByteBuffer superBuffer = CachedBuffers.partialFacingVertical(partials.POWERED_SHAFT, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
        Direction.Axis axis = getRotationAxisOf(be);
        BlockPos pos = be.getBlockPos();
        if (pos == null) return;
        float angle = getAngleForBe(be, pos, axis);
        transformAndRender(be, superBuffer, axis, angle, light, PartRendering.color(be, block.getTier(), "powered_shaft", block.getTier().getRenderedShaftColor()), ms,
                buffer.getBuffer(getRenderType(be, be.getBlockState())));
    }

    private void renderCogwheel(T be, TieredCogwheelBlock block, PoseStack ms, MultiBufferSource buffer, int light) {
        Tier tier = block.getTier();
        Direction.Axis axis = getRotationAxisOf(be);
        AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(tier);

        if (block.isLargeCog()) {
            VertexConsumer vc = buffer.getBuffer(RenderType.solid());

            SuperByteBuffer wheel = CachedBuffers.partialFacingVertical(partials.LARGE_COGWHEEL_SHAFTLESS, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
            float wheelAngle = getAngleForBe(be, be.getBlockPos(), axis);
            transformAndRender(be, wheel, axis, wheelAngle, light, PartRendering.color(be, tier, "large_cogwheel_shaftless", tier.getRenderedCogwheelColor()), ms, vc);

            float shaftAngle = getAngleForLargeCogShaft(be, axis);
            SuperByteBuffer shaft = CachedBuffers.partialFacingVertical(partials.COGWHEEL_SHAFT, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
            transformAndRender(be, shaft, axis, shaftAngle, light, PartRendering.color(be, tier, "cogwheel_shaft", tier.getRenderedShaftColor()), ms, vc);
        } else {
            VertexConsumer vc = buffer.getBuffer(RenderType.solid());

            SuperByteBuffer gear = CachedBuffers.partialFacingVertical(partials.COGWHEEL_SHAFTLESS, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
            float gearAngle = getAngleForBe(be, be.getBlockPos(), axis);
            transformAndRender(be, gear, axis, gearAngle, light, PartRendering.color(be, tier, "cogwheel_shaftless", tier.getRenderedCogwheelColor()), ms, vc);

            SuperByteBuffer shaft = CachedBuffers.partialFacingVertical(partials.COGWHEEL_SHAFT, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
            float shaftAngle = getAngleForBe(be, be.getBlockPos(), axis);
            transformAndRender(be, shaft, axis, shaftAngle, light, PartRendering.color(be, tier, "cogwheel_shaft", tier.getRenderedShaftColor()), ms, vc);
        }
    }

    private void renderEncasedShaft(T be, TieredEncasedShaftBlock block, PoseStack ms, MultiBufferSource buffer, int light) {
        AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(block.getTier());
        SuperByteBuffer superBuffer = CachedBuffers.partialFacingVertical(partials.SHAFT, be.getBlockState(),
                Direction.get(AxisDirection.POSITIVE, getRotationAxisOf(be)));
        Direction.Axis axis = getRotationAxisOf(be);
        BlockPos pos = be.getBlockPos();
        if (pos == null) return;
        float angle = getAngleForBe(be, pos, axis);

        transformAndRender(be, superBuffer, axis, angle, light, PartRendering.color(be, block.getTier(), "shaft", block.getTier().getRenderedShaftColor()), ms, buffer.getBuffer(getRenderType(be, be.getBlockState())));
    }

    private void renderEncasedCogwheel(T be, TieredEncasedCogwheelBlock block, PoseStack ms, MultiBufferSource buffer, int light) {
        Tier tier = block.getTier();
        Direction.Axis axis = getRotationAxisOf(be);
        AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(tier);

        PartialModel shaftlessModel = block.isLargeCog() ? partials.LARGE_COGWHEEL_SHAFTLESS : partials.COGWHEEL_SHAFTLESS;

        VertexConsumer vc = buffer.getBuffer(RenderType.solid());

        Direction facing = Direction.fromAxisAndDirection(axis, AxisDirection.POSITIVE);
        SuperByteBuffer wheel = CachedBuffers.partialFacingVertical(shaftlessModel, be.getBlockState(), facing);
        float wheelAngle = block.isLargeCog()
                ? BracketedKineticBlockEntityRenderer.getAngleForLargeCogShaft((SimpleKineticBlockEntity) be, axis)
                : getAngleForBe(be, be.getBlockPos(), axis);
        kineticRotationTransform(wheel, be, axis, wheelAngle, light);
        applyColor(be, wheel, PartRendering.color(be, tier, block.isLargeCog() ? "large_cogwheel_shaftless" : "cogwheel_shaftless", tier.getRenderedCogwheelColor()));
        wheel.renderInto(ms, vc);

        float shaftAngle = block.isLargeCog()
                ? BracketedKineticBlockEntityRenderer.getAngleForLargeCogShaft((SimpleKineticBlockEntity) be, axis)
                : getAngleForBe(be, be.getBlockPos(), axis);

        for (Direction d : Iterate.directionsInAxis(axis)) {
            if (!block.hasShaftTowards(be.getLevel(), be.getBlockPos(), be.getBlockState(), d))
                continue;
            SuperByteBuffer shaft = CachedBuffers.partialFacing(AllTieredPartialModels.forTier(tier).SHAFT_HALF, be.getBlockState(), d);
            kineticRotationTransform(shaft, be, axis, shaftAngle, light);
            applyColor(be, shaft, PartRendering.color(be, tier, "shaft_half", tier.getRenderedShaftColor()));
            shaft.renderInto(ms, buffer.getBuffer(RenderType.solid()));
        }
    }

    private float getAngleForLargeCogShaft(T be, Direction.Axis axis) {
        BlockPos pos = be.getBlockPos();
        if (pos == null || be.getLevel() == null) return 0;
        float offset = BracketedKineticBlockEntityRenderer.getShaftAngleOffset(axis, pos);
        float time = AnimationTickHolder.getRenderTime(be.getLevel());
        return ((time * be.getSpeed() * 3f / 10 + offset) % 360) / 180 * (float) Math.PI;
    }

    private void transformAndRender(T be, SuperByteBuffer buffer, Direction.Axis axis, float angle, int light, int colorHex, PoseStack ms, VertexConsumer vc) {
        buffer.light(light);
        buffer.rotateCentered(angle, Direction.get(Direction.AxisDirection.POSITIVE, axis));

        buffer.color(AttachedTierVisuals.getRenderedColor(be, colorHex));

        buffer.renderInto(ms, vc);
    }

    private void applyColor(T be, SuperByteBuffer buffer, int colorHex) {
        buffer.color(AttachedTierVisuals.getRenderedColor(be, colorHex));
    }
}
