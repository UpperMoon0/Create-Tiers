package ctacceptance.observer;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.lwjgl.opengl.GL11;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

/**
 * Capture the actual Minecraft render target on the render thread. The
 * interactive CI agent lives on its own private desktop; do not capture the
 * user's desktop, rely on X11, or accept a separate synthetic OpenGL window.
 */
public final class HardwareFrame {
    private HardwareFrame() {}

    public static void capture(Minecraft minecraft, Path evidence) {
        if (!Boolean.getBoolean("ct.acceptance.hardware")) return;
        String nonce = System.getProperty("ct.acceptance.graphicsNonce", "");
        if (!nonce.matches("[0-9a-f]{32}"))
            throw new IllegalStateException("Missing exact graphical case nonce");
        Path png = evidence.getParent().resolve("screen.png");
        Path temporary = evidence.getParent().resolve("screen.tmp.png");
        Path metadata = evidence.resolve("hardware-frame.json");
        Path pending = evidence.resolve("hardware-frame.tmp");
        try (var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            String vendor = GL11.glGetString(GL11.GL_VENDOR);
            String renderer = GL11.glGetString(GL11.GL_RENDERER);
            String version = GL11.glGetString(GL11.GL_VERSION);
            if (vendor == null || renderer == null || version == null)
                throw new IllegalStateException("Missing actual client OpenGL context");
            image.writeToFile(temporary);
            Files.move(temporary, png, StandardCopyOption.ATOMIC_MOVE);
            String digest = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(png)));
            Files.writeString(pending, new Gson().toJson(Map.of(
                    "nonce", nonce, "pid", ProcessHandle.current().pid(),
                    "vendor", vendor, "renderer", renderer, "version", version,
                    "width", image.getWidth(), "height", image.getHeight(), "sha256", digest)));
            Files.move(pending, metadata, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Actual hardware frame capture failed", failure);
        }
    }
}
