package com.createtiers.data;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GeneratedUpgradeRecipeIdsTest {
    private static String path(String tier, String item) {
        return GeneratedUpgradeRecipeIds.path(ResourceLocation.tryParse(tier), ResourceLocation.tryParse(item));
    }

    @Test
    void legacyOrdinaryIdsRemainStable() {
        assertEquals("tier_upgrade/createtiers/basic/create/shaft", path("createtiers:basic", "create:shaft"));
    }

    @Test
    void nestedTierAndItemPathsCannotCollide() {
        assertNotEquals(path("createtiers:a", "b:c/d"), path("createtiers:a/b", "c:d"));
        assertNotEquals(path("pack:a/b", "c:x/y"), path("pack:a_sb", "c:x/y"));
        assertEquals("tier_upgrade_nested/pack/a_sb/c/x_sy", path("pack:a/b", "c:x/y"));
        assertEquals("tier_upgrade_nested/pack/a_usb/c/x_sy", path("pack:a_sb", "c:x/y"));
    }
}
