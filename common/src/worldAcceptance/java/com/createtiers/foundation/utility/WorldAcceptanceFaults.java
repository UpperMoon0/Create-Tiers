package com.createtiers.foundation.utility;

import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerLevel;

/** Bridge compiled only in the disposable acceptance source set. */
public final class WorldAcceptanceFaults {
    private WorldAcceptanceFaults() {}

    public static void install(ServerLevel level, BiConsumer<String, UUID> observer) {
        TierSchematicJournal.get(level).observeBoundaries(observer);
    }
}
