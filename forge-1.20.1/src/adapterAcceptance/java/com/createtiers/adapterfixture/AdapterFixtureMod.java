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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@Mod(FixtureAssertions.MOD_ID)
public final class AdapterFixtureMod {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, FixtureAssertions.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, FixtureAssertions.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, FixtureAssertions.MOD_ID);
    private static final RegistryObject<Block> RELAY = BLOCKS.register("relay", AdapterFixtureMod::relay);
    private static final RegistryObject<Block> SHELL = BLOCKS.register("shell", AdapterFixtureMod::relay);
    private static final RegistryObject<Block> UNRELATED = BLOCKS.register("unrelated", AdapterFixtureMod::relay);
    private static final RegistryObject<BlockEntityType<SimpleKineticBlockEntity>> TYPE =
            ENTITIES.register("relay", () -> BlockEntityType.Builder.of(AdapterFixtureMod::entity,
                    RELAY.get(), SHELL.get(), UNRELATED.get()).build(null));

    private static Block relay() {
        return new FixtureRelayBlock(BlockBehaviour.Properties.of().strength(2).noOcclusion(), TYPE::get);
    }

    private static SimpleKineticBlockEntity entity(net.minecraft.core.BlockPos pos,
            net.minecraft.world.level.block.state.BlockState state) {
        return new SimpleKineticBlockEntity(TYPE.get(), pos, state);
    }

    public AdapterFixtureMod(FMLJavaModLoadingContext context) {
        IEventBus bus = context.getModEventBus();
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
            LazyAssertions.verify(helper, helper.makeMockPlayer(), (entity, tag) -> entity.load(tag));
        }

        @GameTest(template = "empty", timeoutTicks = 80)
        public static void explicitAddonAdapter(GameTestHelper helper) {
            FixtureAssertions.verify(helper);
        }
    }
}
