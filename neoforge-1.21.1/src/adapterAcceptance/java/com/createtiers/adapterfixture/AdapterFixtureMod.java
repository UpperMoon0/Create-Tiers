package com.createtiers.adapterfixture;

import com.createtiers.api.TierComponentAdapters;
import com.simibubi.create.content.kinetics.simpleRelays.SimpleKineticBlockEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.Registries;

import java.util.List;

@Mod(FixtureAssertions.MOD_ID)
public final class AdapterFixtureMod {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, FixtureAssertions.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, FixtureAssertions.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, FixtureAssertions.MOD_ID);
    private static final DeferredHolder<Block, Block> RELAY = BLOCKS.register("relay", AdapterFixtureMod::relay);
    private static final DeferredHolder<Block, Block> SHELL = BLOCKS.register("shell", AdapterFixtureMod::relay);
    private static final DeferredHolder<Block, Block> UNRELATED = BLOCKS.register("unrelated", AdapterFixtureMod::relay);
    private static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SimpleKineticBlockEntity>> TYPE =
            ENTITIES.register("relay", () -> BlockEntityType.Builder.of(AdapterFixtureMod::entity,
                    RELAY.get(), SHELL.get(), UNRELATED.get()).build(null));

    private static Block relay() {
        return new FixtureRelayBlock(BlockBehaviour.Properties.of().strength(2).noOcclusion(), TYPE::get);
    }

    private static SimpleKineticBlockEntity entity(net.minecraft.core.BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state) {
        return new SimpleKineticBlockEntity(TYPE.get(), pos, state);
    }

    public AdapterFixtureMod(IEventBus bus) {
        ITEMS.register("relay", () -> new BlockItem(RELAY.get(), new Item.Properties()));
        ITEMS.register("shell", () -> new BlockItem(SHELL.get(), new Item.Properties()));
        ITEMS.register("unrelated", () -> new BlockItem(UNRELATED.get(), new Item.Properties()));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        GeneratedRelay.register(TYPE::get);
        TierComponentAdapters.registerAll(List.of(
                new TierComponentAdapters.Adapter(FixtureAssertions.id("relay"),
                        TierComponentAdapters.VisualPolicy.PRESERVE, List.of()),
                new TierComponentAdapters.Adapter(FixtureAssertions.id("shell"),
                        TierComponentAdapters.VisualPolicy.PRESERVE,
                        List.of(new TierComponentAdapters.Replacement(FixtureAssertions.id("relay"))))));
    }

    @GameTestHolder("createtiers")
    @PrefixGameTestTemplate(false)
    public static final class Tests {
        @GameTest(template = "empty", timeoutTicks = 80)
        public static void lazyShaftCompatibility(GameTestHelper helper) {
            LazyAssertions.verify(helper, helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE),
                    (entity, tag) -> entity.loadWithComponents(tag, helper.getLevel().registryAccess()));
        }

        @GameTest(template = "empty", timeoutTicks = 80)
        public static void explicitAddonAdapter(GameTestHelper helper) {
            FixtureAssertions.verify(helper);
        }
    }
}
