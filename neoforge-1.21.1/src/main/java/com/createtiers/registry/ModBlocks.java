package com.createtiers.registry;

import com.createtiers.PlatformHelper;
import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.Transmission;
import com.createtiers.content.transmission.TransmissionBlock;
import com.createtiers.content.transmission.TransmissionEntity;
import com.createtiers.api.TierComponentFamily;
import com.createtiers.api.AddonRegistration;
import com.createtiers.content.kinetics.TieredCogwheelBlock;
import com.createtiers.content.kinetics.TieredCogwheelBlockEntity;
import com.createtiers.content.kinetics.TieredCogwheelBlockItem;
import com.createtiers.content.kinetics.TieredEncasedCogwheelBlock;
import com.createtiers.content.kinetics.TieredEncasedShaftBlock;
import com.createtiers.content.kinetics.TieredGearboxBlock;
import com.createtiers.content.kinetics.TieredGearboxBlockEntity;
import com.createtiers.content.kinetics.TieredClutchBlock;
import com.createtiers.content.kinetics.TieredGearshiftBlock;
import com.createtiers.content.kinetics.TieredChainDriveBlock;
import com.createtiers.content.kinetics.TieredChainGearshiftBlock;
import com.createtiers.content.kinetics.TieredSpeedControllerBlock;
import com.createtiers.content.kinetics.TieredGirderEncasedShaftBlock;
import com.createtiers.foundation.item.TieredVerticalGearboxItem;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlockEntity;
import com.createtiers.content.kinetics.TieredPoweredShaftBlock;
import com.createtiers.content.kinetics.TieredPoweredShaftBlockEntity;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.decoration.encasing.EncasingRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.SoundType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ModBlocks implements PlatformHelper {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateTiers.MOD_ID);

    public static final List<Block> TRANSMISSIONS = new ArrayList<>();
    public static final List<Item> TRANSMISSION_ITEMS = new ArrayList<>();
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<TransmissionEntity>> TRANSMISSION;
    public static final List<Block> SHAFTS = new ArrayList<>();
    public static final List<Item> SHAFT_ITEMS = new ArrayList<>();

    public static final List<Block> POWERED_SHAFTS = new ArrayList<>();

    public static final List<Block> COGWHEELS = new ArrayList<>();
    public static final List<Item> COGWHEEL_ITEMS = new ArrayList<>();

    public static final List<Block> LARGE_COGWHEELS = new ArrayList<>();
    public static final List<Item> LARGE_COGWHEEL_ITEMS = new ArrayList<>();

    public static final List<Block> ENCASED_SHAFTS = new ArrayList<>();
    public static final List<Item> ENCASED_SHAFT_ITEMS = new ArrayList<>();

    public static final List<Block> ENCASED_COGWHEELS = new ArrayList<>();
    public static final List<Item> ENCASED_COGWHEEL_ITEMS = new ArrayList<>();

    public static final List<Block> ENCASED_LARGE_COGWHEELS = new ArrayList<>();
    public static final List<Item> ENCASED_LARGE_COGWHEEL_ITEMS = new ArrayList<>();

    public static final List<Block> GEARBOXES = new ArrayList<>();
    public static final List<Item> GEARBOX_ITEMS = new ArrayList<>();

    public static final List<Block> CLUTCHES = new ArrayList<>();
    public static final List<Item> CLUTCH_ITEMS = new ArrayList<>();
    public static final List<Block> GEARSHIFTS = new ArrayList<>();
    public static final List<Item> GEARSHIFT_ITEMS = new ArrayList<>();
    public static final List<Block> CHAIN_DRIVES = new ArrayList<>();
    public static final List<Item> CHAIN_DRIVE_ITEMS = new ArrayList<>();
    public static final List<Block> CHAIN_GEARSHIFTS = new ArrayList<>();
    public static final List<Item> CHAIN_GEARSHIFT_ITEMS = new ArrayList<>();
    public static final List<Block> SPEED_CONTROLLERS = new ArrayList<>();
    public static final List<Item> SPEED_CONTROLLER_ITEMS = new ArrayList<>();
    public static final List<Block> GIRDER_ENCASED_SHAFTS = new ArrayList<>();

    private static List<CreateEncasingVariants.Variant> SHAFT_ENCASINGS = List.of();
    private static List<CreateEncasingVariants.Variant> COG_ENCASINGS = List.of();
    private static List<CreateEncasingVariants.Variant> LARGE_COG_ENCASINGS = List.of();

    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<TieredShaftBlockEntity>> TIERED_SHAFT;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<TieredPoweredShaftBlockEntity>> TIERED_POWERED_SHAFT;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<TieredCogwheelBlockEntity>> TIERED_COGWHEEL;
    public static DeferredHolder<BlockEntityType<?>, BlockEntityType<TieredGearboxBlockEntity>> TIERED_GEARBOX;

    public static void register(IEventBus eventBus) {
        PlatformHelper.Holder.INSTANCE = new ModBlocks();

        TRANSMISSION = BLOCK_ENTITIES.register("transmission", () ->
                BlockEntityType.Builder.of(TransmissionEntity::new, TRANSMISSIONS.toArray(new Block[0])).build(null));
        TIERED_SHAFT = BLOCK_ENTITIES.register("tiered_shaft", () -> {
            List<Block> allShaftBlocks = new ArrayList<>(SHAFTS);
            allShaftBlocks.addAll(ENCASED_SHAFTS);
            return BlockEntityType.Builder.of(TieredShaftBlockEntity::new, allShaftBlocks.toArray(new Block[0])).build(null);
        });

        TIERED_POWERED_SHAFT = BLOCK_ENTITIES.register("tiered_powered_shaft", () ->
                BlockEntityType.Builder.of(TieredPoweredShaftBlockEntity::new,
                        POWERED_SHAFTS.toArray(new Block[0])).build(null));

        TIERED_COGWHEEL = BLOCK_ENTITIES.register("tiered_cogwheel", () -> {
            List<Block> allCogwheelBlocks = new ArrayList<>(COGWHEELS);
            allCogwheelBlocks.addAll(LARGE_COGWHEELS);
            allCogwheelBlocks.addAll(ENCASED_COGWHEELS);
            allCogwheelBlocks.addAll(ENCASED_LARGE_COGWHEELS);
            return BlockEntityType.Builder.of(TieredCogwheelBlockEntity::new, allCogwheelBlocks.toArray(new Block[0])).build(null);
        });

        TIERED_GEARBOX = BLOCK_ENTITIES.register("tiered_gearbox", () -> {
            return BlockEntityType.Builder.of(TieredGearboxBlockEntity::new, GEARBOXES.toArray(new Block[0])).build(null);
        });

        BLOCK_ENTITIES.register(eventBus);

        eventBus.addListener(ModBlocks::onRegister);
    }

    private static void onRegister(RegisterEvent event) {
        if (event.getRegistryKey().equals(Registries.BLOCK)) {
            registerBlocks(event);
        } else if (event.getRegistryKey().equals(Registries.ITEM)) {
            registerItems(event);
        }
    }

    private static void registerBlocks(RegisterEvent event) {
        Transmission.resolve();
        var inputs = new java.util.HashSet<String>();
        for (var profile : Transmission.installations()) {
            if (inputs.add(profile.clutchId()))
                registerBlock(event, profile.clutchId(), new TransmissionBlock(baseProperties(MapColor.METAL),
                        profile.input(), null), TRANSMISSIONS);
            if (profile.flipped()) continue;
            registerBlock(event, profile.cartridgeId(), new TransmissionBlock(baseProperties(MapColor.METAL),
                    profile.output(), profile), TRANSMISSIONS);
        }
        List<Runnable> encasingRegistrations = new ArrayList<>();
        SHAFT_ENCASINGS = CreateEncasingVariants.shaftVariants();
        COG_ENCASINGS = CreateEncasingVariants.cogwheelVariants();
        LARGE_COG_ENCASINGS = CreateEncasingVariants.largeCogwheelVariants();
        for (Tier tier : TierRegistry.getAllTiers()) {
            String suffix = "_" + tier.getName();
            if (tier.generates(TierComponentFamily.SHAFTS)) {
                var shaft = new TieredShaftBlock(baseProperties(MapColor.METAL), tier);
                registerBlock(event, "shaft" + suffix, shaft, SHAFTS);
                registerBlock(event, "powered_shaft" + suffix,
                        new TieredPoweredShaftBlock(baseProperties(MapColor.METAL), tier), POWERED_SHAFTS);
                for (var variant : SHAFT_ENCASINGS) {
                    var encased = new TieredEncasedShaftBlock(baseProperties(MapColor.PODZOL),
                            variant::casingBlock, tier);
                    registerBlock(event, variant.sourcePath() + suffix, encased, ENCASED_SHAFTS);
                    encasingRegistrations.add(() -> EncasingRegistry.addVariant(shaft, encased));
                }
                registerBlock(event, "metal_girder_encased_shaft" + suffix,
                        new TieredGirderEncasedShaftBlock(baseProperties(MapColor.COLOR_GRAY)
                                .sound(SoundType.NETHERITE_BLOCK), tier), GIRDER_ENCASED_SHAFTS);
            }
            if (tier.generates(TierComponentFamily.COGWHEELS)) {
                var cog = new TieredCogwheelBlock(baseProperties(MapColor.METAL), false, tier);
                var large = new TieredCogwheelBlock(baseProperties(MapColor.METAL), true, tier);
                registerBlock(event, "cogwheel" + suffix, cog, COGWHEELS);
                registerBlock(event, "large_cogwheel" + suffix, large, LARGE_COGWHEELS);
                for (var variant : COG_ENCASINGS) {
                    var encased = new TieredEncasedCogwheelBlock(baseProperties(MapColor.PODZOL),
                            false, variant::casingBlock, tier);
                    registerBlock(event, variant.sourcePath() + suffix, encased, ENCASED_COGWHEELS);
                    encasingRegistrations.add(() -> EncasingRegistry.addVariant(cog, encased));
                }
                for (var variant : LARGE_COG_ENCASINGS) {
                    var encased = new TieredEncasedCogwheelBlock(baseProperties(MapColor.PODZOL),
                            true, variant::casingBlock, tier);
                    registerBlock(event, variant.sourcePath() + suffix, encased, ENCASED_LARGE_COGWHEELS);
                    encasingRegistrations.add(() -> EncasingRegistry.addVariant(large, encased));
                }
            }
            if (tier.generates(TierComponentFamily.GEARBOXES)) {
                registerBlock(event, "gearbox" + suffix,
                        new TieredGearboxBlock(baseProperties(MapColor.PODZOL), tier), GEARBOXES);
            }
            if (tier.generates(TierComponentFamily.CONTROLS)) {
                registerBlock(event, "clutch" + suffix,
                        new TieredClutchBlock(baseProperties(MapColor.PODZOL), tier), CLUTCHES);
                registerBlock(event, "gearshift" + suffix,
                        new TieredGearshiftBlock(baseProperties(MapColor.PODZOL), tier), GEARSHIFTS);
                registerBlock(event, "encased_chain_drive" + suffix,
                        new TieredChainDriveBlock(baseProperties(MapColor.PODZOL), tier), CHAIN_DRIVES);
                registerBlock(event, "adjustable_chain_gearshift" + suffix,
                        new TieredChainGearshiftBlock(baseProperties(MapColor.NETHER), tier), CHAIN_GEARSHIFTS);
                registerBlock(event, "rotation_speed_controller" + suffix,
                        new TieredSpeedControllerBlock(baseProperties(MapColor.TERRACOTTA_YELLOW), tier), SPEED_CONTROLLERS);
            }
        }
        AddonRegistration.registerBlocks((id, block) -> event.register(Registries.BLOCK, id, () -> block));
        encasingRegistrations.forEach(Runnable::run);
    }

    private static void registerBlock(RegisterEvent event, String name, Block block, List<Block> family) {
        event.register(Registries.BLOCK, CreateTiers.asResource(name), () -> block);
        family.add(block);
    }

    private static BlockBehaviour.Properties baseProperties(MapColor mapColor) {
        return BlockBehaviour.Properties.of()
                .mapColor(mapColor)
                .noOcclusion()
                .strength(3.0f, 4.8f)
                .requiresCorrectToolForDrops();
    }

    private static void registerItems(RegisterEvent event) {
        AddonRegistration.registerItems((id, item) -> event.register(Registries.ITEM, id, () -> item));
        for (Block block : TRANSMISSIONS)
            registerBlockItem(event, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath(),
                    block, TRANSMISSION_ITEMS, false);
        int shaftIndex = 0, cogIndex = 0, gearboxIndex = 0, controlIndex = 0;
        for (Tier tier : TierRegistry.getAllTiers()) {
            String suffix = "_" + tier.getName();
            if (tier.generates(TierComponentFamily.SHAFTS)) {
                registerBlockItem(event, "shaft" + suffix, SHAFTS.get(shaftIndex), SHAFT_ITEMS, false);
                registerEncasedItems(event, tier, shaftIndex, SHAFT_ENCASINGS, ENCASED_SHAFTS, ENCASED_SHAFT_ITEMS);
                shaftIndex++;
            }
            if (tier.generates(TierComponentFamily.COGWHEELS)) {
                registerBlockItem(event, "cogwheel" + suffix, COGWHEELS.get(cogIndex), COGWHEEL_ITEMS, true);
                registerBlockItem(event, "large_cogwheel" + suffix, LARGE_COGWHEELS.get(cogIndex), LARGE_COGWHEEL_ITEMS, true);
                registerEncasedItems(event, tier, cogIndex, COG_ENCASINGS, ENCASED_COGWHEELS, ENCASED_COGWHEEL_ITEMS);
                registerEncasedItems(event, tier, cogIndex, LARGE_COG_ENCASINGS, ENCASED_LARGE_COGWHEELS, ENCASED_LARGE_COGWHEEL_ITEMS);
                cogIndex++;
            }
            if (tier.generates(TierComponentFamily.GEARBOXES)) {
                var gearbox = (TieredGearboxBlock) GEARBOXES.get(gearboxIndex++);
                Item horizontal = new BlockItem(gearbox, new Item.Properties());
                Item vertical = new TieredVerticalGearboxItem(gearbox, new Item.Properties());
                event.register(Registries.ITEM, CreateTiers.asResource("gearbox" + suffix), () -> horizontal);
                event.register(Registries.ITEM, CreateTiers.asResource("vertical_gearbox" + suffix), () -> vertical);
                GEARBOX_ITEMS.add(horizontal);
                GEARBOX_ITEMS.add(vertical);
            }
            if (tier.generates(TierComponentFamily.CONTROLS)) {
                registerBlockItem(event, "clutch" + suffix, CLUTCHES.get(controlIndex), CLUTCH_ITEMS, false);
                registerBlockItem(event, "gearshift" + suffix, GEARSHIFTS.get(controlIndex), GEARSHIFT_ITEMS, false);
                registerBlockItem(event, "encased_chain_drive" + suffix, CHAIN_DRIVES.get(controlIndex), CHAIN_DRIVE_ITEMS, false);
                registerBlockItem(event, "adjustable_chain_gearshift" + suffix, CHAIN_GEARSHIFTS.get(controlIndex), CHAIN_GEARSHIFT_ITEMS, false);
                registerBlockItem(event, "rotation_speed_controller" + suffix, SPEED_CONTROLLERS.get(controlIndex), SPEED_CONTROLLER_ITEMS, false);
                controlIndex++;
            }
        }
    }

    private static void registerBlockItem(RegisterEvent event, String name, Block block, List<Item> items,
            boolean cogwheelItem) {
        Item item = cogwheelItem && block instanceof TieredCogwheelBlock cog
                ? new TieredCogwheelBlockItem(cog, new Item.Properties())
                : new BlockItem(block, new Item.Properties());
        event.register(Registries.ITEM, CreateTiers.asResource(name), () -> item);
        items.add(item);
    }

    private static void registerEncasedItems(RegisterEvent event, Tier tier, int tierIndex,
            List<CreateEncasingVariants.Variant> variants, List<Block> blocks, List<Item> items) {
        for (int variantIndex = 0; variantIndex < variants.size(); variantIndex++) {
            int blockIndex = tierIndex * variants.size() + variantIndex;
            Block block = blocks.get(blockIndex);
            Item item = new BlockItem(block, new Item.Properties());
            String name = variants.get(variantIndex).sourcePath() + "_" + tier.getName();
            event.register(Registries.ITEM, CreateTiers.asResource(name), () -> item);
            items.add(item);
        }
    }

    @Override
    public BlockEntityType<?> getTieredShaftType() {
        return TIERED_SHAFT.get();
    }

    @Override
    public BlockEntityType<?> getTieredPoweredShaftType() {
        return TIERED_POWERED_SHAFT.get();
    }

    @Override
    public BlockEntityType<?> getTieredCogwheelType() {
        return TIERED_COGWHEEL.get();
    }

    @Override
    public BlockEntityType<?> getTieredGearboxType() {
        return TIERED_GEARBOX.get();
    }

    @Override
    public List<Block> getGearboxes() {
        return Collections.unmodifiableList(GEARBOXES);
    }

    @Override
    public List<Block> getGirderEncasedShafts() {
        return Collections.unmodifiableList(GIRDER_ENCASED_SHAFTS);
    }

    @Override
    public List<Item> getGearboxItems() {
        return Collections.unmodifiableList(GEARBOX_ITEMS);
    }

    @Override
    public List<Block> getShafts() {
        return Collections.unmodifiableList(SHAFTS);
    }

    @Override
    public List<Item> getShaftItems() {
        return Collections.unmodifiableList(SHAFT_ITEMS);
    }

    @Override
    public List<Block> getPoweredShafts() {
        return Collections.unmodifiableList(POWERED_SHAFTS);
    }

    @Override
    public List<Block> getCogwheels() {
        return Collections.unmodifiableList(COGWHEELS);
    }

    @Override
    public List<Item> getCogwheelItems() {
        return Collections.unmodifiableList(COGWHEEL_ITEMS);
    }

    @Override
    public List<Block> getLargeCogwheels() {
        return Collections.unmodifiableList(LARGE_COGWHEELS);
    }

    @Override
    public List<Item> getLargeCogwheelItems() {
        return Collections.unmodifiableList(LARGE_COGWHEEL_ITEMS);
    }
}
