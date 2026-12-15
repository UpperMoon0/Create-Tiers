package ctacceptance.observer;

import ctacceptance.observer.mixin.ItemRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.gui.LoadingErrorScreen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Independent observer of actual displayed frames; never depends on fixture events. */
public final class ClientObservation {
    private static final ctacceptance.observer.RpmInteractionChecks RPM = new ctacceptance.observer.RpmInteractionChecks();
    private static final RendererChecks RENDERER = new RendererChecks();
    private static final String SENTINEL = "CT_SENTINEL_CONSTRUCTOR_FAILURE";
    private static final String[] FAMILIES = {
            "shaft", "cogwheel", "large_cogwheel",
            "andesite_encased_shaft", "brass_encased_shaft",
            "andesite_encased_cogwheel", "brass_encased_cogwheel",
            "andesite_encased_large_cogwheel", "brass_encased_large_cogwheel"
    };
    private static final int SHAFT_COLOR = 0x66CCFF;
    private static final int COG_COLOR = 0x44AAEE;
    private static final String MODE = System.getProperty("ct.acceptance.mode", "");
    private static final String EVIDENCE = System.getProperty("ct.acceptance.resultDir", "");
    private static String errorRow;
    private static boolean finished;
    private static boolean requestedWorld;
    private static CompletableFuture<Void> placement;
    private static CompletableFuture<Void> reload;
    private static List<Sample> samples;
    private static int reloads;

    private ClientObservation() {}

    public static void observeErrorRow(String message) {
        if (message.contains(SENTINEL)
                && (message.contains("CT Acceptance Fixture") || message.contains("ct_acceptance_fixture"))) {
            errorRow = message;
        }
    }

    public static void afterFrame(Minecraft mc) {
        if (EVIDENCE.isEmpty()) return;
        if (finished) {
            if (Files.exists(Path.of(EVIDENCE, "stop-request"))) mc.stop();
            return;
        }

        // The row hook only runs after drawing text. The frame hook runs after
        // the window was updated, and confirms the real NeoForge error screen.
        if (MODE.equals("failure")) {
            if (errorRow != null && mc.screen instanceof LoadingErrorScreen && mc.getOverlay() == null) {
                HardwareFrame.capture(mc, Path.of(EVIDENCE));
                publish("rendered-error.txt", errorRow);
                finished = true;
            }
            return;
        }
        if (!MODE.equals("healthy") || mc.getOverlay() != null) return;

        try {
            healthyFrame(mc);
        } catch (RuntimeException | AssertionError failure) {
            publish("observer-failure.txt", failure.toString());
            throw failure;
        }
    }

    private static void healthyFrame(Minecraft mc) {
        if (!requestedWorld && mc.screen instanceof TitleScreen) {
            requestedWorld = true;
            // Keep Jade tooltips from requesting retired glyphs during forced atlas reloads.
            if (!System.getProperty("ct.acceptance.renderer", "").isEmpty()) mc.options.hideGui = true;
            // A fresh disposable world, not a pre-existing user installation.
            mc.createWorldOpenFlows().createFreshLevel("ct-acceptance",
                    new LevelSettings("CT Acceptance", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(42L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    mc.screen);
            return;
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        if (samples == null) {
            prepareSamples(mc);
            return;
        }
        if (!placement.isDone()) return;
        placement.join();
        if (!RPM.advance(mc)) return;
        if (reloads == 0 && reload == null)
            publish("signed-rpm.txt", "motor and controller, stock and upgraded, 16 signed server confirmations");
        for (Sample sample : samples) {
            if (!mc.level.getBlockState(sample.pos()).is(sample.block())) return;
        }
        if (reload != null) {
            if (!reload.isDone()) return;
            reload.join();
            reload = null;
            reloads++;
        }
        if (!System.getProperty("ct.acceptance.renderer", "").isEmpty() && !MachinePartChecks.ready(mc)) return;
        // Validate the actual baked block and inventory models and both tint
        // handlers on initial join and after each completed real resource reload.
        validateModels(mc);
        validateAddonItemColors(mc);
        if (VisualCustomizationChecks.verify(mc, "acceptance"))
            publish("custom-visuals-after-reload-" + reloads + ".txt", "independent baked shaft/item sprites, partial override, neutral tint and unchanged control");
        RENDERER.verify(mc.level);
        if (!System.getProperty("ct.acceptance.renderer", "").isEmpty())
            TintSample.verify(mc, Path.of(EVIDENCE, "tints-" + reloads + ".png"), SHAFT_COLOR, COG_COLOR);
        PartialOrientationChecks.verify();
        publish("partial-orientation-after-reload-" + reloads + ".txt",
                "actual upstream helper: source Y aligns to positive X/Y/Z; center 0.5/0.5/0.5 preserved");
        publish("models-after-reload-" + reloads + ".txt",
                "world joined; " + samples.size() + " placed block families and item models/tints valid");
        if (reloads == 2) {
            HardwareFrame.capture(mc, Path.of(EVIDENCE));
            publish("healthy-rendered.txt", "world joined; two resource reloads; placed and item models/tints valid");
            finished = true;
        } else {
            // Same asynchronous resource reload used by F3+T; no test-only model
            // generation shortcut. The next rendered frame is checked after it completes.
            MachinePartChecks.reset();
            reload = mc.reloadResourcePacks();
        }
    }

    private static void prepareSamples(Minecraft mc) {
        List<Sample> next = new ArrayList<>();
        BlockPos origin = mc.player.blockPosition().above(2).south(3);
        for (int i = 0; i < FAMILIES.length; i++) {
            String family = FAMILIES[i];
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("createtiers", family + "_acceptance");
            if (!BuiltInRegistries.BLOCK.containsKey(id) || !BuiltInRegistries.ITEM.containsKey(id)) {
                throw new AssertionError("Unregistered test block/item " + id);
            }
            next.add(new Sample(origin.east(i * 2), BuiltInRegistries.BLOCK.get(id),
                    family.contains("cogwheel")));
        }
        samples = List.copyOf(next);
        var server = mc.getSingleplayerServer();
        var playerId = mc.player.getUUID();
        placement = new CompletableFuture<>();
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(playerId);
                if (player == null) throw new IllegalStateException("Integrated player is not available");
                for (Sample sample : samples) {
                    if (!player.serverLevel().setBlock(sample.pos(), sample.block().defaultBlockState(), 3)) {
                        throw new IllegalStateException("Could not place " + sample.block());
                    }
                }
                RENDERER.place(player.serverLevel(), origin.south(4));
                placement.complete(null);
            } catch (RuntimeException failure) {
                placement.completeExceptionally(failure);
            }
        });
    }

