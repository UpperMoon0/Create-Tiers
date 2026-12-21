package com.createtiers;

import com.createtiers.api.Tier;
import com.createtiers.api.TierUpgradeRegistry.Registration;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TierRegistryProtocolTest {
    @Test
    void orderAndColorAreLocalButLimitsAndAuthorizationMustMatch() {
        var a = ResourceLocation.tryParse("pack:one");
        var b = ResourceLocation.tryParse("pack:two");
        var shaft = ResourceLocation.tryParse("create:shaft");
        var tiers = Map.of(a, new Tier("one", 128, 512), b, new Tier("two", 256, 1024));
        var upgrades = List.of(new Registration(shaft, b, false));
        String expected = TierRegistryProtocol.version(List.of(a, b), tiers::get, upgrades);
        var generated = ResourceLocation.tryParse("addon:relay_one");
        var withFamily = TierRegistryProtocol.version(List.of(a, b), tiers::get, upgrades, Map.of(generated, a));
        assertNotEquals(expected, withFamily);
        assertNotEquals(withFamily, TierRegistryProtocol.version(List.of(a, b), tiers::get, upgrades, Map.of(generated, b)));
        assertEquals(expected, TierRegistryProtocol.version(List.of(b, a),
                id -> id.equals(a) ? Tier.builder().name("one").maxRPM(128).maxSU(512).color(1).build()
                        : tiers.get(id), upgrades));
        assertNotEquals(expected, TierRegistryProtocol.version(List.of(b), tiers::get, upgrades));
        assertNotEquals(expected, TierRegistryProtocol.version(List.of(a, b), tiers::get, List.of()));
        assertNotEquals(expected, TierRegistryProtocol.version(List.of(a, b),
                id -> id.equals(a) ? new Tier("one", 129, 512) : tiers.get(id), upgrades));
    }
}
