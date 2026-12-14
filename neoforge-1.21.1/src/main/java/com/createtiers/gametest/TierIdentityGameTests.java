package com.createtiers.gametest;

import com.createtiers.CreateTiers;
import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.content.kinetics.TieredShaftBlock;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.createtiers.foundation.utility.BeltPulleySourcePolicy;
import com.createtiers.foundation.utility.TierSchematicRequirements;
import com.createtiers.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlicer;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.utility.BlockHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Objects;

@GameTestHolder(CreateTiers.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TierIdentityGameTests {
    private TierIdentityGameTests() {}

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 3000)
    public static void schematicsRequireAndRestorePaidAttachedTier(GameTestHelper helper) {
        Tier tier = GameTestSupport.ensureAttachmentTier();
        List<BlockState> states = List.of(AllBlocks.SHAFT.getDefaultState(),
                AllBlocks.ROTATION_SPEED_CONTROLLER.getDefaultState());
        for (int i = 0; i < states.size(); i++) {
            BlockState state = states.get(i);
            BlockPos pos = helper.absolutePos(new BlockPos(1 + 3 * i, 1, 1));
            KineticBlockEntity kinetic = placeAttached(helper, pos, state, tier);
            ItemStack plain = state.getBlock().asItem().getDefaultInstance();
            ItemStack paid = TierUpgradeItemData.upgradedCopy(plain, tier);
            ItemRequirement requirement = ItemRequirement.of(state, kinetic);
            assertPaidRequirement(helper, requirement, plain, paid);
            CompoundTag saved = BlockHelper.prepareBlockEntityData(helper.getLevel(), state, kinetic);
            if (saved == null || !TierRegistry.getId(tier).toString().equals(saved.getString("CreateTiersTier")))
                helper.fail("Create's actual safe schematic path erased an authorized attached tier");
            BlockPos target = pos.south(3);
            BlockHelper.placeSchematicBlock(helper.getLevel(), state, target, paid, saved);
            assertTier(helper, helper.getLevel().getBlockEntity(target), tier);
            ((IAttachedTierBlockEntity) kinetic).clearAttachedTier();
            ItemRequirement plainRequirement = ItemRequirement.of(state, kinetic);
            if (plainRequirement.getRequiredItems().stream().anyMatch(r -> r.matches(paid)))
                helper.fail("An untiered blueprint can silently consume an upgraded input");
            helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            helper.getLevel().setBlock(target, Blocks.AIR.defaultBlockState(), 3);
        }
        SchematicCannonGameTestSupport.run(helper, tier, intrinsicShaft().asItem().getDefaultInstance());
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 40)
    public static void transformedDropsUseTheSourceItemType(GameTestHelper helper) {
        Tier tier = GameTestSupport.ensureAttachmentTier();
        List<BlockState> sources = List.of(AllBlocks.SHAFT.getDefaultState(), AllBlocks.SHAFT.getDefaultState(),
                AllBlocks.SHAFT.getDefaultState(), AllBlocks.COGWHEEL.getDefaultState(),
                AllBlocks.LARGE_COGWHEEL.getDefaultState());
        List<BlockState> targets = List.of(AllBlocks.ANDESITE_ENCASED_SHAFT.getDefaultState(),
                AllBlocks.POWERED_SHAFT.getDefaultState(), AllBlocks.METAL_GIRDER_ENCASED_SHAFT.getDefaultState(),
                AllBlocks.ANDESITE_ENCASED_COGWHEEL.getDefaultState(),
                AllBlocks.BRASS_ENCASED_LARGE_COGWHEEL.getDefaultState());
        for (int i = 0; i < targets.size(); i++) {
            BlockPos pos = helper.absolutePos(new BlockPos(1 + i, 1, 1));
            placeAttached(helper, pos, sources.get(i), tier);
            KineticBlockEntity.switchToBlockState(helper.getLevel(), pos, targets.get(i));
            BlockEntity entity = helper.getLevel().getBlockEntity(pos);
            assertTier(helper, entity, tier);
            Item sourceItem = sources.get(i).getBlock().asItem();
            for (List<ItemStack> drops : List.of(Block.getDrops(targets.get(i), helper.getLevel(), pos, entity),
                    Block.getDrops(targets.get(i), helper.getLevel(), pos, entity, survival(helper),
                            new ItemStack(Items.DIAMOND_PICKAXE)))) {
                ItemStack drop = drops.stream().filter(s -> s.is(sourceItem)).findFirst().orElse(ItemStack.EMPTY);
                if (drop.getCount() != 1 || !tier.equals(TierUpgradeItemData.getTier(drop)))
                    helper.fail("Transformed direct mining erased the source tier or changed quantity");
                BlockPos restored = pos.south(4);
                helper.getLevel().setBlock(restored, sources.get(i), 3);
                if (!BlockItem.updateCustomBlockEntityTag(helper.getLevel(), null, restored, drop))
                    helper.fail("Transformed drop retained the replacement BE type instead of the source item type");
                assertTier(helper, helper.getLevel().getBlockEntity(restored), tier);
                helper.getLevel().setBlock(restored, Blocks.AIR.defaultBlockState(), 3);
            }
            ItemRequirement requirement = ItemRequirement.of(targets.get(i), entity);
            // Powered shafts are explicitly non-printable in Create; do not make them free to print.
            if (!requirement.isInvalid()) assertPaidRequirement(helper, requirement,
                    new ItemStack(sourceItem), TierUpgradeItemData.upgradedCopy(new ItemStack(sourceItem), tier));
        }
        GameTestSupport.succeed(helper, "transformed-tier-source-drops-and-replacement");
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 40)
    public static void gearboxAliasesRetainTheirRegisteredTier(GameTestHelper helper) {
        for (int mode = 0; mode < 3; mode++) {
            Tier tier = registerAliasTier("gametest_gearbox_alias_" + mode,
                    mode != 0, mode != 1);
            Item input = mode == 0 ? AllItems.VERTICAL_GEARBOX.get() : AllBlocks.GEARBOX.get().asItem();
            for (Direction.Axis axis : Direction.Axis.values()) {
                BlockPos pos = helper.absolutePos(new BlockPos(1 + mode * 2, 1, 1 + axis.ordinal() * 2));
                BlockState state = AllBlocks.GEARBOX.getDefaultState().setValue(BlockStateProperties.AXIS, axis);
                helper.getLevel().setBlock(pos, state, 3);
                ItemStack paid = TierUpgradeItemData.upgradedCopy(new ItemStack(input), tier);
                if (!BlockItem.updateCustomBlockEntityTag(helper.getLevel(), null, pos, paid))
                    helper.fail("Accepted gearbox alias cannot apply its tier at placement");
                BlockEntity entity = helper.getLevel().getBlockEntity(pos);
                assertTier(helper, entity, tier);
                ItemRequirement requirement = ItemRequirement.of(state, entity);
                assertPaidRequirement(helper, requirement, new ItemStack(input), paid);
                List<ItemStack> drops = Block.getDrops(state, helper.getLevel(), pos, entity);
                if (drops.size() != 1 || drops.get(0).getCount() != 1
                        || !tier.equals(TierUpgradeItemData.getTier(drops.get(0))))
                    helper.fail("Axis-selected gearbox alias lost its authorized tier");
                Direction.Axis rotated = axis == Direction.Axis.Y ? Direction.Axis.X : Direction.Axis.Y;
                KineticBlockEntity.switchToBlockState(helper.getLevel(), pos, state.setValue(BlockStateProperties.AXIS, rotated));
                assertTier(helper, helper.getLevel().getBlockEntity(pos), tier);
            }
        }
        GameTestSupport.succeed(helper, "gearbox-upgrade-aliases-all-axes");
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 60)
    public static void beltExtensionMovesAttachedAndIntrinsicSourcesBothWays(GameTestHelper helper) {
        Tier tier = GameTestSupport.ensureAttachmentTier();
        ItemStack attached = TierUpgradeItemData.upgradedCopy(AllBlocks.SHAFT.asStack(), tier);
        ItemStack intrinsic = intrinsicShaft().asItem().getDefaultInstance();
        // The 7-block-deep structure needs one free cell beyond each endpoint.
        for (int i = 0; i < 4; i++) {
            BlockPos first = helper.absolutePos(new BlockPos(1 + 2 * i, 1, 1));
            BlockPos last = first.south(4);
            ItemStack source = i < 2 ? attached : intrinsic;
            createBelt(helper, first, last, source, source);
        }
        helper.runAfterDelay(3, () -> {
            for (int i = 0; i < 4; i++) {
                BlockPos first = helper.absolutePos(new BlockPos(1 + 2 * i, 1, 1));
                BlockPos pos = i % 2 == 0 ? first : first.south(4);
                BlockState state = helper.getLevel().getBlockState(pos);
                Vec3 vector = BeltHelper.getBeltVector(state);
                double sign = state.getValue(BeltBlock.PART) == BeltPart.END ? 1 : -1;
                BlockPos target = pos.offset(BlockPos.containing(vector.scale(sign)));
                ItemStack expected = i < 2 ? attached : intrinsic;
                if (!sameIdentity(expected, BeltPulleySourcePolicy.sourceStack(helper.getLevel().getBlockEntity(pos))))
                    helper.fail("Belt extension fixture has an incorrect initial source: " + pos);
                if (!helper.getLevel().getBlockState(target).isAir())
                    helper.fail("Belt extension fixture target is obstructed: " + target);
                Player player = survival(helper);
                var result = BeltSlicer.useConnector(state, helper.getLevel(), pos, player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(pos).add(vector.scale(sign * .49)), Direction.UP, pos, false),
                        new BeltSlicer.Feedback());
                if (result != net.minecraft.world.ItemInteractionResult.SUCCESS)
                    helper.fail("Belt extension rejected case " + i + ": " + result);
                assertSource(helper, target, expected);
                assertMiddle(helper, pos);
                if (count(player, attached) != 0 || count(player, intrinsic) != 0)
                    helper.fail("Belt extension refunded a shaft whose identity moved to the new endpoint");
            }
            GameTestSupport.succeed(helper, "belt-extension-all-source-identities-both-directions");
        });
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 60)
    public static void beltMergeRefundsBothActualSources(GameTestHelper helper) {
        Tier tier = GameTestSupport.ensureAttachmentTier();
        ItemStack attached = TierUpgradeItemData.upgradedCopy(AllBlocks.SHAFT.asStack(), tier);
        ItemStack intrinsic = intrinsicShaft().asItem().getDefaultInstance();
        BlockPos first = helper.absolutePos(new BlockPos(2, 1, 1));
        BlockPos joined = first.south(2);
        createBelt(helper, first, joined, AllBlocks.SHAFT.asStack(), attached);
        createBelt(helper, joined.south(), joined.south(3), intrinsic, AllBlocks.SHAFT.asStack());
        helper.runAfterDelay(3, () -> {
            Player player = survival(helper);
            BlockState state = helper.getLevel().getBlockState(joined);
            Vec3 vector = BeltHelper.getBeltVector(state);
            double sign = state.getValue(BeltBlock.PART) == BeltPart.END ? 1 : -1;
            BeltSlicer.useConnector(state, helper.getLevel(), joined, player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(joined).add(vector.scale(sign * .49)), Direction.UP, joined, false),
                    new BeltSlicer.Feedback());
            assertMiddle(helper, joined);
            assertMiddle(helper, joined.south());
            if (count(player, attached) != 1 || count(player, intrinsic) != 1
                    || count(player, AllBlocks.SHAFT.asStack()) != 0)
                helper.fail("Belt merging did not refund exactly the two paid shaft identities");
            GameTestSupport.succeed(helper, "belt-merge-exact-source-refunds");
        });
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 60)
    public static void beltSplitConsumesAndRestoresExactSources(GameTestHelper helper) {
        split(helper, true);
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 60)
    public static void failedBeltSplitRefundsExactSources(GameTestHelper helper) {
        split(helper, false);
    }

    private static void split(GameTestHelper helper, boolean withConnector) {
        Tier tier = GameTestSupport.ensureAttachmentTier();
        ItemStack attached = TierUpgradeItemData.upgradedCopy(AllBlocks.SHAFT.asStack(), tier);
        ItemStack intrinsic = intrinsicShaft().asItem().getDefaultInstance();
        BlockPos first = helper.absolutePos(new BlockPos(2, 1, 1));
        createBelt(helper, first, first.south(6), AllBlocks.SHAFT.asStack(), AllBlocks.SHAFT.asStack());
        helper.runAfterDelay(3, () -> {
            Player player = survival(helper);
            player.getInventory().setItem(0, attached.copy());
            player.getInventory().setItem(1, intrinsic.copy());
            if (withConnector) player.getInventory().setItem(2, AllItems.BELT_CONNECTOR.asStack());
            BlockPos pos = first.south(2);
            BlockState state = helper.getLevel().getBlockState(pos);
            Vec3 vector = BeltHelper.getBeltVector(state);
            BlockPos next = pos.offset(BlockPos.containing(vector));
            BeltSlicer.useWrench(state, helper.getLevel(), pos, player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(pos).add(vector.scale(.25)), Direction.UP, pos, false),
                    new BeltSlicer.Feedback());
            if (withConnector) {
                assertSource(helper, pos, attached);
                assertSource(helper, next, intrinsic);
                if (count(player, attached) != 0 || count(player, intrinsic) != 0
                        || count(player, AllItems.BELT_CONNECTOR.asStack()) != 0)
                    helper.fail("Successful split did not consume exactly its paid inputs");
                GameTestSupport.succeed(helper, "belt-split-exact-source-payment");
            } else {
                assertMiddle(helper, pos);
                assertMiddle(helper, next);
                if (count(player, attached) != 1 || count(player, intrinsic) != 1
                        || count(player, AllBlocks.SHAFT.asStack()) != 0)
                    helper.fail("Incomplete split reconstructed plain refunds or lost a paid source");
                GameTestSupport.succeed(helper, "belt-failed-split-exact-source-refund");
            }
        });
    }

    private static void createBelt(GameTestHelper helper, BlockPos first, BlockPos last, ItemStack start, ItemStack end) {
        placeSource(helper, first, start);
        placeSource(helper, last, end);
        BeltConnectorItem.createBelts(helper.getLevel(), first, last);
    }

    private static void placeSource(GameTestHelper helper, BlockPos pos, ItemStack stack) {
        Block block = ((BlockItem) stack.getItem()).getBlock();
        helper.getLevel().setBlock(pos, block.defaultBlockState().setValue(ShaftBlock.AXIS, Direction.Axis.X), 3);
        Tier tier = TierUpgradeItemData.getTier(stack);
        if (tier != null) ((IAttachedTierBlockEntity) helper.getLevel().getBlockEntity(pos)).setAttachedTier(tier);
    }

    private static KineticBlockEntity placeAttached(GameTestHelper helper, BlockPos pos, BlockState state, Tier tier) {
        GameTestSupport.ensureUpgradeFor(state.getBlock(), tier);
        helper.getLevel().setBlock(pos, state, 3);
        KineticBlockEntity kinetic = (KineticBlockEntity) helper.getLevel().getBlockEntity(pos);
        ((IAttachedTierBlockEntity) kinetic).setAttachedTier(tier);
        return kinetic;
    }

    private static Tier registerAliasTier(String name, boolean regular, boolean vertical) {
        ResourceLocation id = ResourceLocation.tryParse("createtiers:" + name);
        Tier tier = TierRegistry.get(id);
        if (tier == null) {
            TierRegistry.unfreeze();
            try { tier = TierRegistry.register(id, new Tier(name, 1024, 4096)); }
            finally { TierRegistry.freeze(); }
        }
        TierUpgradeRegistry.unfreeze();
        try {
            if (regular && !TierUpgradeRegistry.isRegistered(BuiltInRegistries.ITEM.getKey(AllBlocks.GEARBOX.get().asItem()), id))
                TierUpgradeRegistry.register(BuiltInRegistries.ITEM.getKey(AllBlocks.GEARBOX.get().asItem()), id, false);
            if (vertical && !TierUpgradeRegistry.isRegistered(BuiltInRegistries.ITEM.getKey(AllItems.VERTICAL_GEARBOX.get()), id))
                TierUpgradeRegistry.register(BuiltInRegistries.ITEM.getKey(AllItems.VERTICAL_GEARBOX.get()), id, false);
        } finally { TierUpgradeRegistry.freeze(); }
        return tier;
    }

    private static void assertPaidRequirement(GameTestHelper helper, ItemRequirement requirement, ItemStack plain, ItemStack paid) {
        if (requirement.isInvalid() || requirement.isEmpty()
                || requirement.getRequiredItems().stream().anyMatch(r -> r.matches(plain))
                || requirement.getRequiredItems().stream().noneMatch(r -> r.matches(paid)))
            helper.fail("Schematic material matching disagrees with the paid tier identity");
    }

    private static void assertTier(GameTestHelper helper, BlockEntity entity, Tier tier) {
        if (!(entity instanceof IAttachedTierBlockEntity attached) || !tier.equals(attached.getTier()))
            helper.fail("Placed kinetic lost its authorized tier identity");
    }

    private static void assertSource(GameTestHelper helper, BlockPos pos, ItemStack expected) {
        BlockEntity entity = helper.getLevel().getBlockEntity(pos);
        ItemStack actual = BeltPulleySourcePolicy.sourceStack(entity);
        if (!sameIdentity(expected, actual)) helper.fail("Belt endpoint has the wrong source identity");
        CompoundTag saved = entity.saveWithFullMetadata(helper.getLevel().registryAccess());
        if (!saved.contains("CreateTiersReplacementSourceBlock")) helper.fail("Moved pulley source is not persisted");
        entity.loadWithComponents(saved, helper.getLevel().registryAccess());
        if (!sameIdentity(expected, BeltPulleySourcePolicy.sourceStack(entity)))
            helper.fail("Belt source identity did not survive save/load");
        ItemRequirement requirement = ItemRequirement.of(entity.getBlockState(), entity);
        assertPaidRequirement(helper, requirement, AllBlocks.SHAFT.asStack(), expected);
        if (((BlockItem) expected.getItem()).getBlock() instanceof TieredShaftBlock) {
            ItemRequirement restricted = new ItemRequirement(new ItemRequirement.StackRequirement(
                    AllBlocks.SHAFT.asStack(), ItemRequirement.ItemUseType.CONSUME) {
                @Override
                public boolean matches(ItemStack candidate) { return false; }
            });
            if (!TierSchematicRequirements.preserve(entity.getBlockState(), entity, restricted).isInvalid())
                helper.fail("Intrinsic source replacement discarded an addon's material predicate");
        }
    }

    private static void assertMiddle(GameTestHelper helper, BlockPos pos) {
        BlockState state = helper.getLevel().getBlockState(pos);
        BlockEntity entity = helper.getLevel().getBlockEntity(pos);
        if (!AllBlocks.BELT.has(state) || state.getValue(BeltBlock.PART) != BeltPart.MIDDLE
                || entity instanceof IAttachedTierBlockEntity attached && attached.getTier() != null
                || entity instanceof IReplacementSourceBlockEntity source && source.getCreateTiersReplacementSourceBlockId() != null)
            helper.fail("Middle belt retained a moved/refunded shaft identity");
    }

    private static boolean sameIdentity(ItemStack first, ItemStack second) {
        return first.is(second.getItem()) && Objects.equals(TierUpgradeItemData.getTier(first), TierUpgradeItemData.getTier(second));
    }

    private static int count(Player player, ItemStack expected) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (sameIdentity(stack, expected)) count += stack.getCount();
        }
        return count;
    }

    private static TieredShaftBlock intrinsicShaft() {
        return (TieredShaftBlock) ModBlocks.SHAFTS.stream().filter(TieredShaftBlock.class::isInstance).findFirst().orElseThrow();
    }

    private static Player survival(GameTestHelper helper) { return helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL); }
}
