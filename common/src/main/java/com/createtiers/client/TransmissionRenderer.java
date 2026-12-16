package com.createtiers.client;

import com.createtiers.content.transmission.TransmissionDrive.State;
import com.createtiers.content.transmission.TransmissionEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.registries.BuiltInRegistries;

import static com.simibubi.create.content.kinetics.base.HorizontalKineticBlock.HORIZONTAL_FACING;

public final class TransmissionRenderer implements BlockEntityRenderer<TransmissionEntity> {
    public TransmissionRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(TransmissionEntity be, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        String key = be.part().input() ? BuiltInRegistries.BLOCK.getKey(be.part()).getPath()
                : be.part().mounted(be.getBlockState()).modelKey();
        var parts = TransmissionModels.parts.get(key);
        if (parts == null) return;
        var facing = be.getBlockState().getValue(HORIZONTAL_FACING);
        float angle = KineticBlockEntityRenderer.getAngleForBe(be, be.getBlockPos(), facing.getAxis())
                * facing.getAxisDirection().getStep();
        pose.pushPose();
        pose.translate(.5, .5, .5);
        pose.mulPose(Axis.YP.rotationDegrees(270 - facing.toYRot()));
        for (var entry : parts.entrySet()) {
            String name = entry.getKey();
            if (name.equals("flag") && be.status() != State.TRIPPED && be.status() != State.OVERLOADED) continue;
            if (name.equals("ready") && be.status() != State.RUNNING) continue;
            pose.pushPose();
            switch (name) {
                case "direction" -> {
                    if (be.reversed()) {
                        pose.translate(-6 / 16f, 0, 0);
                        pose.mulPose(Axis.YP.rotationDegrees(180));
                    }
                }
                case "flag", "ready" -> {}
                default -> {
                    if (name.equals("input_gear")) pose.translate(-2.6 * be.slide(partial) / 16, 0, 0);
                    if (!name.equals("jaw") || be.status() == State.RUNNING)
                        pose.mulPose(Axis.XP.rotation(angle));
                }
            }
            pose.translate(-.5, -.5, -.5);
            CachedBuffers.partial(entry.getValue(), be.getBlockState()).light(light)
                    .renderInto(pose, buffers.getBuffer(RenderType.solid()));
            pose.popPose();
        }
        pose.popPose();
    }
}
