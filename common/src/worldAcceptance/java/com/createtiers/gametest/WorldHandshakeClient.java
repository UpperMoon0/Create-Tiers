package com.createtiers.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.Screen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/** Development-only real dedicated-server connection/reconnection observer. */
public final class WorldHandshakeClient {
    public interface Connection {
        void join(Minecraft minecraft, String address);
        void disconnect(Minecraft minecraft);
    }

    private final Connection connection;
    private final Path run;
    private final Properties control = new Properties();
    private final boolean mismatch, prepare;
    private int ticks, stage, since, joinedTicks;
    private boolean done;

    public WorldHandshakeClient(Connection connection) throws IOException {
        this.connection = connection;
        run = Path.of(System.getProperty("ct.worldAcceptanceDir")).toRealPath();
        try (var in = Files.newInputStream(run.resolve("control.properties"))) { control.load(in); }
        if (!Files.readString(run.resolve(".ct-acceptance")).strip().equals(control.getProperty("nonce")))
            throw new IllegalStateException("Client acceptance nonce mismatch");
        String phase = control.getProperty("phase");
        prepare = "prepare-client-runtime".equals(phase);
        if (!prepare && !"handshake-match".equals(phase) && !"handshake-mismatch".equals(phase))
            throw new IllegalStateException("Not a dedicated client fixture");
        mismatch = phase.endsWith("mismatch");
        if (prepare) {
            String export = System.getProperty("ct.worldAcceptanceLaunchFile");
            if (export == null || !Path.of(export).getFileName().toString().equals(".prepared-client-runtime.json"))
                throw new IllegalStateException("Missing disposable client launch export");
            PreparedWorldLaunch.capture(run);
        } else if (!control.getProperty("address").matches("127\\.0\\.0\\.1:[0-9]{1,5}"))
            throw new IllegalStateException("Acceptance clients only connect to their local test server");
    }

    private void finish(Minecraft mc, String status, String detail) {
        if (done) return;
        done = true;
        Properties receipt = new Properties();
        receipt.setProperty("nonce", control.getProperty("nonce"));
        receipt.setProperty("phase", control.getProperty("phase"));
        receipt.setProperty("status", status);
        receipt.setProperty("detail", detail);
        try {
            Path temporary = run.resolve("result.tmp");
            try (var out = Files.newOutputStream(temporary)) { receipt.store(out, "Dedicated client acceptance"); }
            Files.move(temporary, run.resolve("result.properties"),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write client acceptance receipt", e);
        }
        System.out.println("CT_WORLD_CLIENT_RESULT:" + status + ":" + detail);
        mc.stop();
    }

    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (done) return;
        ticks++;
        if (ticks > 4800) { finish(mc, "fail", "client timeout"); return; }
        if (prepare) {
            if (mc.screen instanceof TitleScreen) finish(mc, "pass", "captured actual client launcher");
            return;
        }
        if ((stage == 0 || stage == 2) && mc.screen instanceof TitleScreen && ticks - since > 40) {
            connection.join(mc, control.getProperty("address"));
            stage++;
            joinedTicks = 0;
            return;
        }
        if (stage != 1 && stage != 3) return;
        if (mc.player != null && mc.level != null) {
            if (mismatch) { finish(mc, "fail", "mismatched client joined world"); return; }
            if (++joinedTicks < 40) return;
            // Clearing a client level alone leaves the channel alive. Rejoining
            // would kick the old session as a duplicate login, hiding a broken
            // disconnect or leaving the server with no empty tick between joins.
            mc.level.disconnect();
            connection.disconnect(mc);
            if (stage == 3) { finish(mc, "pass", "two actual joins"); return; }
            stage = 2;
            since = ticks;
            return;
        }
        Screen screen = mc.screen;
        if (screen != null && (screen.getClass().getSimpleName().contains("Disconnected")
                || screen.getClass().getSimpleName().contains("Mismatch"))) {
            String detail = screen.getTitle().getString() + " " + screen.getNarrationMessage().getString();
            finish(mc, mismatch ? "rejected" : "fail", detail);
        }
    }
}
