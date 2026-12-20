package com.createtiers.foundation.utility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorldTierRegistryManifestTest {
    @TempDir Path directory;

    @Test
    void generatedAddonBlocksCannotSilentlyChangeTier() throws Exception {
        Path file = directory.resolve("families.txt");
        WorldTierRegistryManifest.verifyAndWrite(file, Set.of("block addon:relay_steel", "item addon:relay_steel",
                "family addon:relay_steel pack:steel"));
        assertThrows(IllegalStateException.class, () -> WorldTierRegistryManifest.verifyAndWrite(file,
                Set.of("block addon:relay_steel", "item addon:relay_steel", "family addon:relay_steel other:steel")));
    }

    @Test
    void additionsAreAcceptedButRemovingExistingIdentityCannotRewriteManifest() throws Exception {
        Path path = directory.resolve("registry.txt");
        String shaft = "block createtiers:shaft_steel";
        String item = "item createtiers:shaft_steel";
        WorldTierRegistryManifest.verifyAndWrite(path, Set.of(shaft, item));
        String before = Files.readString(path);
        assertThrows(IllegalStateException.class, () -> WorldTierRegistryManifest.verifyAndWrite(path, Set.of(item)));
        assertEquals(before, Files.readString(path));
        WorldTierRegistryManifest.verifyAndWrite(path, Set.of(shaft, item, "block createtiers:shaft_brass"));
        assertTrue(Files.readString(path).contains("shaft_brass"));
    }
}
