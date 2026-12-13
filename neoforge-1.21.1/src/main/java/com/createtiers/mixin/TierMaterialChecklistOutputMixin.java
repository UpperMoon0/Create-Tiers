package com.createtiers.mixin;

import com.createtiers.api.TierMaterialChecklistAccess;
import com.createtiers.foundation.utility.TierMaterialChecklist;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.equipment.clipboard.ClipboardContent;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides.ClipboardType;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = MaterialChecklist.class, remap = false)
public abstract class TierMaterialChecklistOutputMixin {
    @Shadow public boolean blocksNotLoaded;

    @Inject(method = "createWrittenBook", at = @At("HEAD"), cancellable = true)
    private void createtiers$writeTierBook(CallbackInfoReturnable<ItemStack> cir) {
        TierMaterialChecklist materials = ((TierMaterialChecklistAccess) this).createtiers$materials();
        if (!materials.hasTierRequirements()) return;
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        List<Filterable<Component>> pages = materials.bookPages(blocksNotLoaded).stream()
                .map(page -> Filterable.<Component>passThrough(page)).toList();
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough(ChatFormatting.BLUE + "Material Checklist"), "Schematicannon", 0, pages, true));
        book.set(DataComponents.CUSTOM_NAME, CreateLang.translateDirect("materialChecklist")
                .setStyle(Style.EMPTY.withColor(ChatFormatting.BLUE).withItalic(false)));
        cir.setReturnValue(book);
    }

    @Inject(method = "createWrittenClipboard", at = @At("HEAD"), cancellable = true)
    private void createtiers$writeTierClipboard(CallbackInfoReturnable<ItemStack> cir) {
        TierMaterialChecklist materials = ((TierMaterialChecklistAccess) this).createtiers$materials();
        if (!materials.hasTierRequirements()) return;
        ItemStack clipboard = AllBlocks.CLIPBOARD.asStack();
        clipboard.set(AllDataComponents.CLIPBOARD_CONTENT,
                new ClipboardContent(ClipboardType.WRITTEN, materials.clipboardPages(blocksNotLoaded), true));
        clipboard.set(DataComponents.CUSTOM_NAME,
                CreateLang.translateDirect("materialChecklist").setStyle(Style.EMPTY.withItalic(false)));
        cir.setReturnValue(clipboard);
    }
}
