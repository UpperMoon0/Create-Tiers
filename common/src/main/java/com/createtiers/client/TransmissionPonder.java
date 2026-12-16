package com.createtiers.client;

import com.createtiers.CreateTiers;
import com.createtiers.api.Transmission;
import com.createtiers.content.transmission.TransmissionDrive.State;
import com.createtiers.content.transmission.TransmissionEntity;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

public final class TransmissionPonder implements PonderPlugin {
    private static final BlockPos INPUT = new BlockPos(2, 1, 2);
    private static final BlockPos OUTPUT = INPUT.west();

    static void register() {
        PonderIndex.addPlugin(new TransmissionPonder());
    }

    @Override public String getModId() { return "createtiers"; }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        for (var p : Transmission.installations()) {
            var clutch = CreateTiers.asResource(p.clutchId());
            var components = p.flipped() ? helper.forComponents(clutch)
                    : helper.forComponents(clutch, CreateTiers.asResource(p.cartridgeId()));
            components
                    .addStoryBoard("transmission", (builder, util) -> show(new CreateSceneBuilder(builder), util, p));
        }
    }

    private static float speed(Transmission p) {
        return Math.min(p.input().getMaxRPM(), 64);
    }

    private static float output(Transmission p) {
        return p.plan(false, speed(p), p.input().getMaxSU(), 0, 0, 0).rpm();
    }

    private static String[] lines(Transmission p) {
        return new String[]{
                "Mechanical Transmission | " + (p.generated()
                        ? p.input().getDisplayName() + " ↔ " + p.output().getDisplayName() : p.name().replace('_', ' ')),
                "Point the " + p.input().getDisplayName() + " clutch from the drive shaft toward the load.",
                p.generated() ? "This cartridge fits either matching clutch. The other tier sets the output."
                        : "Fit the " + p.output().getDisplayName() + " cartridge against the open jaws. Both halves face the same way.",
                String.format(Locale.ROOT, "%.1f RPM in, %.1f RPM out. The cartridge limits output to %d RPM.",
                        speed(p), output(p), p.output().getMaxRPM()),
                String.format(Locale.ROOT, "Up to %d SU crosses here. The input pays for the load at %.1f%% efficiency.",
                        p.maxTransferSU(), p.efficiency() * 100),
                p.redstoneControl() ? "Power either half to open the clutch. Remove the signal to reconnect."
                        : "This cartridge ignores redstone. Disconnect the drive shaft to stop it.",
                "Excess demand stops the output. The input shaft can keep turning.",
                !p.trip() ? "Reduce the load to restart." : p.autoRestart()
                        ? "Reduce the load. The clutch retries every two seconds."
                        : "Reduce the load, then use a wrench on either half to reset the trip.",
                p.allowReverse() ? "Drive the opposite end to use the inverse ratio. Only drive one end at a time."
                        : "Drive the clutch end only. Sneak-wrench the cartridge to swap ratios."
        };
    }

    static String sceneId(Transmission p) {
        // A suffix could be part of an explicit cartridge name.
        return p.flipped() ? "transmission_reverse_mount_" + p.name() : p.cartridgeId();
    }

    static void translate(Transmission p) {
        String key = "createtiers.ponder." + sceneId(p) + ".";
        var text = lines(p);
        for (int i = 0; i < text.length; i++)
            DynamicResourcePack.addTranslation("en_us", key + (i == 0 ? "header" : "text_" + i), text[i]);
    }

    private static void show(CreateSceneBuilder scene, SceneBuildingUtil util, Transmission p) {
        var text = lines(p);
        scene.title(sceneId(p), text[0]);
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        var world = scene.world();
        var drive = INPUT.east();
        var load = OUTPUT.west();
        var shaft = AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
        world.setBlock(drive.east(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.WEST), false);
        world.setBlock(drive, shaft, false);
        world.setBlock(load, AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X), false);
        world.showSection(util.select().fromTo(drive, drive.east()), Direction.DOWN);
        scene.idle(12);
        place(scene, util, INPUT, p.clutchId());
        world.setKineticSpeed(util.select().fromTo(INPUT, drive.east()), speed(p));
        explain(scene, INPUT, text[1]);
        place(scene, util, OUTPUT, p.cartridgeId());
        if (p.flipped()) world.modifyBlock(OUTPUT, state -> state.setValue(
                com.createtiers.content.transmission.TransmissionBlock.SWAPPED, true), false);
        explain(scene, OUTPUT, text[2]);
        world.showSection(util.select().position(load), Direction.DOWN);
        run(scene, util, State.RUNNING, output(p));
        explain(scene, load, text[3]);
        explain(scene, INPUT, text[4]);
        var control = p.redstoneControl() ? INPUT.above() : drive;
        if (p.redstoneControl()) {
            world.setBlock(control, Blocks.REDSTONE_BLOCK.defaultBlockState(), false);
            world.showSection(util.select().position(control), Direction.DOWN);
        } else {
            world.hideSection(util.select().position(control), Direction.UP);
            world.setKineticSpeed(util.select().position(INPUT), 0);
        }
        run(scene, util, State.DISCONNECTED, 0);
        explain(scene, control, text[5]);
        if (p.redstoneControl()) world.hideSection(util.select().position(control), Direction.UP);
        else world.showSection(util.select().position(control), Direction.DOWN);
        world.setKineticSpeed(util.select().fromTo(INPUT, drive.east()), speed(p));
        run(scene, util, State.RUNNING, output(p));
        scene.idle(24);
        var extra = load.south();
        world.setBlock(extra, AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X), false);
        world.showSection(util.select().position(extra), Direction.DOWN);
        run(scene, util, p.trip() ? State.TRIPPED : State.OVERLOADED, 0);
        explain(scene, extra, text[6]);
        world.hideSection(util.select().position(extra), Direction.UP);
        if (p.trip() && !p.autoRestart())
            scene.overlay().showControls(Vec3.atCenterOf(INPUT), net.createmod.catnip.math.Pointing.DOWN, 60)
                    .rightClick().withItem(com.simibubi.create.AllItems.WRENCH.asStack());
        explain(scene, OUTPUT, text[7]);
        run(scene, util, State.RUNNING, output(p));
        explain(scene, OUTPUT, text[8]);
        scene.markAsFinished();
    }

    private static void place(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos pos, String id) {
        scene.world().setBlock(pos, BuiltInRegistries.BLOCK.get(CreateTiers.asResource(id))
                .defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST), false);
        scene.world().showSection(util.select().position(pos), Direction.DOWN);
        scene.idle(10);
    }

    private static void run(CreateSceneBuilder scene, SceneBuildingUtil util, State state, float rpm) {
        scene.world().setKineticSpeed(util.select().fromTo(OUTPUT, OUTPUT.west()), rpm);
        for (var pos : new BlockPos[]{INPUT, OUTPUT})
            scene.world().modifyBlockEntity(pos, TransmissionEntity.class, be -> be.preview(state));
    }

    private static void explain(CreateSceneBuilder scene, BlockPos pos, String text) {
        scene.overlay().showText(76).text(text).pointAt(Vec3.atCenterOf(pos)).placeNearTarget().attachKeyFrame();
        scene.idle(86);
    }
}
