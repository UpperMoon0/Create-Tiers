package com.createtiers.gametest;

import com.createtiers.CreateTiers;
import com.createtiers.api.TierNetworkPersistenceAccess;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTiers.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StressLimitGameTests {
    private StressLimitGameTests() {
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 20)
    public static void connectedNetworkUsesLowestTierSuCap(GameTestHelper helper) {
        KineticBlockEntity lowEntity = GameTestSupport.placeTieredKinetic(
                helper, new BlockPos(1, 1, 1), GameTestSupport.LOW_TIER);
        KineticBlockEntity highEntity = GameTestSupport.placeTieredKinetic(
                helper, new BlockPos(4, 1, 1), GameTestSupport.HIGH_TIER);

        KineticNetwork network = GameTestSupport.network(10_000f, lowEntity, highEntity);
        GameTestSupport.assertFloat(helper, GameTestSupport.LOW_TIER.getMaxSU(), network.calculateCapacity(),
                "Connected network did not clamp capacity to its lowest tier Max SU");
        GameTestSupport.succeed(helper, "lowest-tier-max-su");
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 20)
    public static void tierOverspeedZeroesConnectedNetworkCapacity(GameTestHelper helper) {
        KineticBlockEntity lowEntity = GameTestSupport.placeTieredKinetic(
                helper, new BlockPos(1, 1, 1), GameTestSupport.LOW_TIER);
        lowEntity.setSpeed(GameTestSupport.LOW_TIER.getMaxRPM() + 1f);

        KineticNetwork network = GameTestSupport.network(10_000f, lowEntity);
        GameTestSupport.assertFloat(helper, 0f, network.calculateCapacity(),
                "Tier overspeed did not zero the connected network capacity");
        helper.succeed();
    }

    @GameTest(template = GameTestSupport.TEMPLATE, timeoutTicks = 20)
    public static void partialNetworkRestorationPreservesRawCapacity(GameTestHelper helper) {
        // Real Create generators and real world-owned BEs, with explicit suspension
        // and addSilently calls to control the native accounting order. This is
        // not a physical chunk-ticket unload/restart test.
        CreativeMotorBlockEntity first = GameTestSupport.placeBlockEntity(helper, new BlockPos(1, 1, 1),
                AllBlocks.CREATIVE_MOTOR.get().defaultBlockState(), CreativeMotorBlockEntity.class);
        CreativeMotorBlockEntity second = GameTestSupport.placeBlockEntity(helper, new BlockPos(1, 1, 3),
                AllBlocks.CREATIVE_MOTOR.get().defaultBlockState(), CreativeMotorBlockEntity.class);
        KineticBlockEntity low = GameTestSupport.placeTieredKinetic(helper, new BlockPos(3, 1, 1), GameTestSupport.LOW_TIER);
        KineticBlockEntity high = GameTestSupport.placeTieredKinetic(helper, new BlockPos(3, 1, 3), GameTestSupport.HIGH_TIER);
        KineticNetwork network = new KineticNetwork();
        network.id = Long.MIN_VALUE | helper.absolutePos(new BlockPos(1, 2, 1)).asLong();
        network.initFromTE(0f, 0f, 0);
        for (KineticBlockEntity member : new KineticBlockEntity[] {first, second, low, high}) network.add(member);
        TierNetworkPersistenceAccess persistence = (TierNetworkPersistenceAccess) network;
        float firstCapacity = network.getActualCapacityOf(first);
        float secondCapacity = network.getActualCapacityOf(second);
        float raw = firstCapacity + secondCapacity;
        float limit = GameTestSupport.LOW_TIER.getMaxSU();
        if (firstCapacity <= 0 || secondCapacity <= 0 || raw <= limit)
            helper.fail("Native motor fixture must produce positive raw capacity exceeding the low tier cap");
        GameTestSupport.assertFloat(helper, limit, network.calculateCapacity(), "Initial effective capacity");

        persistence.createtiers$suspend(low);
        persistence.createtiers$suspend(first);
        assertAccounting(helper, network, persistence, high, limit, raw, 4);
        restore(network, persistence, first);
        assertAccounting(helper, network, persistence, high, limit, raw, 4);
        restore(network, persistence, low);
        assertAccounting(helper, network, persistence, high, limit, raw, 4);

        // Reverse the order: the tier returns before the source.
        persistence.createtiers$suspend(first);
        persistence.createtiers$suspend(low);
        restore(network, persistence, low);
        assertAccounting(helper, network, persistence, high, limit, raw, 4);
        restore(network, persistence, first);
        assertAccounting(helper, network, persistence, high, limit, raw, 4);

        // Neither removal nor addition proves the remote limiter disconnected.
        // Inspect raw power separately so the cap cannot mask stale generation.
        persistence.createtiers$suspend(first);
        persistence.createtiers$suspend(low);
        network.remove(high);
        assertAccounting(helper, network, persistence, second, limit, secondCapacity, 3);
        KineticBlockEntity shaft = GameTestSupport.placeBlockEntity(helper, new BlockPos(2, 2, 2),
                AllBlocks.SHAFT.getDefaultState(), KineticBlockEntity.class);
        network.add(shaft);
        assertAccounting(helper, network, persistence, second, limit, secondCapacity, 4);
        network.remove(shaft);
        assertAccounting(helper, network, persistence, second, limit, secondCapacity, 3);
        restore(network, persistence, first);
        restore(network, persistence, low);
        assertAccounting(helper, network, persistence, low, limit, raw, 3);
        helper.succeed();
    }

    private static void restore(KineticNetwork network, TierNetworkPersistenceAccess persistence,
            KineticBlockEntity member) {
        persistence.createtiers$restoreMember(member, () -> network.addSilently(member,
                member.calculateAddedStressCapacity(), member.calculateStressApplied()));
    }

    private static void assertAccounting(GameTestHelper helper, KineticNetwork network,
            TierNetworkPersistenceAccess persistence, KineticBlockEntity live, float effective, float raw, int size) {
        GameTestSupport.assertFloat(helper, effective, network.calculateCapacity(), "Effective capacity changed during restoration");
        var stored = persistence.createtiers$snapshotFor(live);
        if (stored == null) helper.fail("Live tiered network lost its raw persistence snapshot");
        GameTestSupport.assertFloat(helper, raw, stored.snapshot().rawCapacity(), "Raw capacity changed during restoration");
        if (stored.snapshot().size() != size || network.getSize() != size)
            helper.fail("Live/unloaded membership count changed unexpectedly during restoration");
    }

}
