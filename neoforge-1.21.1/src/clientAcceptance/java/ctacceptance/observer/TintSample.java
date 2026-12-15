package ctacceptance.observer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.io.IOException;
import java.nio.file.Path;

final class TintSample {
    // Render the real inventory models in separate 24-unit cells at 8 pixels per unit.
    static void verify(Minecraft mc, Path file, int shaftColor, int cogColor) {
        var target = new TextureTarget(576, 192, true, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        try {
            target.setClearColor(0.08f, 0.08f, 0.08f, 1);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, 72, 24, 0, 1000, 21000),
                    VertexSorting.ORTHOGRAPHIC_Z);
            stack.identity().translate(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            var graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            int x = 4;
            for (String family : new String[]{"shaft", "cogwheel", "large_cogwheel"}) {
                var id = ResourceLocation.parse("createtiers:" + family + "_acceptance");
                graphics.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(id)), x, 4);
                x += 24;
            }
            graphics.flush();
            try (var image = Screenshot.takeScreenshot(target)) {
                image.writeToFile(file);
                checkHighlights(image, 0, shaftColor);
                checkHighlights(image, 1, cogColor);
                checkHighlights(image, 2, cogColor);
            } catch (IOException error) {
                throw new IllegalStateException(error);
            }
        } finally {
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void checkHighlights(NativeImage image, int cell, int tint) {
        int width = image.getWidth() / 3;
        int matches = 0;
        // Allow GUI shading, but require a patch close to the configured RGB.
        // The gear's differently colored center shaft must not satisfy this check.
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = cell * width; x < (cell + 1) * width; x++) {
                int abgr = image.getPixelRGBA(x, y);
                if (Math.abs((abgr & 255) - (tint >> 16 & 255)) <= 16
                        && Math.abs((abgr >> 8 & 255) - (tint >> 8 & 255)) <= 24
                        && Math.abs((abgr >> 16 & 255) - (tint & 255)) <= 32) {
                    if (++matches >= 16) return;
                }
            }
        }
        throw new AssertionError("Missing tint highlights in item cell " + cell + " for " + Integer.toHexString(tint));
    }
}
