package com.createtiers.client;

import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.registry.CreateEncasingVariants;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.registration.StoryBoardEntry;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderStoryBoardEntry;
import net.createmod.ponder.foundation.registration.PonderSceneRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TierPonder {
    public interface Preview {
        void createtiers$preview(TierPonder preview);
    }

    private final Tier tier;
    private final Map<Block, Block> blocks = new HashMap<>();
    private final Map<String, ResourceLocation> items = new HashMap<>();

    private TierPonder(Tier tier) {
        this.tier = tier;
    }

    public static TierPonder forTier(Tier tier) {
        var preview = new TierPonder(tier);
        for (String path : List.of("shaft", "powered_shaft", "metal_girder_encased_shaft",
                "cogwheel", "large_cogwheel", "gearbox", "vertical_gearbox", "clutch", "gearshift",
                "encased_chain_drive", "adjustable_chain_gearshift", "rotation_speed_controller"))
            preview.map(path);
        CreateEncasingVariants.shaftVariants().forEach(v -> preview.map(v.sourcePath()));
        CreateEncasingVariants.cogwheelVariants().forEach(v -> preview.map(v.sourcePath()));
        CreateEncasingVariants.largeCogwheelVariants().forEach(v -> preview.map(v.sourcePath()));
        return preview;
    }

    private void map(String path) {
        var source = ResourceLocation.tryParse("create:" + path);
        var target = CreateTiers.asResource(path + "_" + tier.getName());
        if (BuiltInRegistries.ITEM.containsKey(target)) items.put(path, target);
        if (BuiltInRegistries.BLOCK.containsKey(source) && BuiltInRegistries.BLOCK.containsKey(target))
            blocks.put(BuiltInRegistries.BLOCK.get(source), BuiltInRegistries.BLOCK.get(target));
    }

    public static void register() {
        var registry = (PonderSceneRegistry) PonderIndex.getSceneAccess();
        var sources = new HashMap<String, List<StoryBoardEntry>>();
        for (var entry : registry.getRegisteredEntries())
            if (entry.getKey().getNamespace().equals("create"))
                sources.computeIfAbsent(entry.getKey().getPath(), k -> new ArrayList<>()).add(entry.getValue());
        for (var tier : TierRegistry.getAllTiers()) {
            var preview = forTier(tier);
            preview.items.forEach((path, target) -> {
                var boards = sources.getOrDefault(path, sources.getOrDefault(fallback(path), List.of()));
                var specific = sources.containsKey(path) ? preview : preview.forSubject(path);
                for (var source : boards) {
                    var copy = new PonderStoryBoardEntry((builder, util) -> {
                        specific.apply(builder.getScene().getWorld());
                        source.getBoard().program(builder, util);
                    }, source.getNamespace(), source.getSchematicLocation(), target);
                    copy.getTags().addAll(source.getTags());
                    copy.getOrderingEntries().addAll(source.getOrderingEntries());
                    registry.addStoryBoard(copy);
                }
                if (TierLesson.supports(path))
                    TierLesson.register(registry, target, path, tier);
            });
        }
    }

    private TierPonder forSubject(String path) {
        if (!path.contains("_encased_")) return this;
        var base = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("create:" + fallback(path)));
        var casing = BuiltInRegistries.BLOCK.get(ResourceLocation.tryParse("create:" + path));
        if (!blocks.containsKey(casing)) return this;
        var preview = new TierPonder(tier);
        preview.blocks.putAll(blocks);
        preview.blocks.put(base, blocks.get(casing));
        return preview;
    }

    private static String fallback(String path) {
        if (path.endsWith("_encased_shaft")) return "shaft";
        if (path.endsWith("_encased_large_cogwheel")) return "large_cogwheel";
        if (path.endsWith("_encased_cogwheel")) return "cogwheel";
        if (path.equals("vertical_gearbox")) return "gearbox";
        return path;
    }

    public void apply(PonderLevel world) {
        ((Preview) world).createtiers$preview(this);
    }

    public BlockState replace(BlockState state) {
        var block = blocks.get(state.getBlock());
        return block == null ? state : block.withPropertiesOf(state);
    }

    // These are per-scene backups. Preserve the schematic's speed, axis and behaviour data on rewind.
    public void prepare(Map<BlockPos, BlockState> states, Map<BlockPos, CompoundTag> entities) {
        var tierId = TierRegistry.getId(tier);
        states.replaceAll((pos, state) -> {
            var replacement = replace(state);
            var tag = entities.get(pos);
            if (tag == null) return replacement;
            if (replacement != state && replacement.getBlock() instanceof EntityBlock block) {
                var entity = block.newBlockEntity(pos, replacement);
                if (entity != null) {
                    var copy = tag.copy();
                    copy.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString());
                    entities.put(pos, copy);
                }
            } else if (TierUpgradeRegistry.isRegisteredBlockAlias(state.getBlock(), tierId)) {
                var copy = tag.copy();
                copy.putString("CreateTiersTier", tierId.toString());
                entities.put(pos, copy);
            }
            return replacement;
        });
    }
}
