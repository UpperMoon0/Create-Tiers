package com.createtiers.gametest;

import com.createtiers.CreateTiers;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierUpgradeRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.simibubi.create.AllBlocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;

/** Assertions against the real startup registries, not only the declaration parser. */
public final class TierComponentRegistrationAssertions {
    private TierComponentRegistrationAssertions() {}

    public static void verify(GameTestHelper helper) {
        var attachedId = CreateTiers.asResource("gametest_attached_only");
        var attached = TierRegistry.get(attachedId);
        if (attached == null || !attached.isSpecialized() || !attached.getComponents().isEmpty())
            helper.fail("Specialized attached-only startup declaration was not applied");
        for (String block : new String[]{"shaft", "powered_shaft", "cogwheel", "large_cogwheel",
                "gearbox", "clutch", "rotation_speed_controller", "metal_girder_encased_shaft"})
            block(helper, block, "gametest_attached_only", false);
        var source = AllBlocks.SHAFT.get().asItem();
        if (!TierUpgradeRegistry.isRegistered(BuiltInRegistries.ITEM.getKey(source), attachedId))
            helper.fail("Attached-only tier lost independent item authorization");
        var upgraded = TierUpgradeItemData.upgradedCopy(new ItemStack(source), attached);
        if (!attached.equals(TierUpgradeItemData.getTier(upgraded)))
            helper.fail("Attached-only tier did not round-trip as an ordinary upgraded item");

        block(helper, "shaft", "gametest_shaft_only", true);
        block(helper, "powered_shaft", "gametest_shaft_only", true);
        block(helper, "metal_girder_encased_shaft", "gametest_shaft_only", true);
        block(helper, "cogwheel", "gametest_shaft_only", false);
        block(helper, "gearbox", "gametest_shaft_only", false);
        block(helper, "cogwheel", "gametest_cog_only", true);
        block(helper, "large_cogwheel", "gametest_cog_only", true);
        block(helper, "shaft", "gametest_cog_only", false);
        block(helper, "gearbox", "gametest_controls_only", true);
        block(helper, "clutch", "gametest_controls_only", true);
        block(helper, "encased_chain_drive", "gametest_controls_only", true);
        block(helper, "adjustable_chain_gearshift", "gametest_controls_only", true);
        block(helper, "rotation_speed_controller", "gametest_controls_only", true);
        block(helper, "shaft", "gametest_controls_only", false);
        block(helper, "cogwheel", "gametest_controls_only", false);
        if (!BuiltInRegistries.ITEM.containsKey(CreateTiers.asResource("vertical_gearbox_gametest_controls_only")))
            helper.fail("Selected gearbox family lost vertical item alias");
    }

    private static void block(GameTestHelper helper, String family, String tier, boolean expected) {
        var id = CreateTiers.asResource(family + "_" + tier);
        if (BuiltInRegistries.BLOCK.containsKey(id) != expected)
            helper.fail("Incorrect generated component presence for " + id);
        boolean hasItem = expected && !family.equals("powered_shaft") && !family.equals("metal_girder_encased_shaft");
        if (BuiltInRegistries.ITEM.containsKey(id) != hasItem)
            helper.fail("Incorrect generated item presence for " + id);
    }
}
