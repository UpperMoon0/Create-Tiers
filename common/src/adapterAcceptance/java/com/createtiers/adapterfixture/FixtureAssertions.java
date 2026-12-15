package com.createtiers.adapterfixture;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IReplacementSourceBlockEntity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierAddonIntegration;
import com.createtiers.api.TierComponentAdapters;
import com.createtiers.api.TierRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class FixtureAssertions {
    public static final String MOD_ID = "ct_adapter_fixture";

    private FixtureAssertions() {}

    public static ResourceLocation id(String path) { return ResourceLocation.tryParse(MOD_ID + ":" + path); }

    public static void verify(GameTestHelper helper) {
        if (!TierComponentAdapters.isFrozen()) helper.fail("Addon adapters were not finalized");
        Block relay = BuiltInRegistries.BLOCK.get(id("relay"));
        Block shell = BuiltInRegistries.BLOCK.get(id("shell"));
        Block unrelated = BuiltInRegistries.BLOCK.get(id("unrelated"));
        if (TierComponentAdapters.get(relay) == null || TierComponentAdapters.get(shell) == null
                || TierComponentAdapters.get(unrelated) != null)
            helper.fail("Explicit addon adapter lookup did not distinguish adapted and unrelated components");
        if (!TierComponentAdapters.isReplacement(shell.defaultBlockState(), relay)
                || TierComponentAdapters.isReplacement(unrelated.defaultBlockState(), relay))
            helper.fail("Addon replacement identity was not constrained to declared source/destination");

        Tier tier = TierRegistry.get(ResourceLocation.tryParse("createtiers:gametest_native"));
        if (tier == null) helper.fail("Missing fixture tier");
        ItemStack paid = TierUpgradeItemData.upgradedCopy(new ItemStack(relay), tier);
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, relay.defaultBlockState());
        TierAddonIntegration.placed(level, pos, paid);
        assertAttached(helper, level.getBlockEntity(pos), tier);
        TierAddonIntegration.transform(level, pos, () -> level.setBlockAndUpdate(pos, shell.defaultBlockState()));
        var transformed = level.getBlockEntity(pos);
        assertAttached(helper, transformed, tier);
        if (!(transformed instanceof IReplacementSourceBlockEntity provenance)
                || !id("relay").equals(provenance.getCreateTiersReplacementSourceBlockId()))
            helper.fail("Explicit addon transform lost validated source identity");
        var drops = Block.getDrops(shell.defaultBlockState(), level, pos, transformed);
        if (drops.size() != 1 || drops.get(0).getCount() != 1 || !drops.get(0).is(relay.asItem())
                || !tier.equals(TierUpgradeItemData.getTier(drops.get(0))))
            helper.fail("Addon-authored loot did not preserve exactly one authorized source item: " + drops);

        TierAddonIntegration.transform(level, pos, () -> level.setBlockAndUpdate(pos, relay.defaultBlockState()));
        assertAttached(helper, level.getBlockEntity(pos), tier);
        TierAddonIntegration.transform(level, pos, () -> level.setBlockAndUpdate(pos, unrelated.defaultBlockState()));
        if (level.getBlockEntity(pos) instanceof IAttachedTierBlockEntity attached && attached.getAttachedTier() != null)
            helper.fail("Undeclared addon transform granted a tier");
        System.out.println("CT_ADDON_ACCEPTANCE_PASS:explicit-adapter");
        helper.succeed();
    }

    private static void assertAttached(GameTestHelper helper, BlockEntity be, Tier tier) {
        if (!(be instanceof IAttachedTierBlockEntity attached) || !tier.equals(attached.getAttachedTier()))
            helper.fail("Addon component did not retain its authorized tier");
    }
}
