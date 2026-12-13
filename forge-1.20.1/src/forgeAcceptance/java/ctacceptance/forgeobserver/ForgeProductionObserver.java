package ctacceptance.forgeobserver;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Isolated production client probe. It never ships in the Create Tiers artifact. */
@Mod(ForgeProductionObserver.MOD_ID)
@Mod.EventBusSubscriber(modid = ForgeProductionObserver.MOD_ID, value = Dist.CLIENT)
public final class ForgeProductionObserver {
    public static final String MOD_ID = "ct_forge_production_observer";
    private static final ResourceLocation TIER_ID = new ResourceLocation("createtiers", "production_acceptance");
    private static final ResourceLocation SHAFT_ID = new ResourceLocation("create", "shaft");
    private static final String TIER_KEY = "CreateTiersTier";
    private static final String HEAD = System.getProperty("ct.forgeAcceptance.head", "");
    private static final String EVIDENCE = System.getProperty("ct.forgeAcceptance.resultDir", "");
    private static final List<String> ASSERTIONS = List.of(
            "integrated-world-joined", "survival-player", "upgraded-item-placed",
            "simple-production-drop", "survival-tool-break", "single-preserved-drop", "dropped-item-replaced");
    private static Object seededTier;
    private static boolean requestedWorld;
    private static boolean finished;
    private static CompletableFuture<Map<String, Object>> checks;

