package ctacceptance.observer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class MachinePartChecks {
    private static final Set<String> READS = ConcurrentHashMap.newKeySet();
    private static final Set<String> REQUIRED = Set.of("input_gear", "output_gear", "jaw", "direction", "mechanical_mixer/blade", "mechanical_mixer/pole",
            "shared/cogwheel", "water_wheel/wheel", "large_water_wheel/wheel",
            "hose_pulley/partial/create/block/hose_pulley/hose_coil",
            "crushing_wheel/partial/create/block/crushing_wheel/block");
    private static long deadline;
    private static BlockPos mixer;

    public static void observe(ResourceLocation model) {
        String path = model.getPath();
        if (path.startsWith("block/transmission_generated/")) READS.add(path.substring(path.lastIndexOf('/') + 1));
        if (!path.startsWith("block/parts/") || !path.contains("/parts_test/")) return;
        READS.add(path.substring(path.indexOf("/parts_test/") + "/parts_test/".length()).replace("component/create/", ""));
    }

    public static void place(ServerLevel level, BlockPos origin) {
        try {
            var tier = Class.forName("com.createtiers.api.TierRegistry").getMethod("get", ResourceLocation.class)
                    .invoke(null, ResourceLocation.tryParse("createtiers:parts_test"));
            if (tier == null) throw new AssertionError("KubeJS part fixture did not register");
            var attach = Class.forName("com.createtiers.api.IAttachedTierBlockEntity")
                    .getMethod("setAttachedTier", Class.forName("com.createtiers.api.Tier"));
            int x = -4;
            for (String id : new String[]{"transmission_input_parts_test", "transmission_cartridge_test_reducer"}) {
                var state = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("createtiers:" + id)).defaultBlockState();
                level.setBlockAndUpdate(origin.above(3).east(x++), state.setValue(
                        net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            }
            int offset = -3;
            for (String name : new String[]{"mechanical_mixer", "water_wheel", "large_water_wheel",
                    "crushing_wheel", "hose_pulley"}) {
                var pos = offset < 6 ? origin.east(offset) : origin.above(3).east(offset - 7);
                if (offset == -3) mixer = pos;
                offset += 3;
                var state = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("create:" + name)).defaultBlockState();
                level.setBlockAndUpdate(pos, state);
                attach.invoke(level.getBlockEntity(pos), tier);
                level.sendBlockUpdated(pos, state, state, 3);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    public static boolean ready(Minecraft mc) {
        boolean flywheel = "flywheel".equals(System.getProperty("ct.acceptance.renderer"));
        if (dev.engine_room.flywheel.api.visualization.VisualizationManager.supportsVisualization(mc.level) != flywheel)
            throw new AssertionError("Unexpected visualization backend for part checks");
        mc.player.setYRot(0);
        mc.player.setXRot(-22);
        if (READS.containsAll(REQUIRED)) {
            verifyNativeScenes();
            verifyTransmission(mc);
            verifyExport(mc);
            BodyChecks.verify(mc, mixer);
            verifyItem(mc);
            return true;
        }
        if (deadline == 0) deadline = System.nanoTime() + 45_000_000_000L;
        if (System.nanoTime() > deadline) throw new AssertionError("Incomplete moving part reads: " + READS);
        return false;
    }

    public static void reset() {
        READS.clear();
        deadline = 0;
    }

    private static void verifyExport(Minecraft mc) {
        var directory = mc.gameDirectory.toPath().resolve("createtiers");
        try {
            var page = directory.resolve("part-finder.html");
            if (mc.player.connection.getCommands().findNode(java.util.List.of("createtiers", "visuals", "open")) == null)
                throw new AssertionError("Missing Part Finder open command");
            java.nio.file.Files.deleteIfExists(page);
            mc.player.connection.sendCommand("createtiers visuals export");
            String html = java.nio.file.Files.readString(page);
            String json = java.nio.file.Files.readString(directory.resolve("visual-roles.json"));
            if (!html.contains(json) || !json.contains("create:block/hose_pulley/hose_coil")
                    || !json.contains("parts_test") || html.contains("__CT_CATALOG__"))
                throw new AssertionError("Part Finder export missing current assets");
        } catch (java.io.IOException error) {
            throw new AssertionError("Client command did not export Part Finder", error);
        }
    }

    private static void verifyNativeScenes() {
        var registry = net.createmod.ponder.foundation.PonderIndex.getSceneAccess();
        for (String path : new String[]{"shaft", "cogwheel", "large_cogwheel", "gearbox", "vertical_gearbox",
                "clutch", "gearshift", "encased_chain_drive", "adjustable_chain_gearshift", "rotation_speed_controller",
                "andesite_encased_shaft", "brass_encased_shaft", "andesite_encased_cogwheel",
                "andesite_encased_large_cogwheel", "brass_encased_cogwheel", "brass_encased_large_cogwheel"}) {
            var key = ResourceLocation.tryParse("createtiers:" + path + "_parts_test");
            if (!BuiltInRegistries.ITEM.containsKey(key)) continue;
            var scenes = registry.compile(key);
            var base = ResourceLocation.tryParse("create:" + path);
            boolean lesson = Set.of("shaft", "cogwheel", "large_cogwheel", "gearbox", "vertical_gearbox").contains(path);
            if (registry.doScenesExistForId(base)) {
                var originals = registry.compile(base);
                if (scenes.size() != originals.size() + (lesson ? 1 : 0))
                    throw new AssertionError("Unexpected scene count for " + key);
                for (int i = 0; i < originals.size(); i++) {
                    var original = originals.get(i);
                    if (!original.getTitle().equals(scenes.get(i).getTitle()))
                        throw new AssertionError("Lost original title for " + key);
                    original.begin();
                    if (original.getWorld().getBlockMap().values().stream().anyMatch(state ->
                            BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("createtiers")))
                        throw new AssertionError("Tier leaked into " + base);
                }
            }
            if (scenes.isEmpty()) throw new AssertionError("Missing " + key);
            Set<String> blocks = new HashSet<>();
            for (var scene : scenes) {
                scene.begin();
                for (int tick = 0; tick < 2000 && !scene.isFinished(); tick++) {
                    scene.tick();
                    if (tick % 25 == 0) {
                        for (var state : scene.getWorld().getBlockMap().values()) {
                            var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                            if (id.getNamespace().equals("createtiers")) blocks.add(id.getPath());
                        }
                    }
                }
                if (!scene.isFinished()) throw new AssertionError("Unfinished " + key);
                scene.begin();
            }
            String expected = path.equals("vertical_gearbox") ? "gearbox" : path;
            if (!blocks.contains(expected + "_parts_test") || lesson && !blocks.containsAll(
                    Set.of("shaft_old_call", "transmission_cartridge_test_reducer")))
                throw new AssertionError("Missing tiered preview for " + path + " in " + blocks);
        }
        System.out.println("CT_NATIVE_PONDER_PASS");
    }

    private static void verifyAttachedScene(ItemStack stack) throws ReflectiveOperationException {
        var plain = net.createmod.ponder.foundation.ui.PonderUI.of(new ItemStack(stack.getItem()));
        plain.getActiveScene().begin();
        for (var be : plain.getActiveScene().getWorld().getBlockEntities())
            if (be.getBlockState().is(((net.minecraft.world.item.BlockItem) stack.getItem()).getBlock())
                    && be.getClass().getMethod("getAttachedTierId").invoke(be) != null)
                throw new AssertionError("Tier leaked into base mixer");
        var ui = net.createmod.ponder.foundation.ui.PonderUI.of(stack);
        var scene = ui.getActiveScene();
        for (int replay = 0; replay < 2; replay++) {
            scene.begin();
            boolean found = false;
            for (int tick = 0; tick < 1500 && !scene.isFinished(); tick++) {
                scene.tick();
                if (tick % 20 != 0) continue;
                for (var be : scene.getWorld().getBlockEntities()) {
                    if (!be.getBlockState().is(((net.minecraft.world.item.BlockItem) stack.getItem()).getBlock())) continue;
                    var tier = be.getClass().getMethod("getAttachedTierId").invoke(be);
                    if ("createtiers:parts_test".equals(String.valueOf(tier))) found = true;
                }
            }
            if (!found) throw new AssertionError("Missing attached mixer preview " + scene.getTitle());
        }
    }

    private static void verifyTransmission(Minecraft mc) {
        var scenes = net.createmod.ponder.foundation.PonderIndex.getSceneAccess();
        for (String id : new String[]{"transmission_input_parts_test", "transmission_cartridge_test_reducer"}) {
            var key = ResourceLocation.tryParse("createtiers:" + id);
            var textures = sprites(mc, new ItemStack(BuiltInRegistries.ITEM.get(key)));
            if (textures.size() < 3 || textures.contains("minecraft:missingno"))
                throw new AssertionError("Missing assembly sprites " + textures);
            var entries = scenes.compile(key);
            boolean clutch = id.startsWith("transmission_input");
            if (clutch && !textures.contains("minecraft:block/emerald_block"))
                throw new AssertionError("Missing sleeve band customization " + textures);
            var explicit = entries.stream().filter(s -> s.getTitle().contains("test latch")
                    || s.getTitle().contains("test reducer")).toList();
            if (explicit.size() != (clutch ? 2 : 1)) throw new AssertionError("Missing Ponder scene " + key);
            for (var scene : explicit) checkScene(scene, key);
        }
        int automatic = 0;
        for (var id : BuiltInRegistries.ITEM.keySet()) {
            if (!id.getNamespace().equals("createtiers") || !id.getPath().startsWith("transmission_cartridge_auto_"))
                continue;
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
            if (sprites(mc, stack).contains("minecraft:missingno") || !stack.getHoverName().getString().contains("↔"))
                throw new AssertionError("Missing automatic cartridge appearance " + id);
            var entries = scenes.compile(id);
            if (entries.size() != 1) throw new AssertionError("Automatic cartridge scenes " + id);
            automatic++;
        }
        if (automatic == 0) throw new AssertionError("No automatic cartridges");
        var mounted = BuiltInRegistries.ITEM.keySet().stream()
                .filter(id -> id.getNamespace().equals("createtiers") && id.getPath().startsWith("transmission_input_"))
                .flatMap(id -> scenes.compile(id).stream())
                .filter(s -> s.getId().getPath().startsWith("transmission_reverse_mount_")).findFirst().orElseThrow();
        mounted.begin();
        for (int tick = 0; tick < 1000 && !mounted.isFinished(); tick++) mounted.tick();
        var state = mounted.getWorld().getBlockState(new BlockPos(1, 1, 2));
        var property = state.getBlock().getStateDefinition().getProperty("swapped");
        if (property == null || !Boolean.TRUE.equals(state.getValue(property)))
            throw new AssertionError("Missing flipped mount in Ponder " + state);
        System.out.println("CT_TRANSMISSION_PONDER_PASS automatic=" + automatic);
    }

    private static void checkScene(net.createmod.ponder.foundation.PonderScene scene, ResourceLocation key) {
        boolean latch = scene.getTitle().contains("test latch");
        scene.begin();
        Set<String> seen = new HashSet<>();
        for (int tick = 0; tick < 1000 && !scene.isFinished(); tick++) {
            scene.tick();
            if (tick % 10 != 0) continue;
            var cartridge = scene.getWorld().getBlockEntity(new BlockPos(1, 1, 2));
            if (cartridge == null) continue;
            try {
                String status = cartridge.getClass().getMethod("status").invoke(cartridge).toString();
                float speed = (float) cartridge.getClass().getMethod("getSpeed").invoke(cartridge);
                seen.add(status + "/" + speed);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
        }
        if (!seen.containsAll(Set.of(latch ? "RUNNING/64.0" : "RUNNING/32.0",
                "DISCONNECTED/0.0", latch ? "TRIPPED/0.0" : "OVERLOADED/0.0")))
            throw new AssertionError("Ponder states " + seen);
        if (!scene.isFinished() || !scene.getTitle().contains("Mechanical Transmission")
                || scene.getWorld().getBlockEntity(new BlockPos(1, 1, 2)) == null)
            throw new AssertionError("Incomplete Ponder scene " + key + " " + scene.getTitle()
                    + " time=" + scene.getCurrentTime() + "/" + scene.getTotalTime() + " finished=" + scene.isFinished()
                    + " block=" + scene.getWorld().getBlockState(new BlockPos(1, 1, 2)));
    }

    private static void verifyItem(Minecraft mc) {
        try {
            for (String key : new String[]{"create:crushing_wheel", "create:hose_pulley"}) {
                var special = (ItemStack) Class.forName("com.createtiers.integration.kubejs.CreateTiersBinding")
                        .getMethod("tieredItem", String.class, String.class).invoke(null, key, "parts_test");
                String expected = key.equals("create:crushing_wheel")
                        ? "ff7733/create/block/crushing_wheel_plates" : "44ccff/create/block/hose_pulley_coil";
                if (!sprites(mc, special).contains("createtiers:block/parts/" + expected))
                    throw new AssertionError("Missing custom inventory material for " + key);
            }
            var stack = (ItemStack) Class.forName("com.createtiers.integration.kubejs.CreateTiersBinding")
                    .getMethod("tieredItem", String.class, String.class)
                    .invoke(null, "create:mechanical_mixer", "parts_test");
            verifyAttachedScene(stack);
            var gear = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.tryParse("createtiers:cogwheel_parts_test")));
            var gearSprites = sprites(mc, gear);
            if (!gearSprites.containsAll(Set.of("minecraft:block/iron_block", "minecraft:block/gold_block")))
                throw new AssertionError("Unexpected cogwheel inventory sprites " + gearSprites);
            var box = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.tryParse("createtiers:gearbox_parts_test")));
            var boxSprites = sprites(mc, box);
            if (!boxSprites.contains("minecraft:block/iron_block"))
                throw new AssertionError("Gearbox did not inherit shaft finish " + boxSprites);
            var plain = new ItemStack(stack.getItem());
            if (sprites(mc, plain).contains("minecraft:block/lapis_block"))
                throw new AssertionError("Tier casing leaked into the plain mixer");
            var sprites = sprites(mc, stack);
            if (!sprites.containsAll(Set.of("minecraft:block/gold_block", "minecraft:block/diamond_block",
                    "create:block/mixer_head", "create:block/mixer_base_side", "minecraft:block/lapis_block",
                    "createtiers:block/parts/ff6600/create/block/mixer_head")))
                throw new AssertionError("Unexpected mixer inventory sprites " + sprites);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static Set<String> sprites(Minecraft mc, ItemStack stack) {
        var model = mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0);
        Set<String> sprites = new HashSet<>();
        for (var pass : model.getRenderPasses(stack, false)) {
            for (Direction side : new Direction[]{null, Direction.UP, Direction.DOWN, Direction.NORTH,
                    Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                pass.getQuads(null, side, RandomSource.create(71)).forEach(quad ->
                        sprites.add(quad.getSprite().contents().name().toString()));
            }
        }
        return sprites;
    }
}