    private static void validateModels(Minecraft mc) {
        BakedModel missing = mc.getModelManager().getMissingModel();
        var itemColors = ((ItemRendererAccessor) mc.getItemRenderer()).ctAcceptance$getItemColors();
        for (Sample sample : samples) {
            var state = mc.level.getBlockState(sample.pos());
            var stack = new ItemStack(sample.block());
            if (mc.getBlockRenderer().getBlockModel(state) == missing
                    || mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0) == missing) {
                throw new AssertionError("Missing baked block/item model: " + sample.block());
            }
            requireColor(mc.getBlockColors().getColor(state, mc.level, sample.pos(), 0), SHAFT_COLOR, sample);
            requireColor(itemColors.getColor(stack, 0), SHAFT_COLOR, sample);
            if (sample.cog()) {
                requireColor(mc.getBlockColors().getColor(state, mc.level, sample.pos(), 1), COG_COLOR, sample);
                requireColor(itemColors.getColor(stack, 1), COG_COLOR, sample);
            }
        }
    }

    private static void validateAddonItemColors(Minecraft mc) {
        try {
            Class<?> tierType = Class.forName("com.createtiers.api.Tier");
            Object tier = Class.forName("com.createtiers.api.TierRegistry")
                    .getMethod("get", ResourceLocation.class)
                    .invoke(null, ResourceLocation.fromNamespaceAndPath("createtiers", "acceptance"));
            var upgradedCopy = Class.forName("com.createtiers.foundation.item.TierUpgradeItemData")
                    .getMethod("upgradedCopy", ItemStack.class, tierType);
            Class<?> tintPolicy = Class.forName("com.createtiers.client.TierUpgradeItemTintPolicy");
            int shaftChannel = tintPolicy.getField("SHAFT_TINT").getInt(null);
            int cogChannel = tintPolicy.getField("COGWHEEL_TINT").getInt(null);
            int[] expectedAddonColors = {0xA13457, 0xB24668, 0xC35779};
            var colors = ((ItemRendererAccessor) mc.getItemRenderer()).ctAcceptance$getItemColors();
            for (String item : new String[] {"shaft", "cogwheel"}) {
                ItemStack plain = new ItemStack(BuiltInRegistries.ITEM.get(
                        ResourceLocation.fromNamespaceAndPath("create", item)));
                ItemStack upgraded = (ItemStack) upgradedCopy.invoke(null, plain, tier);
                for (ItemStack stack : new ItemStack[] {plain, upgraded}) {
                    for (int channel = 0; channel < expectedAddonColors.length; channel++) {
                        if ((colors.getColor(stack, channel) & 0xFFFFFF) != expectedAddonColors[channel]) {
                            throw new AssertionError("Addon provider was replaced for " + item + " channel " + channel);
                        }
                    }
                }
                if (colors.getColor(plain, shaftChannel) != -1 || colors.getColor(plain, cogChannel) != -1
                        || (colors.getColor(upgraded, shaftChannel) & 0xFFFFFF) != SHAFT_COLOR
                        || (colors.getColor(upgraded, cogChannel) & 0xFFFFFF) != COG_COLOR) {
                    throw new AssertionError("Attached tier reserved channels did not compose for " + item);
                }
            }
            Class<?> wrappedModel = Class.forName("com.createtiers.client.TierUpgradeTintedItemModel");
            for (String item : new String[] {"gearbox", "vertical_gearbox"}) {
                ItemStack plain = new ItemStack(BuiltInRegistries.ITEM.get(
                        ResourceLocation.fromNamespaceAndPath("create", item)));
                ItemStack upgraded = (ItemStack) upgradedCopy.invoke(null, plain, tier);
                if (!wrappedModel.isInstance(mc.getItemRenderer().getModel(upgraded, mc.level, mc.player, 0))
                        || (colors.getColor(upgraded, shaftChannel) & 0xFFFFFF) != SHAFT_COLOR) {
                    throw new AssertionError("Vertical-only registration did not wrap gearbox alias " + item);
                }
            }
            publish("addon-colors-after-reload-" + reloads + ".txt",
                    "HIGHEST/LOWEST addon providers preserved; channels 0/1/2; plain and upgraded stacks; tier channels valid; vertical-only gearbox registration wraps both inventory aliases");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Attached-tier runtime color check failed", failure);
        }
    }

    private static void requireColor(int actual, int expected, Sample sample) {
        if ((actual & 0xFFFFFF) != expected) {
            throw new AssertionError("Unexpected tint " + Integer.toHexString(actual) + " for " + sample.block());
        }
    }

    private static void publish(String name, String contents) {
        try {
            Path destination = Path.of(EVIDENCE, name);
            Path temporary = destination.resolveSibling(name + ".tmp");
            Files.writeString(temporary, contents);
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write observer evidence", e);
        }
    }

    private record Sample(BlockPos pos, Block block, boolean cog) {}
}
