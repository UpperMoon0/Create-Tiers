package com.createtiers.mixin;

import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.world.item.ItemStack;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.createtiers.foundation.utility.TierSchematicPayment;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Count extractable stock, rather than the visible but potentially locked contents of a slot. */
@Mixin(value = SchematicannonBlockEntity.class, remap = false)
public abstract class TierMaterialChecklistInventoryMixin {
    @Shadow public boolean hasCreativeCrate;
    @Shadow public LinkedHashSet<LazyOptional<IItemHandler>> attachedInventories;

    @Shadow public ItemStack missingItem;
    @Shadow public SchematicannonBlockEntity.State state;
    @Shadow public String statusMsg;
    @Shadow public boolean sendUpdate;
    @Unique private final TierSchematicPayment createtiers$payment = new TierSchematicPayment();

    @Inject(method = "tickPrinter", at = @At("HEAD"))
    private void createtiers$beginPayment(CallbackInfo ci) {
        createtiers$payment.begin();
    }

    // The original ItemHelper aggregates only mutually stackable variants
    // and may ask every adjacent inventory for the full amount. Reserve exact
    // extractable counts across all aliases and slots instead.
    @Inject(method = "grabItemsFromAttachedInventories", at = @At("HEAD"), cancellable = true)
    private void createtiers$extractExactMaterials(ItemRequirement.StackRequirement required, boolean simulate,
            CallbackInfoReturnable<Boolean> cir) {
        if (hasCreativeCrate) return;
        if (!simulate && createtiers$payment.failed()) {
            cir.setReturnValue(false);
            return;
        }
        if (required.usage != ItemRequirement.ItemUseType.CONSUME) return;
        if (!simulate) {
            cir.setReturnValue(createtiers$payment.consume(required, (SchematicannonBlockEntity) (Object) this));
            return;
        }
        attachedInventories.removeIf(cap -> !cap.isPresent());
        List<IItemHandler> handlers = new ArrayList<>();
        for (var cap : attachedInventories) {
            IItemHandler handler = cap.orElse(null);
            if (handler != null && handlers.stream().noneMatch(h -> h == handler)) handlers.add(handler);
        }
        cir.setReturnValue(createtiers$payment.reserve(required, handlers));
    }

    @Inject(method = "tickPrinter", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/schematics/SchematicPrinter;handleCurrentTarget(Lcom/simibubi/create/content/schematics/SchematicPrinter$BlockTargetHandler;Lcom/simibubi/create/content/schematics/SchematicPrinter$EntityTargetHandler;)V"),
            cancellable = true)
    private void createtiers$preventUnpaidShot(CallbackInfo ci) {
        if (!createtiers$payment.failed()) return;
        missingItem = createtiers$payment.missing();
        state = SchematicannonBlockEntity.State.PAUSED;
        statusMsg = "missingBlock";
        sendUpdate = true;
        ci.cancel();
    }

    @Redirect(method = "updateChecklist", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/items/IItemHandler;getStackInSlot(I)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack createtiers$countExtractable(IItemHandler handler, int slot) {
        ItemStack visible = handler.getStackInSlot(slot);
        return visible.isEmpty() ? visible : handler.extractItem(slot, visible.getCount(), true);
    }
}
