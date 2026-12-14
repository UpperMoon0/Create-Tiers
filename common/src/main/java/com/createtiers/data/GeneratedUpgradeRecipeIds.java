package com.createtiers.data;

import net.minecraft.resources.ResourceLocation;

/** Stable generated recipe paths shared by both loader-specific server packs. */
final class GeneratedUpgradeRecipeIds {
    private GeneratedUpgradeRecipeIds() {}

    static String path(ResourceLocation tier, ResourceLocation item) {
        if (tier.getPath().indexOf('/') < 0 && item.getPath().indexOf('/') < 0) {
            return "tier_upgrade/" + tier.getNamespace() + "/" + tier.getPath() + "/"
                    + item.getNamespace() + "/" + item.getPath();
        }
        // A separate root cannot collide with legacy IDs. Escape '_' before '/'
        // so the four components remain independently and uniquely decodable.
        return "tier_upgrade_nested/" + tier.getNamespace() + "/" + escape(tier.getPath()) + "/"
                + item.getNamespace() + "/" + escape(item.getPath());
    }

    private static String escape(String path) {
        return path.replace("_", "_u").replace("/", "_s");
    }
}
