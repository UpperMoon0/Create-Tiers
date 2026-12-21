package com.createtiers.client;

import com.createtiers.CreateTiers;
import com.createtiers.api.Tier;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.content.kinetics.TieredCogwheelBlock;
import com.createtiers.content.kinetics.TieredCogwheelBlockEntity;
import com.createtiers.content.kinetics.TieredEncasedCogwheelBlock;
import com.createtiers.content.kinetics.TieredEncasedShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.createtiers.content.kinetics.TieredShaftBlockEntity;
import com.createtiers.content.kinetics.TieredPoweredShaftBlockEntity;
import com.createtiers.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityVisual;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual;
import com.createtiers.foundation.item.TieredKineticStats;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.simpleRelays.BracketedKineticBlockModel;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import com.simibubi.create.foundation.item.TooltipModifier;
import com.simibubi.create.foundation.render.AllInstanceTypes;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.BlockEntityVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.createmod.catnip.data.Iterate;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.function.Consumer;

@Mod.EventBusSubscriber(modid = CreateTiers.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class ModClient {

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        AllTieredPartialModels.init();
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(com.createtiers.registry.ModBlocks.TRANSMISSION.get(), TransmissionRenderer::new);
        event.registerBlockEntityRenderer(ModBlocks.TIERED_SHAFT.get(), TieredKineticBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlocks.TIERED_POWERED_SHAFT.get(), TieredKineticBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlocks.TIERED_COGWHEEL.get(), TieredKineticBlockEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlocks.TIERED_GEARBOX.get(), TieredKineticBlockEntityRenderer::new);
    }

    @SubscribeEvent
    public static void onModelBake(ModelEvent.ModifyBakingResult event) {
        Map<ResourceLocation, BakedModel> modelRegistry = event.getModels();

        List<Block> blocksToWrap = new ArrayList<>();
        blocksToWrap.addAll(ModBlocks.SHAFTS);
        blocksToWrap.addAll(ModBlocks.COGWHEELS);
        blocksToWrap.addAll(ModBlocks.LARGE_COGWHEELS);

        for (Block block : blocksToWrap) {
            ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(block);
            if (blockId == null) continue;

            block.getStateDefinition().getPossibleStates().forEach(state -> {
                ModelResourceLocation mrl = BlockModelShaper.stateToModelLocation(blockId, state);
                BakedModel original = modelRegistry.get(mrl);
                if (original != null && !(original instanceof BracketedKineticBlockModel)) {
                    modelRegistry.put(mrl, new BracketedKineticBlockModel(original));
                }
            });
        }
        TieredCasingModels.forEach((block, wrapper) -> {
            ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);
            block.getStateDefinition().getPossibleStates().forEach(state -> {
                ModelResourceLocation modelId = BlockModelShaper.stateToModelLocation(blockId, state);
                BakedModel original = modelRegistry.get(modelId);
                if (original != null && !(original instanceof com.simibubi.create.foundation.block.connected.CTModel)) {
                    modelRegistry.put(modelId, wrapper.apply(original));
                }
            });
        });
        for (var id : PartModels.bodies()) {
            if (!BuiltInRegistries.BLOCK.containsKey(id)) continue;
            for (var state : BuiltInRegistries.BLOCK.get(id).getStateDefinition().getPossibleStates()) {
                modelRegistry.computeIfPresent(BlockModelShaper.stateToModelLocation(id, state),
                        (key, model) -> new PartBodyModel(model, id, state));
            }
        }
        wrapTierUpgradeItemModels(modelRegistry);
    }

    private static void wrapTierUpgradeItemModels(Map<ResourceLocation, BakedModel> modelRegistry) {
        Set<Block> registeredBlocks = new LinkedHashSet<>();
        for (TierUpgradeRegistry.Registration registration : TierUpgradeRegistry.getAll()) {
            Item registered = BuiltInRegistries.ITEM.get(registration.itemId());
            if (registered instanceof BlockItem blockItem) registeredBlocks.add(blockItem.getBlock());
        }
        // Alias items share authorization through their block, including vertical gearboxes.
        for (Item item : BuiltInRegistries.ITEM) {
            if (!(item instanceof BlockItem blockItem) || !registeredBlocks.contains(blockItem.getBlock())) continue;
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
            ModelResourceLocation modelId = new ModelResourceLocation(itemId, "inventory");
            BakedModel original = modelRegistry.get(modelId);
            if (original == null || original instanceof TierUpgradeTintedItemModel) continue;
            TierUpgradeItemTintPolicy.Mode mode = TierUpgradeItemTintPolicy.forBlock(blockItem.getBlock());
            modelRegistry.put(modelId, new TierUpgradeTintedItemModel(original, mode));
        }
    }

    @SubscribeEvent
    public static void registerRelayLayers(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(TransmissionPonder::register);
        // Create's clutch and gearshift faceplates use transparent pixels over recessed shafts.
        // Sharing their blockstates does not carry over the per-block render layer.
        event.enqueueWork(() -> {
            var layer = net.minecraft.client.renderer.RenderType.cutoutMipped();
            for (var block : ModBlocks.CLUTCHES)
                net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(block, layer);
            for (var block : ModBlocks.GEARSHIFTS)
                net.minecraft.client.renderer.ItemBlockRenderTypes.setRenderLayer(block, layer);
        });
    }

    @SubscribeEvent
    public static void registerVisualizers(FMLClientSetupEvent event) {
        SimpleBlockEntityVisualizer.builder(ModBlocks.TIERED_SHAFT.get())
                .factory(TieredShaftVisual::create)
                .skipVanillaRender(be -> VisualizationManager.supportsVisualization(be.getLevel()))
                .apply();

        SimpleBlockEntityVisualizer.builder(ModBlocks.TIERED_POWERED_SHAFT.get())
                .factory(TieredPoweredShaftVisual::create)
                .skipVanillaRender(be -> VisualizationManager.supportsVisualization(be.getLevel()))
                .apply();

        SimpleBlockEntityVisualizer.builder(ModBlocks.TIERED_COGWHEEL.get())
                .factory(TieredCogwheelVisual::create)
                .skipVanillaRender(be -> VisualizationManager.supportsVisualization(be.getLevel()))
                .apply();

        SimpleBlockEntityVisualizer.builder(ModBlocks.TIERED_GEARBOX.get())
                .factory(TieredGearboxVisual::create)
                .skipVanillaRender(be -> VisualizationManager.supportsVisualization(be.getLevel()))
                .apply();

        TieredKineticStats kineticStats = new TieredKineticStats();
        ModBlocks.SHAFT_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.COGWHEEL_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.LARGE_COGWHEEL_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.GEARBOX_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.ENCASED_SHAFT_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.ENCASED_COGWHEEL_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.ENCASED_LARGE_COGWHEEL_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.CLUTCH_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.GEARSHIFT_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.CHAIN_DRIVE_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.CHAIN_GEARSHIFT_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
        ModBlocks.SPEED_CONTROLLER_ITEMS.forEach(item -> TooltipModifier.REGISTRY.register(item, kineticStats));
    }

    @org.jetbrains.annotations.Nullable
    private static Model safePartial(PartialModel partial) {
        try {
            return Models.partial(partial);
        } catch (Exception e) {
            return null;
        }
    }

    static Tier resolveTier(net.minecraft.world.level.block.state.BlockState state) {
        Block block = state.getBlock();
        if (block instanceof TieredShaftBlock shaft) return shaft.getTier();
        if (block instanceof TieredEncasedShaftBlock encased) return encased.getTier();
        if (block instanceof TieredCogwheelBlock cog) return cog.getTier();
        if (block instanceof TieredEncasedCogwheelBlock encasedCog) return encasedCog.getTier();
        return null;
    }

    public static class TieredPoweredShaftVisual
            extends SingleAxisRotatingVisual<TieredPoweredShaftBlockEntity> {
        private final Tier tier;

        public static BlockEntityVisual<TieredPoweredShaftBlockEntity> create(VisualizationContext context,
                TieredPoweredShaftBlockEntity blockEntity, float partialTick) {
            Tier tier = blockEntity.getTier();
            if (tier == null) return null;
            Model model = safePartial(AllTieredPartialModels.forTier(tier).POWERED_SHAFT);
            if (model == null) return null;
            return new TieredPoweredShaftVisual(context, blockEntity, partialTick, model, tier);
        }

        private TieredPoweredShaftVisual(VisualizationContext context,
                TieredPoweredShaftBlockEntity blockEntity, float partialTick, Model model, Tier tier) {
            super(context, blockEntity, partialTick, model);
            this.tier = tier;
            applyTierColor();
        }

        private void applyTierColor() {
            rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "powered_shaft", tier.getRenderedShaftColor())));
            rotatingModel.setChanged();
        }

        @Override
        public void update(float pt) {
            super.update(pt);
            applyTierColor();
        }

        @Override
        public void tick(Context context) {
            super.tick(context);
            applyTierColor();
        }
    }

    public static class TieredShaftVisual {
        public static BlockEntityVisual<TieredShaftBlockEntity> create(VisualizationContext context, TieredShaftBlockEntity blockEntity, float partialTick) {
            Block block = blockEntity.getBlockState().getBlock();
            if (block instanceof TieredEncasedShaftBlock) {
                BlockEntityVisual<TieredShaftBlockEntity> visual = EncasedShaftVisual.tryCreate(context, blockEntity, partialTick);
                if (visual != null) return visual;
            }
            return PlainShaftVisual.tryCreate(context, blockEntity, partialTick);
        }

        public static class PlainShaftVisual extends SingleAxisRotatingVisual<TieredShaftBlockEntity> {
            private final Tier tier;

            public static BlockEntityVisual<TieredShaftBlockEntity> tryCreate(VisualizationContext context, TieredShaftBlockEntity blockEntity, float partialTick) {
                Tier tier = ((TieredShaftBlock) blockEntity.getBlockState().getBlock()).getTier();
                Model model = safePartial(AllTieredPartialModels.forTier(tier).SHAFT);
                if (model == null) return null;
                return new PlainShaftVisual(context, blockEntity, partialTick, model);
            }

            private PlainShaftVisual(VisualizationContext context, TieredShaftBlockEntity blockEntity, float partialTick, Model model) {
                super(context, blockEntity, partialTick, model);
                this.tier = ((TieredShaftBlock) blockEntity.getBlockState().getBlock()).getTier();
                applyTierColor();
            }

            private void applyTierColor() {
                rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "shaft", tier.getRenderedShaftColor())));
                rotatingModel.setChanged();
            }

            @Override
            public void update(float pt) {
                super.update(pt);
                applyTierColor();
            }

            @Override
            public void tick(Context context) {
                super.tick(context);
                applyTierColor();
            }
        }

        public static class EncasedShaftVisual extends SingleAxisRotatingVisual<TieredShaftBlockEntity> {
            private final Tier tier;

            public static BlockEntityVisual<TieredShaftBlockEntity> tryCreate(VisualizationContext context, TieredShaftBlockEntity blockEntity, float partialTick) {
                Model model = safePartial(getEncasedShaftPartial(blockEntity));
                if (model == null) return null;
                return new EncasedShaftVisual(context, blockEntity, partialTick, model);
            }

            private EncasedShaftVisual(VisualizationContext context, TieredShaftBlockEntity blockEntity, float partialTick, Model model) {
                super(context, blockEntity, partialTick, model);
                this.tier = resolveTier(blockState);
                applyTierColor();
            }

            private static PartialModel getEncasedShaftPartial(TieredShaftBlockEntity be) {
                Block block = be.getBlockState().getBlock();
                if (!(block instanceof TieredEncasedShaftBlock encased)) return AllPartialModels.SHAFT;
                AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(encased.getTier());
                return partials.SHAFT;
            }

            private void applyTierColor() {
                if (tier != null) {
                    rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "shaft", tier.getRenderedShaftColor())));
                    rotatingModel.setChanged();
                }
            }

            @Override
            public void update(float pt) {
                super.update(pt);
                applyTierColor();
            }

            @Override
            public void tick(Context context) {
                super.tick(context);
                applyTierColor();
            }
        }
    }

    public static class TieredCogwheelVisual {
        public static BlockEntityVisual<TieredCogwheelBlockEntity> create(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
            Block block = blockEntity.getBlockState().getBlock();
            if (block instanceof TieredEncasedCogwheelBlock) {
                BlockEntityVisual<TieredCogwheelBlockEntity> visual = TieredEncasedCogVisual.create(context, blockEntity, partialTick);
                if (visual != null) return visual;
            }
            return TieredPlainCogVisual.tryCreate(context, blockEntity, partialTick);
        }
    }

    public static class TieredPlainCogVisual {
        public static BlockEntityVisual<TieredCogwheelBlockEntity> tryCreate(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
            if (ICogWheel.isLargeCog(blockEntity.getBlockState())) {
                return LargeCogVisual.tryCreate(context, blockEntity, partialTick);
            } else {
                return SmallCogVisual.tryCreate(context, blockEntity, partialTick);
            }
        }

        public static class SmallCogVisual extends SingleAxisRotatingVisual<TieredCogwheelBlockEntity> {
            protected final RotatingInstance additionalShaft;
            private final Tier tier;

            public static BlockEntityVisual<TieredCogwheelBlockEntity> tryCreate(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
                Tier tier = ((TieredCogwheelBlock) blockEntity.getBlockState().getBlock()).getTier();
                Model shaftless = safePartial(AllTieredPartialModels.forTier(tier).COGWHEEL_SHAFTLESS);
                if (shaftless == null) return null;
                Model shaft = safePartial(AllTieredPartialModels.forTier(tier).COGWHEEL_SHAFT);
                if (shaft == null) return null;
                return new SmallCogVisual(context, blockEntity, partialTick, shaftless, shaft, tier);
            }

            private SmallCogVisual(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick, Model shaftless, Model shaft, Tier tier) {
                super(context, blockEntity, partialTick, shaftless);

                this.tier = tier;
                Direction.Axis axis = KineticBlockEntityVisual.rotationAxis(blockEntity.getBlockState());
                additionalShaft = instancerProvider().instancer(AllInstanceTypes.ROTATING, shaft)
                        .createInstance();

                additionalShaft.rotateToFace(axis)
                        .setup(blockEntity)
                        .setRotationOffset(BracketedKineticBlockEntityRenderer.getShaftAngleOffset(axis, pos))
                        .setPosition(getVisualPosition())
                        .setChanged();

                applyTierColor();
            }

            private void applyTierColor() {
                rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "cogwheel_shaftless", tier.getRenderedCogwheelColor())));
                rotatingModel.setChanged();
                additionalShaft.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "cogwheel_shaft", tier.getRenderedShaftColor())));
                additionalShaft.setChanged();
            }

            @Override
            public void update(float pt) {
                super.update(pt);
                additionalShaft.setup(blockEntity)
                        .setRotationOffset(BracketedKineticBlockEntityRenderer.getShaftAngleOffset(rotationAxis(), pos))
                        .setChanged();
                applyTierColor();
            }

            @Override
            public void tick(Context context) {
                super.tick(context);
                applyTierColor();
            }

            @Override
            public void updateLight(float partialTick) {
                super.updateLight(partialTick);
                relight(additionalShaft);
            }

            @Override
            protected void _delete() {
                super._delete();
                additionalShaft.delete();
            }

            @Override
            public void collectCrumblingInstances(Consumer<Instance> consumer) {
                super.collectCrumblingInstances(consumer);
                consumer.accept(additionalShaft);
            }
        }

        public static class LargeCogVisual extends SingleAxisRotatingVisual<TieredCogwheelBlockEntity> {
            protected final RotatingInstance additionalShaft;
            private final Tier tier;

            public static BlockEntityVisual<TieredCogwheelBlockEntity> tryCreate(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
                Tier tier = ((TieredCogwheelBlock) blockEntity.getBlockState().getBlock()).getTier();
                Model shaftless = safePartial(AllTieredPartialModels.forTier(tier).LARGE_COGWHEEL_SHAFTLESS);
                if (shaftless == null) return null;
                Model shaft = safePartial(AllTieredPartialModels.forTier(tier).COGWHEEL_SHAFT);
                if (shaft == null) return null;
                return new LargeCogVisual(context, blockEntity, partialTick, shaftless, shaft, tier);
            }

            private LargeCogVisual(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick, Model shaftless, Model shaft, Tier tier) {
                super(context, blockEntity, partialTick, shaftless);

                this.tier = tier;
                Direction.Axis axis = KineticBlockEntityVisual.rotationAxis(blockEntity.getBlockState());
                additionalShaft = instancerProvider().instancer(AllInstanceTypes.ROTATING, shaft)
                        .createInstance();

                additionalShaft.rotateToFace(axis)
                        .setup(blockEntity)
                        .setRotationOffset(BracketedKineticBlockEntityRenderer.getShaftAngleOffset(axis, pos))
                        .setPosition(getVisualPosition())
                        .setChanged();

                applyTierColor();
            }

            private void applyTierColor() {
                rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "large_cogwheel_shaftless", tier.getRenderedCogwheelColor())));
                rotatingModel.setChanged();
                additionalShaft.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "cogwheel_shaft", tier.getRenderedShaftColor())));
                additionalShaft.setChanged();
            }

            @Override
            public void update(float pt) {
                super.update(pt);
                additionalShaft.setup(blockEntity)
                        .setRotationOffset(BracketedKineticBlockEntityRenderer.getShaftAngleOffset(rotationAxis(), pos))
                        .setChanged();
                applyTierColor();
            }

            @Override
            public void tick(Context context) {
                super.tick(context);
                applyTierColor();
            }

            @Override
            public void updateLight(float partialTick) {
                super.updateLight(partialTick);
                relight(additionalShaft);
            }

            @Override
            protected void _delete() {
                super._delete();
                additionalShaft.delete();
            }

            @Override
            public void collectCrumblingInstances(Consumer<Instance> consumer) {
                super.collectCrumblingInstances(consumer);
                consumer.accept(additionalShaft);
            }
        }
    }

    public static class TieredEncasedCogVisual {
        public static BlockEntityVisual<TieredCogwheelBlockEntity> create(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
            if (ICogWheel.isLargeCog(blockEntity.getBlockState())) {
                return LargeEncasedCogVisual.tryCreate(context, blockEntity, partialTick);
            } else {
                return SmallEncasedCogVisual.tryCreate(context, blockEntity, partialTick);
            }
        }

        public static class SmallEncasedCogVisual extends SingleAxisRotatingVisual<TieredCogwheelBlockEntity> {
            private final Tier tier;
            @org.jetbrains.annotations.Nullable
            protected final RotatingInstance rotatingTopShaft;
            @org.jetbrains.annotations.Nullable
            protected final RotatingInstance rotatingBottomShaft;

            public static BlockEntityVisual<TieredCogwheelBlockEntity> tryCreate(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
                Tier tier = resolveTier(blockEntity.getBlockState());
                if (tier == null) return null;
                Model shaftless = safePartial(getEncasedCogwheelShaftlessPartial(blockEntity));
                if (shaftless == null) return null;
                Model shaftHalf = safePartial(AllTieredPartialModels.forTier(tier).SHAFT_HALF);
                if (shaftHalf == null) return null;
                return new SmallEncasedCogVisual(context, blockEntity, partialTick, shaftless, shaftHalf);
            }

            private SmallEncasedCogVisual(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick, Model shaftless, Model shaftHalf) {
                super(context, blockEntity, partialTick, shaftless);

                Block block = blockEntity.getBlockState().getBlock();
                this.tier = resolveTier(blockEntity.getBlockState());

                RotatingInstance topShaft = null;
                RotatingInstance bottomShaft = null;

                if (block instanceof TieredEncasedCogwheelBlock encased) {
                    for (Direction d : Iterate.directionsInAxis(rotationAxis())) {
                        if (!encased.hasShaftTowards(blockEntity.getLevel(), blockEntity.getBlockPos(), blockEntity.getBlockState(), d))
                            continue;
                        RotatingInstance instance = instancerProvider().instancer(AllInstanceTypes.ROTATING, shaftHalf)
                                .createInstance();
                        instance.setup(blockEntity)
                                .setPosition(getVisualPosition())
                                .rotateToFace(Direction.SOUTH, d)
                                .setChanged();

                        if (d.getAxisDirection() == AxisDirection.POSITIVE) {
                            topShaft = instance;
                        } else {
                            bottomShaft = instance;
                        }
                    }
                }

                this.rotatingTopShaft = topShaft;
                this.rotatingBottomShaft = bottomShaft;
                applyTierColor();
            }

            private static PartialModel getEncasedCogwheelShaftlessPartial(TieredCogwheelBlockEntity be) {
                Block block = be.getBlockState().getBlock();
                if (!(block instanceof TieredEncasedCogwheelBlock encased)) return AllPartialModels.SHAFTLESS_COGWHEEL;
                AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(encased.getTier());
                return partials.COGWHEEL_SHAFTLESS;
            }

            private void applyTierColor() {
                if (tier != null) {
                    rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "cogwheel_shaftless", tier.getRenderedCogwheelColor())));
                    rotatingModel.setChanged();
                    if (rotatingTopShaft != null) {
                        rotatingTopShaft.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "shaft_half", tier.getRenderedShaftColor())));
                        rotatingTopShaft.setChanged();
                    }
                    if (rotatingBottomShaft != null) {
                        rotatingBottomShaft.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "shaft_half", tier.getRenderedShaftColor())));
                        rotatingBottomShaft.setChanged();
                    }
                }
            }

            @Override
            public void update(float pt) {
                super.update(pt);
                if (rotatingTopShaft != null) rotatingTopShaft.setup(blockEntity).setChanged();
                if (rotatingBottomShaft != null) rotatingBottomShaft.setup(blockEntity).setChanged();
                applyTierColor();
            }

            @Override
            public void tick(Context context) {
                super.tick(context);
                applyTierColor();
            }

            @Override
            public void updateLight(float partialTick) {
                super.updateLight(partialTick);
                relight(rotatingTopShaft, rotatingBottomShaft);
            }

            @Override
            protected void _delete() {
                super._delete();
                if (rotatingTopShaft != null) rotatingTopShaft.delete();
                if (rotatingBottomShaft != null) rotatingBottomShaft.delete();
            }

            @Override
            public void collectCrumblingInstances(Consumer<Instance> consumer) {
                super.collectCrumblingInstances(consumer);
                consumer.accept(rotatingTopShaft);
                consumer.accept(rotatingBottomShaft);
            }
        }

        public static class LargeEncasedCogVisual extends SingleAxisRotatingVisual<TieredCogwheelBlockEntity> {
            private final Tier tier;
            @org.jetbrains.annotations.Nullable
            protected final RotatingInstance rotatingTopShaft;
            @org.jetbrains.annotations.Nullable
            protected final RotatingInstance rotatingBottomShaft;

            public static BlockEntityVisual<TieredCogwheelBlockEntity> tryCreate(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick) {
                Tier tier = resolveTier(blockEntity.getBlockState());
                if (tier == null) return null;
                Model shaftless = safePartial(getEncasedLargeCogwheelShaftlessPartial(blockEntity));
                if (shaftless == null) return null;
                Model shaftHalf = safePartial(AllTieredPartialModels.forTier(tier).SHAFT_HALF);
                if (shaftHalf == null) return null;
                return new LargeEncasedCogVisual(context, blockEntity, partialTick, shaftless, shaftHalf);
            }

            private LargeEncasedCogVisual(VisualizationContext context, TieredCogwheelBlockEntity blockEntity, float partialTick, Model shaftless, Model shaftHalf) {
                super(context, blockEntity, partialTick, shaftless);

                Block block = blockEntity.getBlockState().getBlock();
                this.tier = resolveTier(blockEntity.getBlockState());

                RotatingInstance topShaft = null;
                RotatingInstance bottomShaft = null;

                if (block instanceof TieredEncasedCogwheelBlock encased) {
                    for (Direction d : Iterate.directionsInAxis(rotationAxis())) {
                        if (!encased.hasShaftTowards(blockEntity.getLevel(), blockEntity.getBlockPos(), blockEntity.getBlockState(), d))
                            continue;
                        RotatingInstance instance = instancerProvider().instancer(AllInstanceTypes.ROTATING, shaftHalf)
                                .createInstance();
                        instance.setup(blockEntity)
                                .setPosition(getVisualPosition())
                                .rotateToFace(Direction.SOUTH, d)
                                .setChanged();

                        if (encased.isLargeCog()) {
                            instance.setRotationOffset(BracketedKineticBlockEntityRenderer.getShaftAngleOffset(rotationAxis(), pos));
                        }

                        if (d.getAxisDirection() == AxisDirection.POSITIVE) {
                            topShaft = instance;
                        } else {
                            bottomShaft = instance;
                        }
                    }
                }

                this.rotatingTopShaft = topShaft;
                this.rotatingBottomShaft = bottomShaft;
                applyTierColor();
            }

            private static PartialModel getEncasedLargeCogwheelShaftlessPartial(TieredCogwheelBlockEntity be) {
                Block block = be.getBlockState().getBlock();
                if (!(block instanceof TieredEncasedCogwheelBlock encased)) return AllPartialModels.SHAFTLESS_LARGE_COGWHEEL;
                AllTieredPartialModels.TieredPartials partials = AllTieredPartialModels.forTier(encased.getTier());
                return partials.LARGE_COGWHEEL_SHAFTLESS;
            }

            private void applyTierColor() {
                if (tier != null) {
                    rotatingModel.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "large_cogwheel_shaftless", tier.getRenderedCogwheelColor())));
                    rotatingModel.setChanged();
                    if (rotatingTopShaft != null) {
                        rotatingTopShaft.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "shaft_half", tier.getRenderedShaftColor())));
                        rotatingTopShaft.setChanged();
                    }
                    if (rotatingBottomShaft != null) {
                        rotatingBottomShaft.setColor(AttachedTierVisuals.getRenderedColor(blockEntity, PartRendering.color(blockEntity, tier, "shaft_half", tier.getRenderedShaftColor())));
                        rotatingBottomShaft.setChanged();
                    }
                }
            }

            @Override
            public void update(float pt) {
                super.update(pt);
                if (rotatingTopShaft != null) rotatingTopShaft.setup(blockEntity).setChanged();
                if (rotatingBottomShaft != null) rotatingBottomShaft.setup(blockEntity).setChanged();
                applyTierColor();
            }

            @Override
            public void tick(Context context) {
                super.tick(context);
                applyTierColor();
            }

            @Override
            public void updateLight(float partialTick) {
                super.updateLight(partialTick);
                relight(rotatingTopShaft, rotatingBottomShaft);
            }

            @Override
            protected void _delete() {
                super._delete();
                if (rotatingTopShaft != null) rotatingTopShaft.delete();
                if (rotatingBottomShaft != null) rotatingBottomShaft.delete();
            }

            @Override
            public void collectCrumblingInstances(Consumer<Instance> consumer) {
                super.collectCrumblingInstances(consumer);
                consumer.accept(rotatingTopShaft);
                consumer.accept(rotatingBottomShaft);
            }
        }
    }
}
