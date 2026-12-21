package com.createtiers;

import com.createtiers.api.Tier;
import com.createtiers.api.TierUpgradeRegistry.Registration;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.TreeSet;
import java.util.function.Function;

/** Stable Forge login identity. Resource packs and presentation choices stay client-local. */
final class TierRegistryProtocol {
    private TierRegistryProtocol() {}

    static String version(Collection<ResourceLocation> ids, Function<ResourceLocation, Tier> lookup,
                          Collection<Registration> upgrades) {
        return version(ids, lookup, upgrades, com.createtiers.api.AddonRegistration.generatedTiers());
    }

    static String version(Collection<ResourceLocation> ids, Function<ResourceLocation, Tier> lookup,
                          Collection<Registration> upgrades, java.util.Map<ResourceLocation, ResourceLocation> families) {
        // Resource paths and validated tier names cannot contain field or line separators.
        var rows = new TreeSet<String>();
        for (var id : ids) {
            var tier = lookup.apply(id);
            rows.add("tier|" + id + "|" + tier.getName() + "|" + tier.getMaxRPM() + "|" + tier.getMaxSU()
                    + "|" + tier.isSpecialized() + "|" + new TreeSet<>(tier.getComponents()));
        }
        families.forEach((id, tier) ->
                rows.add("family|" + id + "|" + tier));
        for (var upgrade : upgrades)
            rows.add("item|" + upgrade.itemId() + "|" + upgrade.tierId() + "|" + upgrade.defaultRecipe());
        for (var p : com.createtiers.api.Transmission.all())
            rows.add("transmission|" + p.name() + "|" + p.input().getName() + "|" + p.output().getName()
                    + "|" + p.ratio() + "|" + p.maxTransferSU() + "|" + p.efficiency() + "|" + p.allowReverse()
                    + "|" + p.trip() + "|" + p.autoRestart() + "|" + p.redstoneControl() + "|" + p.defaultRecipe()
                    + "|" + p.generated());
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String row : rows) digest.update((row + "\n").getBytes(StandardCharsets.UTF_8));
            return "1-" + HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