    public ForgeProductionObserver() {
        if (!HEAD.matches("[0-9a-f]{40}") || EVIDENCE.isEmpty()) {
            throw new IllegalStateException("Forge production observer requires explicit isolated acceptance inputs");
        }
        try {
            Class<?> tier = Class.forName("com.createtiers.api.Tier");
            seededTier = tier.getConstructor(String.class, int.class, int.class,
                    int.class, int.class, String.class)
                    .newInstance("production_acceptance", 128, 512, 0x66CCFF, 0x44AAEE, "Production Acceptance");
            Class.forName("com.createtiers.api.TierRegistry")
                    .getMethod("register", ResourceLocation.class, tier).invoke(null, TIER_ID, seededTier);
            Class.forName("com.createtiers.api.TierUpgradeRegistry")
                    .getMethod("register", ResourceLocation.class, ResourceLocation.class, boolean.class)
                    .invoke(null, SHAFT_ID, TIER_ID, false);
            System.out.println("CT_FORGE_PRODUCTION_TIER_SEEDED");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("CT_FORGE_PRODUCTION_SETUP_FAILED", failure);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || EVIDENCE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (finished) {
            if (Files.exists(Path.of(EVIDENCE, "stop-request"))) mc.stop();
            return;
        }
        if (mc.getOverlay() != null) return;
        try {
            if (!requestedWorld && mc.screen instanceof TitleScreen) {
                requestedWorld = true;
                mc.createWorldOpenFlows().createFreshLevel("ct-forge-production",
                        new LevelSettings("CT Forge Production Acceptance", GameType.SURVIVAL,
                                false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42L, false, false),
                        registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                return;
            }
            if (checks != null || mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
            var server = mc.getSingleplayerServer();
            var playerId = mc.player.getUUID();
            checks = new CompletableFuture<>();
            server.execute(() -> {
                try {
                    ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                    require(player != null, "Integrated server did not contain the joined player");
                    checks.complete(checkSurvivalDrops(player));
                } catch (Throwable failure) {
                    checks.completeExceptionally(failure);
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            fail(failure);
        }
    }

    @SubscribeEvent
    public static void afterWorldHud(RenderGuiEvent.Post event) {
        if (finished || checks == null || !checks.isDone()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null) return;
        try {
            Map<String, Object> result = checks.join();
            publish("survival-drop.json", new Gson().toJson(result));
            System.out.println("CT_FORGE_PRODUCTION_SURVIVAL_PASS");
            finished = true;
        } catch (RuntimeException | AssertionError failure) {
            fail(failure);
        }
    }

    private static Map<String, Object> checkSurvivalDrops(ServerPlayer player) throws ReflectiveOperationException {
        require(player.gameMode.isSurvival(), "Joined player is not in survival mode");
        var level = player.serverLevel();
        Block shaft = BuiltInRegistries.BLOCK.get(SHAFT_ID);
        require(SHAFT_ID.equals(BuiltInRegistries.BLOCK.getKey(shaft)), "Create shaft is not registered");
        BlockPos position = player.blockPosition().above(2).south(3);
        ItemStack upgraded = new ItemStack(shaft);
        Class<?> tierClass = Class.forName("com.createtiers.api.Tier");
        Class.forName("com.createtiers.foundation.item.TierUpgradeItemData")
                .getMethod("setTier", ItemStack.class, tierClass).invoke(null, upgraded, seededTier);
        assertTier(upgraded);
        placeWithPlayer(player, position, upgraded);
        assertPlacedTier(player, position, shaft);

        var blockEntity = level.getBlockEntity(position);
        require(blockEntity != null, "Placed shaft has no block entity");
        List<ItemStack> simple = Block.getDrops(level.getBlockState(position), level, position, blockEntity);
        require(simple.size() == 1 && simple.get(0).is(shaft.asItem()) && simple.get(0).getCount() == 1,
                "Production simple drop path changed the shaft output");
        assertTier(simple.get(0));

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        require(player.gameMode.destroyBlock(position), "Survival player did not destroy the shaft");
        require(level.isEmptyBlock(position), "Survival break left the shaft in the world");
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(position).inflate(2));
        require(drops.size() == 1, "Survival break did not produce exactly one item entity");
        ItemStack dropped = drops.get(0).getItem();
        require(dropped.is(shaft.asItem()) && dropped.getCount() == 1,
                "Survival tool break returned the wrong item or quantity");
        assertTier(dropped);

        BlockPos replacement = position.east(3);
        placeWithPlayer(player, replacement, dropped.copy());
        assertPlacedTier(player, replacement, shaft);
        return Map.of("head", HEAD, "passed", true, "assertions", ASSERTIONS,
                "game_mode", "survival", "drop_item", SHAFT_ID.toString(),
                "drop_count", dropped.getCount(), "tier", TIER_ID.toString(),
                "player_joined", player.getUUID().toString());
    }

    private static void placeWithPlayer(ServerPlayer player, BlockPos position, ItemStack stack) {
        var level = player.serverLevel();
        require(level.setBlock(position.below(), Blocks.STONE.defaultBlockState(), 3),
                "Could not create isolated placement support");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(position.below()).add(0, 0.5, 0),
                Direction.UP, position.below(), false);
        var interaction = player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit);
        require(interaction.consumesAction(), "Server player placement did not consume the interaction");
    }

    private static void assertPlacedTier(ServerPlayer player, BlockPos position, Block expected) {
        require(player.serverLevel().getBlockState(position).is(expected), "Player placed the wrong block");
        var blockEntity = player.serverLevel().getBlockEntity(position);
        require(blockEntity != null && TIER_ID.toString().equals(blockEntity.saveWithFullMetadata().getString(TIER_KEY)),
                "Placed production shaft did not preserve its attached tier");
    }

    private static void assertTier(ItemStack stack) {
        CompoundTag data = BlockItem.getBlockEntityData(stack);
        require(data != null && TIER_ID.toString().equals(data.getString(TIER_KEY)),
                "Production drop lost the registered attached tier");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void fail(Throwable failure) {
        publish("observer-failure.txt", failure.toString());
        failure.printStackTrace();
        finished = true;
    }

    private static void publish(String name, String contents) {
        try {
            Path destination = Path.of(EVIDENCE, name);
            Path temporary = destination.resolveSibling(name + ".tmp");
            Files.writeString(temporary, contents);
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot write Forge production evidence", failure);
        }
    }
}
