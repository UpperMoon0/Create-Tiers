package com.createtiers.mixin;

import com.createtiers.client.TierPonder;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(value = PonderUI.class, remap = false)
public abstract class TierPonderUIMixin {
    // Attached upgrades share an item ID with Create. Read the stack before Ponder discards it.
    @ModifyExpressionValue(method = {"of(Lnet/minecraft/world/item/ItemStack;)Lnet/createmod/ponder/foundation/ui/PonderUI;",
            "of(Lnet/minecraft/world/item/ItemStack;Lnet/createmod/ponder/foundation/PonderTag;)Lnet/createmod/ponder/foundation/ui/PonderUI;"},
            at = @At(value = "INVOKE", target = "Lnet/createmod/ponder/api/registration/SceneRegistryAccess;compile(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/List;"))
    private static List<PonderScene> createtiers$applyUpgrade(List<PonderScene> scenes,
                                                            @Local(argsOnly = true) ItemStack stack) {
        var tier = TierUpgradeItemData.getTier(stack);
        if (tier != null) {
            var preview = TierPonder.forTier(tier);
            for (var scene : scenes) preview.apply(scene.getWorld());
        }
        return scenes;
    }
}
