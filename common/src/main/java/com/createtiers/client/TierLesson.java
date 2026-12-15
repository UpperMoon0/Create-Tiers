package com.createtiers.client;

import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.Transmission;
import com.createtiers.content.transmission.TransmissionDrive;
import com.createtiers.content.transmission.TransmissionEntity;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderStoryBoardEntry;
import net.createmod.ponder.foundation.registration.PonderSceneRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

final class TierLesson {
    private static final List<String> PARTS = List.of("shaft", "cogwheel", "gearbox", "large_cogwheel");
    private static final BlockPos DRIVE = new BlockPos(4, 1, 2);
    private static final BlockPos FIRST = DRIVE.west();
    private static final BlockPos SECOND = FIRST.west();

    static boolean supports(String path) {
        return PARTS.contains(path) || path.equals("vertical_gearbox");
    }

    static void register(PonderSceneRegistry registry, ResourceLocation item, String path, Tier tier) {
        registry.addStoryBoard(new PonderStoryBoardEntry((builder, util) ->
                show(new CreateSceneBuilder(builder), util, path, tier), "createtiers",
                CreateTiers.asResource("transmission"), item));
    }

    private static Tier partner(Tier tier) {
        for (var p : Transmission.installations())
            if (p.input() == tier && p.output() != tier && part(p.output()) != null) return p.output();
        return TierRegistry.getAllTiers().stream().filter(other -> other != tier && part(other) != null)
                .max(Comparator.comparingInt(other -> Math.abs(other.getMaxSU() - tier.getMaxSU())))
                .orElse(tier);
    }

    private static String part(Tier tier) {
        for (String path : PARTS)
            if (BuiltInRegistries.BLOCK.containsKey(CreateTiers.asResource(path + "_" + tier.getName())))
                return path;
        return null;
    }

    private static String key(Tier tier) {
        return "kinetic_limits_" + tier.getName().replace('/', '.');
    }

    private static String[] lines(Tier tier, Tier other) {
        int limit = Math.min(tier.getMaxSU(), other.getMaxSU());
        boolean bridge = Transmission.installations().stream().anyMatch(p -> p.input() == tier && p.output() == other);
        return new String[]{
                "Speed and stress limits",
                tier.getDisplayName() + " accepts up to " + tier.getMaxRPM() + " RPM. Check speed at each receiver.",
                other == tier ? "Adding another part of this tier does not add capacity."
                        : other.getDisplayName() + " accepts up to " + other.getMaxRPM()
                        + " RPM. Slow the drive before exceeding a receiverâ€™s rating.",
                "The lowest SU rating caps the whole line at " + limit + " SU, even with a stronger motor.",
                "A total load of " + ((long) limit + 1) + " SU would stall this network.",
                "Reduce the load below available capacity to restart. Upgrading one part leaves other limits in place.",
                bridge ? "Use a matching transmission between these tiers to give each side its own stress limit."
                        : "Check every part before speeding up. Ordinary Create parts keep their own speed limits."
        };
    }

    static void translate(Tier tier) {
        if (part(tier) == null) return;
        var text = lines(tier, partner(tier));
        for (int i = 0; i < text.length; i++)
            DynamicResourcePack.addTranslation("en_us", "createtiers.ponder." + key(tier) + "."
                    + (i == 0 ? "header" : "text_" + i), text[i]);
    }

    private static BlockState state(String path, Tier tier) {
        boolean vertical = path.equals("vertical_gearbox");
        var id = CreateTiers.asResource((vertical ? "gearbox" : path) + "_" + tier.getName());
        return BuiltInRegistries.BLOCK.get(id).defaultBlockState().setValue(BlockStateProperties.AXIS,
                vertical ? Direction.Axis.Z : path.equals("gearbox") ? Direction.Axis.Y : Direction.Axis.X);
    }

    private static void show(CreateSceneBuilder scene, SceneBuildingUtil util, String path, Tier tier) {
        var other = partner(tier);
        var text = lines(tier, other);
        scene.title(key(tier), text[0]);
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        var world = scene.world();
        var line = util.select().fromTo(DRIVE, SECOND);
        int rpm = Math.min(32, Math.min(tier.getMaxRPM(), other.getMaxRPM()));
        world.setBlock(DRIVE, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.WEST), false);
        world.setBlock(FIRST, state(path, tier), false);
        world.showSection(util.select().fromTo(DRIVE, FIRST), Direction.DOWN);
        world.setKineticSpeed(util.select().fromTo(DRIVE, FIRST), rpm);
        scene.idle(15);
        explain(scene, FIRST, text[1]);
        world.setBlock(SECOND, state(part(other), other), false);
        world.showSection(util.select().position(SECOND), Direction.DOWN);
        world.setKineticSpeed(line, rpm);
        explain(scene, SECOND, text[2]);
        explain(scene, tier.getMaxSU() < other.getMaxSU() ? FIRST : SECOND, text[3]);
        var load = SECOND.west();
        world.setBlock(load, AllBlocks.ENCASED_FAN.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.WEST), false);
        world.showSection(util.select().position(load), Direction.DOWN);
        world.setKineticSpeed(line, 0);
        explain(scene, load, text[4]);
        world.hideSection(util.select().position(load), Direction.UP);
        world.setKineticSpeed(line, rpm);
        explain(scene, FIRST, text[5]);
        for (var profile : Transmission.installations()) {
            if (profile.input() != tier || profile.output() != other) continue;
            world.hideSection(util.select().position(SECOND), Direction.UP);
            scene.idle(15);
            var cartridge = SECOND.west();
            placeHalf(scene, util, SECOND, profile.clutchId());
            placeHalf(scene, util, cartridge, profile.cartridgeId());
            if (profile.flipped()) world.modifyBlock(cartridge, s -> s.setValue(
                    com.createtiers.content.transmission.TransmissionBlock.SWAPPED, true), false);
            var output = cartridge.west();
            world.setBlock(output, state(part(other), other), false);
            world.showSection(util.select().position(output), Direction.DOWN);
            world.setKineticSpeed(line, rpm);
            world.setKineticSpeed(util.select().fromTo(cartridge, output),
                    profile.plan(false, rpm, tier.getMaxSU(), 0, 0, 0).rpm());
            for (var pos : List.of(SECOND, cartridge))
                world.modifyBlockEntity(pos, TransmissionEntity.class,
                        be -> be.preview(TransmissionDrive.State.RUNNING));
            break;
        }
        explain(scene, SECOND, text[6]);
        scene.markAsFinished();
    }

    private static void placeHalf(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos pos, String id) {
        scene.world().setBlock(pos, BuiltInRegistries.BLOCK.get(CreateTiers.asResource(id))
                .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST), false);
        scene.world().showSection(util.select().position(pos), Direction.DOWN);
    }

    private static void explain(CreateSceneBuilder scene, BlockPos pos, String text) {
        scene.overlay().showText(84).text(text).pointAt(Vec3.atCenterOf(pos)).placeNearTarget().attachKeyFrame();
        scene.idle(94);
    }
}
