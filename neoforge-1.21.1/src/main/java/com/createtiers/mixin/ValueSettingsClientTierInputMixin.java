package com.createtiers.mixin;

import com.createtiers.api.ITieredBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.client.TieredSpeedControllerInputScreen;
import com.createtiers.foundation.utility.AdjustableKineticTierPolicy;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.KineticScrollValueBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsClient;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsPacket;

import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.catnip.platform.CatnipServices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces Create's width-scaling value board for tier-aware signed RPM controls.
 * Untiered and unrelated Create controls keep the original interaction.
 */
@Mixin(value = ValueSettingsClient.class, remap = false)
public abstract class ValueSettingsClientTierInputMixin {

    @Shadow
    private Minecraft mc;

    @Shadow
    public BlockPos interactHeldPos;

    @Shadow
    public BehaviourType<?> interactHeldBehaviour;

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/createmod/catnip/gui/ScreenOpener;open(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private void createtiers$openTieredSpeedInput(Screen original) {
        if (interactHeldPos == null || interactHeldBehaviour == null || mc.level == null) {
            ScreenOpener.open(original);
            return;
        }

        // ValueSettingsClient's interaction fields are mutable. Capture the exact
        // world, position, BE and behavior used to open this editor.
        var level = mc.level;
        BlockPos pos = interactHeldPos.immutable();
        BehaviourType<?> type = interactHeldBehaviour;
        if (!(level.getBlockEntity(pos) instanceof KineticBlockEntity kinetic)
                || !(kinetic instanceof ITieredBlockEntity tiered)) {
            ScreenOpener.open(original);
            return;
        }

        Tier tier = tiered.getTier();
        KineticScrollValueBehaviour behaviour = AdjustableKineticTierPolicy.signedRpmBehaviour(kinetic);
        if (tier == null || behaviour == null || BlockEntityBehaviour.get(kinetic, type) != behaviour) {
            ScreenOpener.open(original);
            return;
        }

        int netId = behaviour.netId();
        ScreenOpener.open(new TieredSpeedControllerInputScreen(
                behaviour.getValue(),
                tier.getMaxRPM(),
                signedValue -> {
                    if (mc.level != level || level.getBlockEntity(pos) != kinetic
                            || BlockEntityBehaviour.get(kinetic, type) != behaviour
                            || AdjustableKineticTierPolicy.signedRpmBehaviour(kinetic) != behaviour
                            || !tier.equals(tiered.getTier())) {
                        if (mc.player != null)
                            mc.player.displayClientMessage(Component.translatable(
                                    "createtiers.speed_controller.input.target_changed"), true);
                        return;
                    }
                    int row = signedValue < 0 ? 0 : 1;
                    int value = Math.abs(signedValue);
                    CatnipServices.NETWORK.sendToServer(new ValueSettingsPacket(
                            pos, row, value, null, null, Direction.UP, false, netId));
                }));
    }
}