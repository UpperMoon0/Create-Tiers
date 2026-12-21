package com.createtiers.adapterfixture;

import com.createtiers.api.CreateTiersAPI;
import com.createtiers.api.Tier;
import com.createtiers.api.TieredNativeKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.List;
import java.util.function.Supplier;

/** Minimal addon example shared by the Forge and NeoForge test mods. */
public final class GeneratedRelay extends FixtureRelayBlock implements TieredNativeKineticBlock {
    private final Tier tier;
    static List<CreateTiersAPI.Entry> catalog;

    private static ResourceLocation id(String path) {
        return ResourceLocation.tryParse("ct_adapter_fixture:" + path);
    }

    public static void register(Supplier<? extends BlockEntityType<? extends KineticBlockEntity>> type) {
        CreateTiersAPI.onTiersReady(id("catalog"), entries -> catalog = entries);
        CreateTiersAPI.registerComponent(id("relay"));
        CreateTiersAPI.registerFamily(id("fixed_relay"), entry -> true,
                entry -> new GeneratedRelay(entry.tier(), type));
    }

    private GeneratedRelay(Tier tier, Supplier<? extends BlockEntityType<? extends KineticBlockEntity>> type) {
        super(Properties.of().strength(2).noOcclusion(), type);
        this.tier = tier;
    }

    @Override public Tier getTier() { return tier; }
    @Override public ResourceLocation getBaseBlockId() { return id("relay"); }
    @Override public BlockEntityType<?> getExpectedBlockEntityType() { return getBlockEntityType(); }
}
