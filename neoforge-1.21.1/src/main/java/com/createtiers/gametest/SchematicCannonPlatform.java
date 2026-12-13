package com.createtiers.gametest;

import com.simibubi.create.content.schematics.SchematicItem;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.foundation.utility.CreatePaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loader-specific serialization only; all survival assertions are shared. */
final class SchematicCannonPlatform {
    record Deployed(ItemStack stack, Path file) {
        void cleanup() {
            try {
                Files.deleteIfExists(file);
                Files.deleteIfExists(file.getParent());
            } catch (IOException e) { throw new IllegalStateException("Cannot clean test schematic", e); }
        }
    }

    static Deployed blueprint(ServerLevel level, BlockPos source, Vec3i size, BlockPos anchor) {
        try {
            Files.createDirectories(CreatePaths.UPLOADED_SCHEMATICS_DIR);
            Path dir = Files.createTempDirectory(CreatePaths.UPLOADED_SCHEMATICS_DIR, "ct-gametest-");
            Path file = dir.resolve("payment.nbt");
            dir.toFile().deleteOnExit();
            file.toFile().deleteOnExit();
            StructureTemplate template = new StructureTemplate();
            template.fillFromWorld(level, source, size, false, null);
            NbtIo.writeCompressed(template.save(new CompoundTag()), file);
            ItemStack blueprint = SchematicItem.create(level, file.getFileName().toString(), dir.getFileName().toString());
            blueprint.set(com.simibubi.create.AllDataComponents.SCHEMATIC_DEPLOYED, true);
            blueprint.set(com.simibubi.create.AllDataComponents.SCHEMATIC_ANCHOR, anchor);
            return new Deployed(blueprint, file);
        } catch (IOException e) { throw new IllegalStateException("Cannot create deployed test schematic", e); }
    }

    static LaunchedItem roundTrip(LaunchedItem flight, ServerLevel level) {
        return LaunchedItem.fromNBT(flight.serializeNBT(level.registryAccess()), level.registryAccess(), level.holderLookup(Registries.BLOCK));
    }

    static String bookData(ItemStack book, ServerLevel level) {
        var content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        if (content == null) return "";
        return content.pages().stream().map(page -> net.minecraft.network.chat.Component.Serializer.toJson(
                page.raw(), level.registryAccess())).collect(java.util.stream.Collectors.joining("\n"));
    }
}
