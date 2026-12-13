package com.createtiers.mixin;

import com.createtiers.api.TierMaterialChecklistAccess;
import com.createtiers.foundation.utility.TierMaterialChecklist;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides.ClipboardType;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MaterialChecklist.class, remap = false)
public abstract class TierMaterialChecklistOutputMixin {
    @Shadow public boolean blocksNotLoaded;

    @Inject(method = "createWrittenBook", at = @At("HEAD"), cancellable = true)
    private void createtiers$writeTierBook(CallbackInfoReturnable<ItemStack> cir) {
        TierMaterialChecklist materials = ((TierMaterialChecklistAccess) this).createtiers$materials();
        if (!materials.hasTierRequirements()) return;
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        CompoundTag tag = book.getOrCreateTag();
        ListTag pages = new ListTag();
        for (Component page : materials.bookPages(blocksNotLoaded))
            pages.add(StringTag.valueOf(Component.Serializer.toJson(page)));
        tag.put("pages", pages);
        tag.putBoolean("readonly", true);
        tag.putString("author", "Schematicannon");
        tag.putString("title", ChatFormatting.BLUE + "Material Checklist");
        book.setHoverName(CreateLang.translateDirect("materialChecklist")
                .setStyle(Style.EMPTY.withColor(ChatFormatting.BLUE).withItalic(false)));
        cir.setReturnValue(book);
    }

    @Inject(method = "createWrittenClipboard", at = @At("HEAD"), cancellable = true)
    private void createtiers$writeTierClipboard(CallbackInfoReturnable<ItemStack> cir) {
        TierMaterialChecklist materials = ((TierMaterialChecklistAccess) this).createtiers$materials();
        if (!materials.hasTierRequirements()) return;
        ItemStack clipboard = AllBlocks.CLIPBOARD.asStack();
        ClipboardEntry.saveAll(materials.clipboardPages(blocksNotLoaded), clipboard);
        ClipboardOverrides.switchTo(ClipboardType.WRITTEN, clipboard);
        clipboard.setHoverName(CreateLang.translateDirect("materialChecklist").setStyle(Style.EMPTY.withItalic(false)));
        clipboard.getOrCreateTag().putBoolean("Readonly", true);
        cir.setReturnValue(clipboard);
    }
}
