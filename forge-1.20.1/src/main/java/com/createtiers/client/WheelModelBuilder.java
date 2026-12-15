package com.createtiers.client;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.baked.BakedModelBuilder;
import net.minecraft.client.resources.model.BakedModel;

final class WheelModelBuilder {
    static Model build(BakedModel model) {
        return BakedModelBuilder.create(model).build();
    }
}
