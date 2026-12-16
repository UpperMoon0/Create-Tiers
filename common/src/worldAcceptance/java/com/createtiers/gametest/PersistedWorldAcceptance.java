package com.createtiers.gametest;

import com.createtiers.api.IAttachedTierBlockEntity;
import com.createtiers.api.IUnresolvedTierIdentity;
import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.api.TierNetworkPersistenceAccess;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.createtiers.foundation.utility.TierNetworkLookup;
import com.createtiers.foundation.utility.TierNetworkData;
import com.simibubi.create.content.kinetics.KineticNetwork;
import com.createtiers.foundation.utility.TierSchematicBelts;
import com.createtiers.foundation.utility.TierSchematicJournal;
import com.createtiers.foundation.utility.TierSchematicIdentity;
import com.createtiers.foundation.utility.TierSchematicEscrowData;
import com.createtiers.api.TierSchematicFlightAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import com.createtiers.foundation.utility.WorldAcceptanceFaults;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import com.createtiers.api.TierUpgradeRegistry;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import com.simibubi.create.content.schematics.cannon.LaunchedItem;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.TreeMap;
import java.util.UUID;

/** Dedicated-world fixtures, absent from production artifacts. */
public final class PersistedWorldAcceptance {
    private final BlockPos CANNON;
    private final BlockPos CHEST;
    private final BlockPos SOURCE;
    private final BlockPos TARGET;
    private static final BlockPos MIGRATION = new BlockPos(2055, 80, 2049);
    private static final BlockPos MOTOR = new BlockPos(3073, 80, 2048);
    // A demoted FULL chunk can still be resident inside the generation
    // dependency radius of a forced chunk. Separate the two endpoints beyond
    // the complete native ticket range, not just the block-ticking range.
    private static final int NETWORK_SPAN = 16 * (ChunkLevel.MAX_LEVEL
            - ChunkLevel.byStatus(FullChunkStatus.ENTITY_TICKING) + 2);
    private static final BlockPos RECEIVER = MOTOR.east(NETWORK_SPAN);
    private static final ResourceLocation TIER = ResourceLocation.tryParse("createtiers:gametest_native");
    private static final ResourceLocation LOW = ResourceLocation.tryParse("createtiers:acceptance_low");

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Path run;
    private final Properties control = new Properties();
    private final String phase;
    private final TransmissionRestart transmission = new TransmissionRestart();
    private int ticks, step, stepTick;
    private boolean finished;
    private UUID playerId;
    private net.minecraft.server.level.ServerPlayer connected;
    private boolean invalidSession;
    private int joins;
    private String before;
    private SchematicannonBlockEntity cannon;
    private KineticBlockEntity originalMotor;

    public PersistedWorldAcceptance(MinecraftServer server) throws IOException {
        this(server, 0);
    }

    private PersistedWorldAcceptance(MinecraftServer server, int offset) throws IOException {
        CANNON = new BlockPos(2047 + offset, 80, 2048);
        CHEST = CANNON.east();
        SOURCE = CANNON.offset(4, 0, 6);
        TARGET = CANNON.offset(4, 0, 13);
        this.server = server;
        level = server.overworld();
        run = Path.of(System.getProperty("ct.worldAcceptanceDir")).toRealPath();
        Path world = server.getWorldPath(LevelResource.ROOT).toRealPath();
        require(world.equals(run.resolve("world").toRealPath()) &&
                Files.isRegularFile(run.resolve(".ct-acceptance")), "Not a disposable acceptance world");
        try (var in = Files.newInputStream(run.resolve("control.properties"))) { control.load(in); }
        require(Files.readString(run.resolve(".ct-acceptance")).strip().equals(control.getProperty("nonce")),
                "Acceptance directory nonce mismatch");
        phase = control.getProperty("phase");
        require(phase != null, "Missing acceptance phase");
        PreparedWorldLaunch.capture(run);
        if (phase.startsWith("fault-")) level.noSave = true;
        if (phase.startsWith("replay-")) {
            forceFixture();
            if (level.getBlockEntity(CANNON) instanceof SchematicannonBlockEntity c)
                c.state = SchematicannonBlockEntity.State.STOPPED;
        }
        System.out.println("CT_WORLD_ACCEPTANCE_STARTED:" + phase);
    }

    private void durableResult(String status, String detail, UUID transaction) {
        Properties result = new Properties();
        result.setProperty("nonce", control.getProperty("nonce"));
        result.setProperty("phase", phase);
        result.setProperty("status", status);
        result.setProperty("detail", detail);
        result.setProperty("ticks", Integer.toString(ticks));
        if (transaction != null) result.setProperty("transaction", transaction.toString());
        Path file = run.resolve("result.properties"), tmp = run.resolve("result.tmp");
        try {
            try (var out = Files.newOutputStream(tmp)) { result.store(out, "Create Tiers persisted world acceptance"); }
            try (var channel = FileChannel.open(tmp, StandardOpenOption.WRITE)) { channel.force(true); }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { throw new IllegalStateException("Could not persist acceptance result", e); }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void next() { step++; stepTick = ticks; }
    private boolean elapsed(int n) { return ticks - stepTick >= n; }

    private void pass(String detail) {
        durableResult("pass", detail, control.containsKey("transaction") ? transaction() : null);
        finished = true;
        System.out.println("CT_WORLD_ACCEPTANCE_PASS:" + phase);
        server.halt(false);
    }

    public void tick() {
        if (finished) return;
        ticks++;
        try {
            require(ticks <= (phase.equals("handshake") ? 12000 : 2400), "Timed out at step " + step + " for " + phase
                    + (cannon == null ? "" : " cannon=" + cannon.state + "/" + cannon.statusMsg));
            if (phase.equals("prepare-runtime")) pass("captured exact disposable server runtime");
            else if (phase.startsWith("fault-group-")) runGroup();
            else if (phase.startsWith("fault-")) runFault(phase.substring(6));
            else if (phase.startsWith("recover-")) runRecovery();
            else if (phase.startsWith("replay-")) runAcknowledgedReplay();
            else if (phase.startsWith("migration-")) runMigration();
            else if (phase.equals("transmission-seed") || phase.equals("transmission-resave")
                    || phase.equals("transmission-restart")) {
                if (transmission.tick(level, phase, ticks)) pass("transmission boundary");
            }
            else if (phase.startsWith("network-")) runNetwork();
            else if (phase.equals("clean-seed")) runCleanSeed();
            else if (phase.equals("clean-recover")) runCleanRecovery();
            else if (phase.equals("handshake")) runHandshake();
            else if (phase.equals("benchmark")) runBenchmark();
            else throw new AssertionError("Unknown phase " + phase);
        } catch (Throwable failure) {
            failure.printStackTrace();
            durableResult("fail", failure.toString(), null);
            finished = true;
            level.noSave = false;
            server.halt(false);
        }
    }

    private void force(BlockPos pos, boolean value) {
        ChunkPos chunk = new ChunkPos(pos);
        level.setChunkForced(chunk.x, chunk.z, value);
        if (value) level.getChunk(chunk.x, chunk.z);
    }

    private void forceFixture() {
        for (BlockPos pos : new BlockPos[] {CANNON, CHEST, SOURCE, SOURCE.east(4), TARGET, TARGET.east(4), MIGRATION})
            force(pos, true);
    }

    private Tier tier(ResourceLocation id) {
        Tier tier = TierRegistry.get(id);
        require(tier != null, "Missing startup tier " + id);
        return tier;
    }

    private void placeShaft(BlockPos pos, Tier attached, Direction.Axis axis) {
        level.setBlock(pos, AllBlocks.SHAFT.getDefaultState().setValue(ShaftBlock.AXIS, axis), 3);
        if (attached != null)
            ((IAttachedTierBlockEntity) level.getBlockEntity(pos)).setAttachedTier(attached);
    }

    private ItemStack upgraded(int count) {
        ItemStack item = TierUpgradeItemData.upgradedCopy(AllBlocks.SHAFT.asStack(), tier(TIER));
        item.setCount(count);
        return item;
    }

    private ChestBlockEntity chest() {
        var be = level.getBlockEntity(CHEST);
        require(be instanceof ChestBlockEntity, "Missing saved inventory");
        return (ChestBlockEntity) be;
    }

    private void createFactory() {
        forceFixture();
        for (int x = CANNON.getX() - 2; x <= CANNON.getX() + 11; x++)
            for (int z = 2046; z <= 2064; z++)
                level.setBlock(new BlockPos(x, 79, z), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(CANNON, AllBlocks.SCHEMATICANNON.getDefaultState(), 3);
        level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
        cannon = (SchematicannonBlockEntity) level.getBlockEntity(CANNON);
        chest().setItem(0, upgraded(2));
        chest().setItem(1, AllItems.BELT_CONNECTOR.asStack());
        cannon.inventory.setStackInSlot(4, new ItemStack(Items.GUNPOWDER, 16));
        cannon.replaceMode = 2;
        cannon.skipMissing = false;
        cannon.findInventories();
        require(!cannon.hasCreativeCrate && cannon.attachedInventories.size() == 1, "Not a real survival inventory");
        placeShaft(SOURCE, tier(TIER), Direction.Axis.Z);
        placeShaft(SOURCE.east(4), tier(TIER), Direction.Axis.Z);
        BeltConnectorItem.createBelts(level, SOURCE, SOURCE.east(4));
    }

    // Diagnostic only. A returning observer lets the native stack continue.
    // Measure that drift before considering a shared halt for release tests.
    private PersistedWorldAcceptance[] group;
    private boolean groupMember, released, advanced;
    private String wanted, observed;
    private UUID id;
    private int active = -1;

    private void runGroup() throws IOException {
        if (group == null) {
            String[] stages = {"extraction", "escrow-publication", "staging", "commit",
                    "refund-spawn", "receipt-retirement"};
            group = new PersistedWorldAcceptance[stages.length];
            for (int i = 0; i < stages.length; i++) {
                var member = new PersistedWorldAcceptance(server, i * 128);
                member.groupMember = true;
                member.wanted = stages[phase.endsWith("-reverse") ? stages.length - 1 - i : i];
                group[i] = member;
            }
        }
        require(level.noSave, "Unexpected automatic saving");
        boolean ready = true;
        for (var member : group) {
            member.ticks = ticks;
            if (member.observed == null) member.runFault(member.wanted);
            ready &= member.step >= 3;
        }
        if (!ready) return;
        if (active < 0) {
            server.saveAllChunks(true, true, true);
            WorldAcceptanceFaults.install(level, this::observeGroup);
        } else if (group[active].observed == null) return;
        var nextMember = group[++active];
        nextMember.released = true;
        nextMember.cannon.state = SchematicannonBlockEntity.State.RUNNING;
    }

    private void observeGroup(String stage, UUID tx) {
        for (var member : group) {
            if (tx.equals(member.id) && member.observed != null) {
                member.advanced = true;
                System.out.println("CT_GROUP_ADVANCE|" + member.wanted + "|" + tx + "|" + stage);
                return;
            }
        }
        var member = group[active];
        if (member.id == null && stage.equals("extraction")) member.id = tx;
        require(tx.equals(member.id), "Unexpected shared journal transaction");
        if (!stage.equals(member.wanted)) return;
        require(TierSchematicJournal.get(level).isAdmitted(tx), "Missing durable admission");
        member.observed = member.snapshot();
        System.out.println("CT_GROUP_AT|" + stage + "|" + tx + "|" + member.CANNON.getX()
                + "|" + ticks + "|" + member.observed);
        if (active == group.length - 1) crashAt(phase.substring(6), tx);
    }

    private void runFault(String wanted) {
        switch (step) {
            case 0 -> {
                if (stepTick == 0) { forceFixture(); stepTick = ticks; return; }
                if (!elapsed(20)) return;
                createFactory(); next();
            }
            case 1 -> {
                if (!elapsed(10)) return;
                var source = level.getBlockEntity(SOURCE);
                require(source instanceof BeltBlockEntity, "Native connector did not create the source belt: " + level.getBlockState(SOURCE));
                if (((BeltBlockEntity) source).beltLength == 0)
                    com.simibubi.create.content.kinetics.belt.BeltBlock.initBelt(level, SOURCE);
                require(level.getBlockEntity(SOURCE) instanceof BeltBlockEntity b && b.beltLength == 5,
                        "Source blueprint is not a native five-segment belt: " + level.getBlockState(SOURCE));
                var blueprint = SchematicCannonPlatform.blueprint(level, SOURCE, new Vec3i(5, 1, 1), TARGET);
                cannon.inventory.setStackInSlot(0, blueprint.stack());
                cannon.state = SchematicannonBlockEntity.State.RUNNING;
                next();
            }
            case 2 -> {
                if (!cannon.printer.isLoaded() || cannon.state != SchematicannonBlockEntity.State.PAUSED
                        || !"ready".equals(cannon.statusMsg)) return;
                if (groupMember) { next(); return; }
                server.saveAllChunks(true, true, true);
                WorldAcceptanceFaults.install(level, (stage, transaction) -> {
                    if (wanted.equals(stage)) crashAt(stage, transaction);
                });
                cannon.state = SchematicannonBlockEntity.State.RUNNING;
                next();
            }
            case 3 -> {
                if (groupMember && !released) return;
                var flight = cannon.flyingBlocks.stream().filter(f -> f instanceof LaunchedItem.ForBelt belt
                        && TierSchematicBelts.hasPayload(belt)).findFirst().orElse(null);
                if (flight == null) return;
                if (wanted.equals("escrow-publication")) {
                    level.setBlock(CANNON, Blocks.STONE.defaultBlockState(), 3);
                    if (groupMember && observed != null) { next(); return; }
                    throw new AssertionError("Detached escrow did not reach requested crash boundary");
                }
                if (wanted.equals("refund-spawn") || wanted.equals("receipt-retirement"))
                    level.setBlock(TARGET.east(2), Blocks.BEDROCK.defaultBlockState(), 3);
                next();
            }
            default -> { }
        }
    }

    private void crashAt(String stage, UUID transaction) {
        require(TierSchematicJournal.get(level).isAdmitted(transaction), "Mutation escaped durable admission");
        String ordering = control.getProperty("save", "all");
        switch (ordering) {
            case "all" -> server.saveAllChunks(true, true, true);
            case "chunks" -> level.getChunkSource().save(true);
            case "data" -> level.getDataStorage().save();
            case "none" -> { }
            default -> throw new AssertionError("Unknown save ordering " + ordering);
        }
        if (group != null) {
            for (var member : group) {
                String current = member.snapshot();
                System.out.println("CT_GROUP_FINAL|" + member.wanted + "|" + member.id + "|"
                        + member.advanced + "|" + member.observed.equals(current) + "|"
                        + TierSchematicJournal.get(level).isAdmitted(member.id) + "|" + current);
            }
        }
        String resources = snapshot();
        if ("all".equals(ordering) && ("refund-spawn".equals(stage) || "receipt-retirement".equals(stage))) {
            try {
                Files.writeString(run.resolve("saved-refund.txt"), resources, StandardOpenOption.CREATE_NEW);
            } catch (IOException failure) { throw new IllegalStateException(failure); }
        }
        durableResult("crash", stage + " save=" + ordering + " " + resources, transaction);
        System.out.println("CT_WORLD_ACCEPTANCE_CRASH:" + stage + ":" + transaction);
        System.out.flush();
        // This abrupt termination exists solely in the separately compiled
        // acceptance fixture, after its private world path and nonce checks.
        Runtime.getRuntime().halt(17);
    }

    private String snapshot() {
        StringBuilder value = new StringBuilder();
        var inventory = chest();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            value.append(stack.getItem()).append('/').append(stack.getCount())
                    .append('/').append(TierUpgradeItemData.getTier(stack)).append(';');
        }
        for (int i = 0; i < 5; i++) value.append(level.getBlockState(TARGET.east(i))).append(';');
        TreeMap<String, Integer> drops = new TreeMap<>();
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(CANNON).inflate(20))) {
            ItemStack stack = entity.getItem();
            drops.merge(stack.getItem() + "/" + TierUpgradeItemData.getTier(stack), stack.getCount(), Integer::sum);
        }
        return value.append(drops).toString();
    }

    private UUID transaction() { return UUID.fromString(control.getProperty("transaction")); }

    private void runRecovery() {
        var journal = TierSchematicJournal.get(level);
        switch (step) {
            case 0 -> {
                forceFixture();
                require(journal.isAmbiguous(transaction()) && journal.blockedAt(level, CANNON),
                        "Unclean paid transaction was not quarantined after native restart");
                require(journal.inspect(transaction()) != null, "Lost journal ownership evidence");
                // Chunk access is synchronous, but the saved ItemEntity arrives separately.
                // An all-save must restore exactly the resources recorded at the fault.
                if (phase.equals("recover-refund-spawn") || phase.equals("recover-receipt-retirement")) {
                    if (!level.areEntitiesLoaded(new ChunkPos(CANNON).toLong())) {
                        require(ticks < 200, "Refund entity chunk never loaded");
                        return;
                    }
                    if ("all".equals(control.getProperty("save"))) {
                        try {
                            require(Files.readString(run.resolve("saved-refund.txt")).equals(snapshot()),
                                    "Restored refund differs from the fully saved crash snapshot");
                        } catch (IOException failure) { throw new IllegalStateException(failure); }
                    }
                }
                before = snapshot();
                String replay = replayKind();
                if (replay != null) {
                    if ("flight".equals(replay)) {
                        var be = level.getBlockEntity(CANNON);
                        require(be instanceof SchematicannonBlockEntity c
                                && c.flyingBlocks.stream().anyMatch(f ->
                                        transaction().equals(((TierSchematicFlightAccess) f).createtiers$flightTransaction())),
                                "Crash snapshot did not contain the original paid flight");
                    } else {
                        var entries = TierSchematicEscrowData.get(level).inspect(0, 100);
                        require(entries.stream().anyMatch(entry -> entry.hasUUID("CreateTiersTransaction")
                                && transaction().equals(entry.getUUID("CreateTiersTransaction"))
                                && (!entry.getList("Items", Tag.TAG_COMPOUND).isEmpty()
                                || !entry.getCompound("Flight").getList("CreateTiersPayment", Tag.TAG_COMPOUND).isEmpty())),
                                "Crash snapshot did not contain the original pending refund");
                    }
                    try {
                        Files.writeString(run.resolve("ack-restart-snapshot.txt"), before,
                                StandardOpenOption.CREATE_NEW);
                    } catch (IOException failure) { throw new IllegalStateException(failure); }
                    System.out.println("CT_WORLD_ACK_STALE_CAPTURE:" + replay + ":" + transaction());
                }
                next();
            }
            case 1 -> {
                if (!elapsed(30)) return;
                require(before.equals(snapshot()), "Quarantined recovery mutated inventory, placement or refund entities");
                var record = journal.inspect(transaction());
                require(!journal.acknowledge(transaction(), "incorrect", "acceptance"), "Wrong dry-run fingerprint accepted");
                var be = level.getBlockEntity(CANNON);
                if (be instanceof SchematicannonBlockEntity c) c.state = SchematicannonBlockEntity.State.STOPPED;
                String fingerprint = TierSchematicJournal.confirmation(record);
                require(journal.acknowledge(transaction(), fingerprint, "acceptance")
                        && journal.acknowledge(transaction(), fingerprint, "acceptance"), "Acknowledgment is not idempotent");
                require(journal.isDiscarded(transaction()) && !journal.isAmbiguous(transaction()), "Acknowledgment lost tombstone");
                next();
            }
            case 2 -> {
                if (!elapsed(20)) return;
                require(before.equals(snapshot()), "Acknowledgment speculatively changed paid resources");
                pass("persisted quarantine and idempotent non-refunding operator acknowledgment");
            }
            default -> throw new AssertionError("Invalid recovery step");
        }
    }

    private String replayKind() {
        if (!"all".equals(control.getProperty("save"))) return null;
        if (phase.equals("recover-staging") || phase.equals("replay-staging")) return "flight";
        if (phase.equals("recover-escrow-publication") || phase.equals("replay-escrow-publication")) return "refund";
        return null;
    }

    private void runAcknowledgedReplay() {
        var journal = TierSchematicJournal.get(level);
        String kind = replayKind();
        require(kind != null, "Unknown acknowledgement restart case");
        require(journal.isDiscarded(transaction()) && !journal.isAmbiguous(transaction()),
                "Durable acknowledgement tombstone was lost on restart");
        switch (step) {
            case 0 -> {
                forceFixture();
                try { before = Files.readString(run.resolve("ack-restart-snapshot.txt")); }
                catch (IOException failure) { throw new IllegalStateException(failure); }
                require(before.equals(snapshot()), "Stale restart world no longer matches the pre-ack snapshot");
                // Prevent the printer from starting unrelated new work. Its
                // native tickFlyingBlocks still runs and retires stale flights.
                if (level.getBlockEntity(CANNON) instanceof SchematicannonBlockEntity c)
                    c.state = SchematicannonBlockEntity.State.STOPPED;
                next();
            }
            case 1 -> {
                if (!elapsed(40)) return;
                require(before.equals(snapshot()), "Acknowledged stale flight/refund mutated the real world after restart");
                if (level.getBlockEntity(CANNON) instanceof SchematicannonBlockEntity c)
                    require(c.flyingBlocks.stream().noneMatch(f ->
                            transaction().equals(((TierSchematicFlightAccess) f).createtiers$flightTransaction())),
                            "Acknowledged stale flight was not suppressed");
                require(TierSchematicEscrowData.get(level).inspect(0, 100).stream().noneMatch(entry ->
                            entry.hasUUID("CreateTiersTransaction")
                            && transaction().equals(entry.getUUID("CreateTiersTransaction"))),
                        "Acknowledged stale refund was not retired");
                System.out.println("CT_WORLD_ACK_REPLAY_PASS:" + kind + ":" + transaction());
                pass("third boot loaded stale persisted " + kind + " and retained acknowledgement without mutation");
            }
            default -> throw new AssertionError("Invalid acknowledgement replay step");
        }
    }

    private void verifyEscrowCommands() {
        UUID parent = UUID.randomUUID(), first = parent, sibling = UUID.randomUUID();
        UUID pendingParent = UUID.randomUUID(), pending = UUID.randomUUID();
        UUID shared = UUID.randomUUID();
        ListTag conflicts = new ListTag(), waiting = new ListTag();
        for (UUID entryId : java.util.List.of(first, sibling, pending)) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("CreateTiersEscrowEntry", entryId);
            entry.putUUID("CreateTiersTransaction", entryId.equals(pending) ? pendingParent : parent);
            entry.putLong("Origin", CANNON.offset(16000, 0, 16000).asLong());
            ListTag items = new ListTag();
            CompoundTag item = new CompoundTag();
            item.putString("id", "minecraft:iron_ingot");
            item.putInt("Count", 1);
            item.putInt("count", 1);
            items.add(item);
            if (!entryId.equals(pending)) {
                item.putUUID("CreateTiersReceipt", shared);
                entry.putString("LargePayload", "x".repeat(5000));
            }
            if (entryId.equals(first)) {
                var flight = new CompoundTag();
                flight.putUUID("CreateTiersTransaction", parent);
                flight.put("CreateTiersPayment", items);
                entry.put("Flight", flight);
            } else entry.put("Items", items);
            if (entryId.equals(pending)) waiting.add(entry);
            else {
                entry.putString("CreateTiersRecoveryReason", "Acceptance fixture: reconciled ownership conflict");
                conflicts.add(entry);
            }
        }
        CompoundTag saved = new CompoundTag();
        saved.put("Pending", waiting);
        saved.put("Conflicts", conflicts);
        SchematicCannonPlatform.installRecoveryFixture(level, saved);
        java.util.List<String> messages = new java.util.ArrayList<>();
        CommandSource capture = new CommandSource() {
            @Override public void sendSystemMessage(Component message) { messages.add(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        var source = server.createCommandSourceStack().withSource(capture).withPermission(4);
        var dispatcher = server.getCommands().getDispatcher();
        try {
            require(dispatcher.execute("createtiers recovery escrow 0", source) == 3,
                    "Escrow command did not list all three entries");
            String reason = "Conflicting receipt ownership receipt=" + shared;
            require(messages.stream().filter(line -> line.contains(reason) && line.contains("origin=")
                    && line.contains("dimension=") && line.contains("firstItem=minecraft:iron_ingot")).count() == 2,
                    "Escrow list lost collision details");
            String shown = messages.stream().filter(line -> line.startsWith("entry=" + first + " ")).findFirst().orElseThrow();
            require(shown.equals("entry=" + first + " parent=" + parent + " state=QUARANTINED"),
                    "List did not expose the canonical entry UUID and state");
            require(messages.contains("entry=" + pending + " parent=" + pendingParent + " state=PENDING"),
                    "List did not identify pending escrow");
            String entry = shown.split(" ")[0].substring("entry=".length());
            messages.clear();
            require(dispatcher.execute("createtiers recovery inspect_escrow " + pending, source) == 0,
                    "Pending escrow was eligible for conflict inspection");
            require(dispatcher.execute("createtiers recovery inspect_escrow " + entry, source.withPermission(2)) == 1,
                    "The displayed entry UUID was not usable by a level-2 operator");
            require(messages.stream().anyMatch(line -> line.contains(reason)), "Missing collision on inspection");
            String fingerprint = messages.stream().filter(line -> line.startsWith("Dry-run fingerprint: "))
                    .findFirst().orElseThrow().substring("Dry-run fingerprint: ".length()).split("\\.")[0];
            require(fingerprint.matches("[0-9a-f]{64}"), "Inspect did not return a usable fingerprint");
            require(dispatcher.execute("createtiers recovery acknowledge_escrow " + entry + " incorrect", source) == 0,
                    "Wrong fingerprint acknowledged escrow");
            require(TierSchematicEscrowData.get(level).inspectConflict(first) != null,
                    "Wrong fingerprint removed escrow");
            try {
                require(dispatcher.execute("createtiers recovery acknowledge_escrow " + entry + " " + fingerprint,
                        source.withPermission(2)) == 0, "Level-2 operator acknowledged escrow");
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException expected) { /* permission denied */ }
            require(dispatcher.execute("createtiers recovery acknowledge_escrow " + entry + " " + fingerprint, source) == 1,
                    "Valid displayed ID and fingerprint did not acknowledge escrow");
            TierSchematicEscrowData.tick(level);
            SchematicCannonPlatform.reloadRecovery(level);
            TierSchematicEscrowData.tick(level);
            require(TierSchematicEscrowData.get(level).inspectConflict(first) == null
                    && TierSchematicEscrowData.get(level).inspectConflict(sibling) != null,
                    "Acknowledgement erased a sibling receipt");
            require(TierSchematicJournal.get(level).acknowledgedEntry(level, first, fingerprint)
                    && !TierSchematicJournal.get(level).isDiscarded(parent),
                    "Entry acknowledgement incorrectly discarded its parent");
            messages.clear();
            require(dispatcher.execute("createtiers recovery inspect_escrow " + sibling, source.withPermission(2)) == 1
                    && messages.stream().anyMatch(line -> line.contains(reason)),
                    "Reload lost remaining sibling collision details");
            System.out.println("CT_WORLD_ESCROW_COMMAND_PASS:canonical-id-permissions-fingerprint-sibling");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
            throw new IllegalStateException("Native recovery command fixture failed", failure);
        }
    }

    private void runMigration() {
        forceFixture();
        if (phase.equals("migration-seed")) {
            placeShaft(MIGRATION, tier(TIER), Direction.Axis.X);
            level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
            chest().setItem(0, upgraded(1));
            pass("saved paid attached shaft and upgraded item");
            return;
        }
        var entity = level.getBlockEntity(MIGRATION);
        require(entity instanceof IAttachedTierBlockEntity, "Persisted shaft missing");
        var attached = (IAttachedTierBlockEntity) entity;
        if (phase.equals("migration-missing")) {
            require(attached.getAttachedTier() == null, "Removed authorization remained active");
            require(((IUnresolvedTierIdentity) entity).createtiers$getUnresolvedIdentity() != null,
                    "Missing authorization erased original block identity");
            require(TierUpgradeItemData.hasUnresolvedIdentity(chest().getItem(0)), "Missing authorization erased item identity");
            pass("inactive identities preserved across actual world load/save");
        } else {
            require(tier(TIER).equals(attached.getAttachedTier()), "Restored authorization did not recover persisted block tier");
            require(tier(TIER).equals(TierUpgradeItemData.getTier(chest().getItem(0))), "Restored item lost its paid tier");
            pass("original authorization restored persisted block and item identity");
        }
    }

    private UUID replayEntry(boolean changed) {
        return TierSchematicIdentity.scoped("clean-entry", transaction().toString(), Boolean.toString(changed));
    }

    private void seedAcknowledgements() {
        var saved = new CompoundTag();
        var conflicts = new ListTag();
        saved.put("Conflicts", conflicts);
        for (boolean changed : new boolean[]{false, true}) {
            UUID id = replayEntry(changed);
            var entry = new CompoundTag();
            entry.putUUID("CreateTiersEscrowEntry", id);
            entry.putUUID("CreateTiersTransaction", id);
            entry.putLong("Origin", CANNON.asLong());
            entry.putString("CreateTiersRecoveryReason", "Original disputed claim");
            conflicts.add(entry);
        }
        SchematicCannonPlatform.installRecoveryFixture(level, saved);
        var queue = TierSchematicEscrowData.get(level);
        for (boolean changed : new boolean[]{false, true}) {
            UUID id = replayEntry(changed);
            var fingerprint = TierSchematicIdentity.fingerprint(queue.inspectConflict(id));
            require(queue.acknowledgeConflict(level, id, fingerprint, "acceptance"), "Could not seed entry ACK");
        }
        // Save an old copy and a changed claim alongside their durable ACKs.
        conflicts.getCompound(1).putString("CreateTiersRecoveryReason", "Changed disputed claim");
        SchematicCannonPlatform.installRecoveryFixture(level, saved);
    }

    private void runCleanSeed() {
        seedAcknowledgements();
        forceFixture();
        level.setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
        TierSchematicJournal.get(level).admit(level, transaction(), CANNON, TARGET,
                "clean-probe", "no mutation").durable().join();
        pass("clean server shutdown after durable intent");
    }

    private void runCleanRecovery() {
        var journal = TierSchematicJournal.get(level);
        require(!journal.isAmbiguous(transaction()) && !journal.blockedAt(level, CANNON),
                "Clean checkpoint was treated as a crash");
        if (step == 0) {
            TierSchematicEscrowData.tick(level);
            var queue = TierSchematicEscrowData.get(level);
            var changed = queue.inspectConflict(replayEntry(true));
            require(changed != null, "Changed claim lost across restart");
            var original = changed.copy();
            original.putString("CreateTiersRecoveryReason", "Original disputed claim");
            require(journal.acknowledgedEntry(level, replayEntry(true), TierSchematicIdentity.fingerprint(original))
                    && queue.inspectConflict(replayEntry(false)) == null
                    && "Changed disputed claim".equals(changed.getString("CreateTiersRecoveryReason")),
                    "Restart did not distinguish exact and changed acknowledged claims");
            System.out.println("CT_ESCROW_ACK_RESTART_PASS:exact-pruned-changed-retained");
            // Newly forced chunks are not immediately entity-ticking. Wait
            // before exploding so spawned loot is observable in the real
            // entity section rather than only pending chunk-load insertion.
            var origin = CANNON.offset(0, 16, 16);
            for (int x = -16; x <= 80; x += 16)
                for (int z = -16; z <= 16; z += 16)
                    force(origin.offset(x, 0, z), true);
            next();
            return;
        }
        if (!elapsed(40)) return;
        verifyMovingShaft(0, true, false);
        verifyMovingShaft(1, true, true);
        verifyMovingShaft(2, false, true);
        System.out.println("CT_WORLD_MOVEMENT_PASS:powered-rotated-blocked-no-drops");
        verifyExplosions();
        verifyEscrowCommands();
        System.out.println("CT_WORLD_LOOT_PASS:attached-default-authored-empty-decay");
        pass("clean checkpoint distinguished from abrupt process exit; actual explosion and authored loot verified");
    }

    private void verifyMovingShaft(int index, boolean drops, boolean blocked) {
        var origin = CANNON.offset(16 * index, 32, 16);
        var destination = origin.east(5);
        var rule = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS);
        boolean previous = rule.get();
        try {
            rule.set(drops, server);
            level.setBlock(origin.below(), AllBlocks.MECHANICAL_BEARING.getDefaultState()
                    .setValue(BearingBlock.FACING, Direction.UP), 3);
            var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(origin.below());
            if (blocked) {
                placeShaft(origin, tier(TIER), Direction.Axis.X);
                level.setBlock(destination, Blocks.BEDROCK.defaultBlockState(), 3);
            } else {
                level.setBlock(origin, nativeBlock("powered_shaft_gametest_native").defaultBlockState()
                        .setValue(ShaftBlock.AXIS, Direction.Axis.X), 3);
            }
            bearing.assemble();
            var moving = level.getEntitiesOfClass(ControlledContraptionEntity.class, new AABB(origin).inflate(2));
            require(moving.size() == 1 && level.getBlockState(origin).isAir(), "Bearing did not capture shaft");
            var entity = moving.get(0);
            // Drive the native entity to a deterministic final pose in this tick.
            // The bearing performs the real spawn, storage setup and disassembly.
            entity.setPos(destination.getX(), destination.getY(), destination.getZ());
            entity.setAngle(90);
            bearing.disassemble();
            require(entity.isRemoved() && level.getBlockState(origin).isAir(), "Moving shaft left duplicate source");
            var loot = level.getEntitiesOfClass(ItemEntity.class, new AABB(destination).inflate(2));
            if (blocked) {
                require(level.getBlockState(destination).is(Blocks.BEDROCK), "Obstruction replaced");
                require(loot.size() == (drops ? 1 : 0), "Blocked shaft drop count " + loot.size());
                if (drops) {
                    var item = loot.get(0).getItem();
                    require(item.is(AllBlocks.SHAFT.get().asItem()) && item.getCount() == 1
                            && tier(TIER).equals(TierUpgradeItemData.getTier(item)), "Wrong moving shaft payment");
                }
            } else {
                var restored = level.getBlockState(destination);
                require(restored.is(nativeBlock("shaft_gametest_native"))
                        && restored.getValue(ShaftBlock.AXIS) == Direction.Axis.Z && loot.isEmpty(),
                        "Powered shaft did not restore as rotated ordinary shaft");
            }
        } finally {
            rule.set(previous, server);
        }
    }

    /** Isolated high-altitude fixtures, with real Minecraft explosion/drop evaluation. */
    private void verifyExplosions() {
        var origin = CANNON.offset(0, 16, 16);
        var rules = level.getGameRules();
        rules.getRule(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS).set(true, server);
        var decay = rules.getRule(net.minecraft.world.level.GameRules.RULE_TNT_EXPLOSION_DROP_DECAY);
        boolean prior = decay.get();
        try {
            decay.set(false, server);
            var attached = origin;
            force(attached, true);
            placeShaft(attached, tier(TIER), Direction.Axis.X);
            var drops = explode(attached, false);
            require(drops.size() == 1 && drops.get(0).is(AllBlocks.SHAFT.get().asItem())
                    && drops.get(0).getCount() == 1 && tier(TIER).equals(TierUpgradeItemData.getTier(drops.get(0))),
                    "Explosion lost or duplicated the authorized attached shaft: " + drops);

            var defaultPowered = nativeBlock("powered_shaft_gametest_native");
            var lowPowered = nativeBlock("powered_shaft_acceptance_low");
            var expectedShaft = nativeBlock("shaft_gametest_native").asItem();
            var position = origin.east(16);
            force(position, true);
            level.setBlock(position, defaultPowered.defaultBlockState().setValue(ShaftBlock.AXIS, Direction.Axis.X), 3);
            drops = explode(position, false);
            require(drops.size() == 1 && drops.get(0).is(expectedShaft) && drops.get(0).getCount() == 1,
                    "Default powered-shaft explosion did not return exactly its own shaft: " + drops);

            position = origin.east(32);
            force(position, true);
            level.setBlock(position, lowPowered.defaultBlockState().setValue(ShaftBlock.AXIS, Direction.Axis.X), 3);
            drops = explode(position, false);
            require(drops.size() == 1 && drops.get(0).is(Items.IRON_INGOT) && drops.get(0).getCount() == 1
                    && TierUpgradeItemData.getTier(drops.get(0)) == null,
                    "Powered shaft overrode authored loot or minted tier data: " + drops);

            position = origin.east(48);
            force(position, true);
            level.setBlock(position, lowPowered.defaultBlockState().setValue(ShaftBlock.AXIS, Direction.Axis.Z), 3);
            require(explode(position, false).isEmpty(), "An authored empty result minted an item");

            decay.set(true, server);
            position = origin.east(64);
            force(position, true);
            placeShaft(position, tier(TIER), Direction.Axis.X);
            drops = explode(position, true);
            require(drops.stream().mapToInt(ItemStack::getCount).sum() <= 1
                    && drops.stream().allMatch(stack -> stack.is(AllBlocks.SHAFT.get().asItem())
                            && tier(TIER).equals(TierUpgradeItemData.getTier(stack))),
                    "Native explosion decay minted or altered surviving loot: " + drops);
        } finally {
            decay.set(prior, server);
        }
    }

    private net.minecraft.world.level.block.Block nativeBlock(String path) {
        var id = ResourceLocation.tryParse("createtiers:" + path);
        var registry = net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        require(registry.containsKey(id), "Missing explosion fixture block " + id);
        return registry.get(id);
    }

    private java.util.List<ItemStack> explode(BlockPos position, boolean decay) {
        var area = new AABB(position).inflate(6);
        require(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "Non-isolated explosion fixture");
        level.explode(null, position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5,
                4.0f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        require(level.isEmptyBlock(position), "Explosion did not destroy its test block (decay=" + decay + ")");
        var items = level.getEntitiesOfClass(ItemEntity.class, area);
        var result = items.stream().map(entity -> entity.getItem().copy()).toList();
        items.forEach(ItemEntity::discard);
        return result;
    }

    private static final int BULK_CHUNKS = 4, PER_CHUNK = 64;
    private final StringBuilder measurements = new StringBuilder();
    private long placementNanos;
    private long[] small;

    // Use disjoint, flat regions so no prior chunk tickets can keep a sample resident.
    private BlockPos samplePos(int i) {
        return new BlockPos(4096 + (step / 2) * 1024 + (i / PER_CHUNK) * 16 + 2 * (i % 8),
                80, 4096 + 2 * (i / 8 % 8));
    }

    private void runBenchmark() {
        // Let the server finish ticket transitions and pending chunk writes before
        // shutdown. Stopping inside the same tick as a re-force can strand unloads.
        if (step == 4) {
            if (elapsed(60)) pass(measurements.toString());
            return;
        }
        int count = BULK_CHUNKS * PER_CHUNK;
        if (step == 0 || step == 2) {
            if (step == 0) small = benchmarkLookups();
            else expandRegistry();
            for (int i = 0; i < count; i += PER_CHUNK) force(samplePos(i), true);
            long start = System.nanoTime();
            for (int i = 0; i < count; i++)
                placeShaft(samplePos(i), i % 4 == 0 ? null : tier(TIER), Direction.Axis.Y);
            placementNanos = System.nanoTime() - start;
            for (int i = 0; i < count; i += PER_CHUNK) force(samplePos(i), false);
            next();
            return;
        }
        if (!elapsed(40)) return;
        for (int i = 0; i < count; i += PER_CHUNK)
            if (level.isLoaded(samplePos(i))) return;

        long start = System.nanoTime();
        for (int i = 0; i < count; i += PER_CHUNK) force(samplePos(i), true);
        for (int i = 0; i < count; i++) {
            var pos = samplePos(i);
            require(level.getBlockState(pos).is(AllBlocks.SHAFT.get())
                    && level.getBlockEntity(pos) instanceof IAttachedTierBlockEntity shaft
                    && java.util.Objects.equals(shaft.getAttachedTierId(), i % 4 == 0 ? null : TIER)
                    && java.util.Objects.equals(shaft.getAttachedTier(), i % 4 == 0 ? null : tier(TIER)),
                    "Lost or fabricated tier on bulk reload at " + pos);
        }
        long loadNanos = System.nanoTime() - start;
        String sample = " registrations=" + com.createtiers.api.TierUpgradeRegistry.size()
                + " chunks=" + BULK_CHUNKS + " shafts=" + count
                + " placement_ns=" + placementNanos + " reload_and_verify_ns=" + loadNanos;
        System.out.println("CT_WORLD_BULK_BENCHMARK:" + sample);
        measurements.append(sample);
        for (int i = 0; i < count; i += PER_CHUNK) force(samplePos(i), false);
        next();
    }

    private void expandRegistry() {
        // The benchmark modifies registries only in this disposable process.
        // It measures frozen index lookups against real registered Create items,
        // not startup time or every possible addon implementation.

        var tiers = new java.util.LinkedHashMap<ResourceLocation, Tier>();
        var upgrades = new java.util.ArrayList<com.createtiers.api.TierUpgradeRegistry.Registration>();
        for (int i = 0; i < 512; i++) {
            String name = "acceptance_bench_" + i;
            ResourceLocation id = ResourceLocation.tryParse("createtiers:" + name);
            tiers.put(id, new Tier(name, 1024, 4096));
            for (String target : new String[]{"shaft", "cogwheel", "large_cogwheel", "gearbox",
                    "clutch", "gearshift", "creative_motor", "rotation_speed_controller"})
                upgrades.add(new com.createtiers.api.TierUpgradeRegistry.Registration(
                        ResourceLocation.tryParse("create:" + target), id, false));
        }
        TierRegistry.unfreeze();
        TierRegistry.registerAll(tiers);
        TierRegistry.freeze();
        com.createtiers.api.TierUpgradeRegistry.unfreeze();
        com.createtiers.api.TierUpgradeRegistry.registerAll(upgrades);
        com.createtiers.api.TierUpgradeRegistry.validateTargets();
        com.createtiers.api.TierUpgradeRegistry.freeze();
        var large = benchmarkLookups();
        require(small[0] > 0 && large[0] > 0, "No measured lookup work");
        System.out.println("CT_WORLD_BENCHMARK:small_ns=" + small[0] + " large_ns=" + large[0]
                + " small_alias_ns=" + small[1] + " large_alias_ns=" + large[1]
                + " tiers=" + TierRegistry.size() + " registrations=" + com.createtiers.api.TierUpgradeRegistry.size());
        measurements.append(" frozen-index median ns per lookup pair: small=" + small[0] + "/" + small[1]
                + ", large=" + large[0] + "/" + large[1]);
    }

    private long[] benchmarkLookups() {
        var tiers = java.util.List.copyOf(TierRegistry.getAllTiers());
        var registered = TierRegistry.get(TIER);
        require(registered != null && !tiers.isEmpty(), "Empty benchmark registry");
        var shaft = AllBlocks.SHAFT.get();
        long[] reverse = new long[7], alias = new long[7];
        int iterations = 200_000;
        for (int run = -2; run < reverse.length; run++) {
            long start = System.nanoTime();
            int hits = 0;
            for (int i = 0; i < iterations; i++)
                if (TierRegistry.getId(tiers.get(i % tiers.size())) != null) hits++;
            long elapsed = System.nanoTime() - start;
            require(hits == iterations, "Frozen reverse lookup lost registered tiers");
            if (run >= 0) reverse[run] = elapsed / iterations;
            start = System.nanoTime();
            hits = 0;
            for (int i = 0; i < iterations; i++)
                if (com.createtiers.foundation.utility.AttachedTierAuthorization.isRegisteredForBlock(
                        shaft, registered)) hits++;
            elapsed = System.nanoTime() - start;
            require(hits == iterations, "Frozen block alias lookup lost authorization");
            if (run >= 0) alias[run] = elapsed / iterations;
        }
        java.util.Arrays.sort(reverse);
        java.util.Arrays.sort(alias);
        return new long[]{reverse[3], alias[3]};
    }

    // Sample the actual server events, including sessions shorter than a tick.
    public void session(net.minecraft.world.entity.player.Player player, boolean login) {
        if (!"handshake".equals(phase) || !(player instanceof net.minecraft.server.level.ServerPlayer client)
                || client.getServer() != server) return;
        if (login) {
            if (connected != null || (playerId != null && !playerId.equals(client.getUUID()))) invalidSession = true;
            playerId = client.getUUID();
            connected = client;
            joins++;
        } else {
            if (connected != client) invalidSession = true;
            connected = null;
        }
        System.out.println("CT_WORLD_ACCEPTANCE_" + (login ? "JOIN:" : "LEAVE:") + joins + ":" + client.getUUID());
    }

    private void runHandshake() {
        // The runner only requests shutdown after both independently launched
        // clients have exited and their nonce-scoped receipts were verified.
        if (Files.exists(run.resolve("handshake-finished"))) {
            require(joins == 2 && connected == null && !invalidSession && server.getPlayerList().getPlayers().isEmpty(), "Expected exactly two matching client joins; observed " + joins);
            pass("matching client joined/reconnected; mismatched registry did not join");
        }
    }

    // Independent lines in a different ticket region allow consumer-first
    // recovery here and source-first recovery for the edited network.
    private static final BlockPos REMOVED_SOURCE = MOTOR.south(1024);
    private static final BlockPos REDUCED_SOURCE = REMOVED_SOURCE.south(4);
    private static final BlockPos LATE_SOURCE = REMOVED_SOURCE.south(1024);
    private static final BlockPos LATE_LIMITER = LATE_SOURCE.east(NETWORK_SPAN);
    private static final BlockPos STALE_RECEIVER = LATE_LIMITER.east(NETWORK_SPAN);
    private static final BlockPos UNTIERED_SOURCE = LATE_SOURCE.south(3);
    private static final BlockPos UNTIERED_RECEIVER = STALE_RECEIVER.south(3);
    private static final BlockPos MORE_DEMAND = STALE_RECEIVER.south(6);
    private static final BlockPos LESS_DEMAND = STALE_RECEIVER.south(9);
    private static final BlockPos REVOKED_SOURCE = LATE_SOURCE.south(12);
    private static final BlockPos REVOKED_RECEIVER = STALE_RECEIVER.south(12);
    private static final int LONG_SPAN = 4 * NETWORK_SPAN;
    private static final BlockPos FAR_FAN = UNTIERED_SOURCE.east(LONG_SPAN + 1);
    private final java.util.List<KineticBlockEntity> evicting = new java.util.ArrayList<>();
    private KineticNetwork doomed;
    private UUID removalGeneration, capacityGeneration;

    private KineticNetwork networkAt(BlockPos pos) {
        var member = (KineticBlockEntity) level.getBlockEntity(pos);
        require(member != null, "Missing kinetic member at " + pos);
        var network = TierNetworkLookup.find(member);
        require(network != null, "Missing network at " + pos);
        return network;
    }

    // A loaded chunk can expose the saved network ID before Create has
    // initialized the block entity. Observe registration without creating
    // a network, loading neighbors, or waiting for a particular capacity.
    private boolean restartMembersReady(BlockPos... positions) {
        for (BlockPos pos : positions) {
            var chunk = TierNetworkLookup.loadedChunk(level, pos);
            var be = chunk == null ? null : chunk.getBlockEntities().get(pos);
            if (be instanceof KineticBlockEntity member) {
                var network = TierNetworkLookup.find(member);
                if (network != null && network.members.containsKey(member)) continue;
            }
            require(!elapsed(200), "Timed out waiting for Create to register " + pos + " in " + phase);
            return false;
        }
        return true;
    }

    private UUID authorizedGeneration(BlockPos source) {
        var network = networkAt(source);
        var remote = (KineticBlockEntity) level.getBlockEntity(source.east(NETWORK_SPAN));
        require(network.calculateCapacity() == tier(LOW).getMaxSU(), "Missing remote limiter");
        var stored = ((TierNetworkPersistenceAccess) network).createtiers$snapshotFor(remote);
        require(stored != null && TierNetworkData.get(level).matches(network.id, stored.snapshot().generation()),
                "Receiver did not have authorized generation before eviction");
        return stored.snapshot().generation();
    }

    private BlockPos fanAt(BlockPos motor) {
        return motor.west(2 * NETWORK_SPAN + 1);
    }

    private void addFan(BlockPos motor) {
        level.setBlock(fanAt(motor), AllBlocks.ENCASED_FAN.getDefaultState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.WEST), 3);
    }

    private void setupRestartNetworks() {
        // Both receivers unload before the middle shafts acquire a low tier.
        for (int x = 0; x <= LONG_SPAN; x += 16) force(LATE_SOURCE.east(x), true);
        for (var source : new BlockPos[]{LATE_SOURCE, UNTIERED_SOURCE, REVOKED_SOURCE}) {
            level.setBlock(source, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(CreativeMotorBlock.FACING, Direction.EAST), 3);
            for (int x = 1; x <= (source.equals(UNTIERED_SOURCE) ? LONG_SPAN : 2 * NETWORK_SPAN); x++)
                placeShaft(source.east(x), source.equals(LATE_SOURCE) && x == 2 * NETWORK_SPAN
                        ? tier(TIER) : null, Direction.Axis.X);
        }
        level.setBlock(FAR_FAN, AllBlocks.ENCASED_FAN.getDefaultState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.EAST), 3);
        // Reverse these networks so their fans can change while the motors are unloaded.
        for (var motor : new BlockPos[]{MORE_DEMAND, LESS_DEMAND}) {
            level.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(CreativeMotorBlock.FACING, Direction.WEST), 3);
            for (int x = 1; x <= 2 * NETWORK_SPAN; x++)
                placeShaft(motor.west(x), x == 2 * NETWORK_SPAN ? tier(TIER) : null, Direction.Axis.X);
        }
        addFan(LESS_DEMAND);
    }

    private void assertDemand(boolean changed) {
        BlockPos more = changed ? MORE_DEMAND : LESS_DEMAND;
        BlockPos less = changed ? LESS_DEMAND : MORE_DEMAND;
        require(networkAt(more).calculateStress() > 0 && networkAt(less).calculateStress() == 0,
                "Incorrect fan demand at motor ends, changed=" + changed);
    }

    private void runNetwork() {
        if (phase.equals("network-repeat")) {
            if (step == 0) {
                force(STALE_RECEIVER, true);
                next();
            } else if (step == 1 && elapsed(30)) {
                require(!level.isLoaded(REVOKED_SOURCE), "Source loaded before consumer");
                assertRetired(REVOKED_RECEIVER);
                force(LATE_SOURCE, true);
                next();
            } else if (step == 2 && elapsed(40)) {
                step = 4;
                stepTick = ticks;
            } else if (step >= 4) runPreTierReturns(true);
        } else if (phase.equals("network-disconnected")) {
            runDisconnectedRestart();
        } else if (phase.equals("network-seed")) {
            if (step == 0) {
                for (int x = 0; x <= NETWORK_SPAN; x += 16) force(MOTOR.east(x), true);
                level.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                        .setValue(CreativeMotorBlock.FACING, Direction.EAST), 3);
                for (int x = 1; x <= NETWORK_SPAN; x++)
                    placeShaft(MOTOR.east(x), x == 1 ? tier(LOW) : x == NETWORK_SPAN ? tier(TIER) : null, Direction.Axis.X);
                next();
            } else if (step == 1 && elapsed(40)) {
                assertNetwork(true);
                originalMotor = (KineticBlockEntity) level.getBlockEntity(MOTOR);
                var network = TierNetworkLookup.find((KineticBlockEntity) level.getBlockEntity(RECEIVER));
                for (int i = 0; i < 100; i++) network.calculateCapacity();
                long start = System.nanoTime();
                for (int i = 0; i < 1000; i++) network.calculateCapacity();
                System.out.println("CT_WORLD_NETWORK_BENCHMARK:members=" + network.getSize()
                        + " mean_ns=" + (System.nanoTime() - start) / 1000);
                for (int x = 0; x < NETWORK_SPAN; x += 16) force(MOTOR.east(x), false);
                next();
            } else if (step == 2 && ticks % 100 == 0 && !originalMotor.isRemoved()) {
                System.out.println("CT_WORLD_UNLOAD_PENDING:span=" + NETWORK_SPAN + " motor="
                        + level.getChunkSource().getChunkDebugData(new ChunkPos(MOTOR)).replace('\n', ' ')
                        + " forced=" + level.getForcedChunks().contains(new ChunkPos(MOTOR).toLong()));
            } else if (step == 2 && originalMotor.isRemoved() && !level.isLoaded(MOTOR)) {
                assertNetwork(false);
                require(!level.isLoaded(MOTOR), "Capacity query reacquired the unloaded generator chunk");
                next();
            } else if (step == 3 && elapsed(20)) {
                require(!level.isLoaded(MOTOR), "Generator chunk reloaded without a ticket");
                assertNetwork(false);
                pass("real generator chunk unloaded; offline limiting tier and raw capacity retained");
            }
        } else {
            if (step == 0) {
                force(RECEIVER, true);
                require(!level.isLoaded(MOTOR), "Partial restart unexpectedly loaded distant generator");
                next();
            } else if (step == 1 && elapsed(30)) {
                require(!level.isLoaded(MOTOR), "Receiver restart loaded distant generator");
                if (!restartMembersReady(RECEIVER)) return;
                assertNetwork(false);
                for (int x = 0; x <= NETWORK_SPAN; x += 16) force(MOTOR.east(x), true);
                next();
            } else if (step == 2 && elapsed(40)) {
                assertNetwork(true);
                // Split the real live network after restart, not a synthetic members map.
                level.destroyBlock(MOTOR.east(NETWORK_SPAN / 2), false);
                next();
            } else if (step == 3 && elapsed(40)) {
                var receiver = (KineticBlockEntity) level.getBlockEntity(RECEIVER);
                var motor = (KineticBlockEntity) level.getBlockEntity(MOTOR);
                require(receiver != null && motor != null && receiver.getTheoreticalSpeed() == 0,
                        "Disconnected receiver retained phantom kinetic speed");
                var disconnected = TierNetworkLookup.find(receiver);
                require(disconnected == null || disconnected.calculateCapacity() == 0,
                        "Disconnected network retained phantom generation");
                require(disconnected == null || disconnected != TierNetworkLookup.find(motor),
                        "Physical split did not separate network membership");
                placeShaft(MOTOR.east(NETWORK_SPAN / 2), null, Direction.Axis.X);
                next();
            } else if (step == 4 && elapsed(40)) {
                assertNetwork(true);
                var receiver = (KineticBlockEntity) level.getBlockEntity(RECEIVER);
                var motor = (KineticBlockEntity) level.getBlockEntity(MOTOR);
                require(receiver.getTheoreticalSpeed() != 0 && TierNetworkLookup.find(receiver) == TierNetworkLookup.find(motor),
                        "Reconnected network failed to merge/recover speed");
                System.out.println("CT_WORLD_NETWORK_TOPOLOGY_PASS:split-merge");
                // Move the only limiting tier to the remote end before eviction.
                ((IAttachedTierBlockEntity) receiver).setAttachedTier(tier(LOW));
                ((IAttachedTierBlockEntity) level.getBlockEntity(MOTOR.east())).clearAttachedTier();
                level.setBlock(RECEIVER.east(), AllBlocks.ENCASED_FAN.getDefaultState()
                        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.EAST), 3);
                setupRestartNetworks();
                for (int x = 0; x <= NETWORK_SPAN; x += 16) force(REMOVED_SOURCE.east(x), true);
                for (var source : new BlockPos[]{REMOVED_SOURCE, REDUCED_SOURCE}) {
                    level.setBlock(source, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                            .setValue(CreativeMotorBlock.FACING, Direction.EAST), 3);
                    for (int x = 1; x <= NETWORK_SPAN; x++)
                        placeShaft(source.east(x), x == NETWORK_SPAN ? tier(LOW) : null, Direction.Axis.X);
                }
                next();
            } else if (step == 5 && elapsed(40)) {
                assertNetwork(true);
                require(networkAt(MOTOR).calculateStress() > 0, "Remote fan must consume stress");
                require(networkAt(LATE_SOURCE).calculateCapacity() == tier(TIER).getMaxSU(), "Missing initial high cap");
                var untiered = networkAt(UNTIERED_RECEIVER);
                require(untiered.calculateCapacity() > tier(LOW).getMaxSU()
                        && ((TierNetworkPersistenceAccess) untiered).createtiers$snapshotFor(
                                (KineticBlockEntity) level.getBlockEntity(UNTIERED_RECEIVER)) == null,
                        "Expected an entirely untiered network");
                assertDemand(false);
                require(networkAt(REVOKED_RECEIVER).calculateCapacity() > 0
                        && networkAt(FAR_FAN) == untiered && untiered.calculateStress() > 0, "Invalid pre-tier load");
                // A demoted chunk may still be awaiting its actual unload callback.
                for (var pos : new BlockPos[]{RECEIVER, REMOVED_SOURCE.east(NETWORK_SPAN),
                        REDUCED_SOURCE.east(NETWORK_SPAN), REVOKED_RECEIVER, STALE_RECEIVER,
                        UNTIERED_RECEIVER, MORE_DEMAND, LESS_DEMAND, FAR_FAN})
                    evicting.add((KineticBlockEntity) level.getBlockEntity(pos));
                for (int x = NETWORK_SPAN + 16; x <= LONG_SPAN; x += 16) force(LATE_SOURCE.east(x), false);
                removalGeneration = authorizedGeneration(REMOVED_SOURCE);
                capacityGeneration = authorizedGeneration(REDUCED_SOURCE);
                for (int x = 16; x <= NETWORK_SPAN; x += 16) {
                    force(MOTOR.east(x), false);
                    force(REMOVED_SOURCE.east(x), false);
                }
                next();
            } else if (step == 6 && elapsed(80) && evicting.stream().allMatch(be ->
                    be.isRemoved() && !level.isLoaded(be.getBlockPos()))) {
                var motor = (KineticBlockEntity) level.getBlockEntity(MOTOR);
                require(networkAt(MOTOR).calculateCapacity() == tier(LOW).getMaxSU(), "Lost remote cap");
                var data = TierNetworkData.get(level);
                ((IAttachedTierBlockEntity) level.getBlockEntity(LATE_LIMITER)).setAttachedTier(tier(LOW));
                ((IAttachedTierBlockEntity) level.getBlockEntity(UNTIERED_SOURCE.east(NETWORK_SPAN)))
                        .setAttachedTier(tier(LOW));
                ((IAttachedTierBlockEntity) level.getBlockEntity(REVOKED_SOURCE.east())).setAttachedTier(tier(LOW));
                addFan(MORE_DEMAND);
                require(level.destroyBlock(fanAt(LESS_DEMAND), false), "Could not remove remote fan");
                long removalId = networkAt(REMOVED_SOURCE).id;
                require(data.matches(removalId, removalGeneration), "Removal precondition already invalidated");
                require(level.destroyBlock(REMOVED_SOURCE, false), "Could not remove the isolated generator");
                require(!data.matches(removalId, removalGeneration), "Generator removal retained authorization");

                var reduced = networkAt(REDUCED_SOURCE);
                var source = (KineticBlockEntity) level.getBlockEntity(REDUCED_SOURCE);
                require(data.matches(reduced.id, capacityGeneration), "Reduction precondition already invalidated");
                reduced.updateCapacityFor(source, reduced.sources.get(source));
                require(data.matches(reduced.id, capacityGeneration), "No-op capacity update invalidated generation");
                reduced.updateCapacityFor(source, reduced.sources.get(source) / 2);
                require(!data.matches(reduced.id, capacityGeneration), "Reduced output retained authorization");
                // Exercise native add/remove directly so the remote shaft stays unloaded.
                var network = TierNetworkLookup.find(motor);
                placeShaft(MOTOR.south(2), null, Direction.Axis.X);
                var extra = (KineticBlockEntity) level.getBlockEntity(MOTOR.south(2));
                network.add(extra);
                require(network.calculateCapacity() == tier(LOW).getMaxSU(), "Addition bypassed offline tier");
                network.remove(extra);
                require(network.calculateCapacity() == tier(LOW).getMaxSU(), "Removal bypassed offline tier");
                require(!level.isLoaded(RECEIVER), "Membership edit loaded the receiver");
                force(REMOVED_SOURCE, false);
                force(MOTOR, false);
                next();
            } else if (step == 7 && elapsed(40)) {
                // Attaching the tier detaches the shaft until Create rebuilds it on tick.
                require(networkAt(LATE_SOURCE).calculateCapacity() == tier(LOW).getMaxSU(), "Late limiter not applied");
                require(networkAt(UNTIERED_SOURCE).calculateCapacity() == tier(LOW).getMaxSU(), "First tier not applied");
                require(networkAt(fanAt(MORE_DEMAND)).calculateStress() > 0
                        && networkAt(fanAt(LESS_DEMAND).east()).calculateStress() == 0, "Remote fan edit failed");
                doomed = networkAt(REVOKED_SOURCE);
                require(doomed.calculateCapacity() == tier(LOW).getMaxSU(), "Missing tier before source removal");
                require(level.destroyBlock(REVOKED_SOURCE, false), "Could not remove motor");
                System.out.println("CT_WORLD_REMOVAL:remaining=" + doomed.members.size() + " resident="
                        + doomed.members.keySet().stream().filter(be -> level.isLoaded(be.getBlockPos())).count());
                var partial = networkAt(UNTIERED_SOURCE);
                require(partial.getSize() == LONG_SPAN + 2 && partial.calculateStress() > 0,
                        "First tier omitted pre-tier demand or membership");
                System.out.println("CT_WORLD_PRETIER_SAVE:size=" + partial.getSize() + " live=" + partial.members.size()
                        + " stress=" + partial.calculateStress() + " expectedSize=" + (LONG_SPAN + 2));
                for (int x = 0; x <= NETWORK_SPAN; x += 16) force(LATE_SOURCE.east(x), false);
                next();
            } else if (step == 8 && elapsed(40)) {
                require(!level.isLoaded(STALE_RECEIVER), "Late tier change loaded the stale receiver");
                doomed.calculateStress();
                long live = doomed.members.keySet().stream().filter(be -> !be.isRemoved()
                        && level.isLoaded(be.getBlockPos())).count();
                System.out.println("CT_WORLD_REMOVAL:settled=" + doomed.members.size() + " resident=" + live
                        + " seed=" + TierNetworkData.get(level).seed(doomed.id, null));
                require(live == 0 && TierNetworkData.get(level).revoked(doomed.id),
                        "Generator removal failed to retain revocation after eviction");
                require(!level.isLoaded(RECEIVER) && !level.isLoaded(REMOVED_SOURCE.east(NETWORK_SPAN)),
                        "Receiver loaded before save");
                pass("separate topology edit, generator removal and capacity reduction with receivers unloaded");
            }
        }
    }

    private void assertRetired(BlockPos pos) {
        var member = (KineticBlockEntity) level.getBlockEntity(pos);
        require(member != null && !member.hasSource() && !member.hasNetwork()
                        && member.getTheoreticalSpeed() == 0 && TierNetworkLookup.find(member) == null,
                "Retired consumer retained a kinetic link at " + pos);
    }

    private void runDisconnectedRestart() {
        if (step == 0) {
            force(STALE_RECEIVER, true);
            force(REMOVED_SOURCE.east(NETWORK_SPAN), true);
            force(MOTOR, true);
            next();
        } else if (step == 1 && elapsed(30)) {
            require(!level.isLoaded(REMOVED_SOURCE) && !level.isLoaded(RECEIVER), "Unexpected endpoint loaded");
            if (!restartMembersReady(MOTOR, REDUCED_SOURCE.east(NETWORK_SPAN),
                    STALE_RECEIVER, UNTIERED_RECEIVER, MORE_DEMAND, LESS_DEMAND)) return;
            assertRetired(REVOKED_RECEIVER);
            assertRetired(REMOVED_SOURCE.east(NETWORK_SPAN));
            System.out.println("CT_WORLD_REVOKED:detached-and-stopped");
            require(networkAt(REDUCED_SOURCE.east(NETWORK_SPAN)).calculateCapacity() == 0,
                    "Credited stale output after source reduction");
            require(!level.isLoaded(LATE_SOURCE) && !level.isLoaded(LATE_LIMITER)
                    && networkAt(STALE_RECEIVER).calculateCapacity() == 0, "Stale consumer credited offline power");
            require(networkAt(UNTIERED_RECEIVER).calculateCapacity() == 0, "Native-only consumer credited power");
            assertDemand(true);
            System.out.println("CT_WORLD_NETWORK_DEMAND_PASS:added-and-removed-fans");
            force(LATE_SOURCE, true);
            System.out.println("CT_WORLD_NETWORK_SOURCE_PASS:consumer-first-restart");
            require(networkAt(MOTOR).calculateCapacity() == tier(LOW).getMaxSU(), "Lost offline cap after edit");
            for (int x = 0; x <= NETWORK_SPAN; x += 16) {
                force(MOTOR.east(x), true);
                force(REMOVED_SOURCE.east(x), true);
            }
            next();
        } else if (step == 2 && elapsed(40)) {
            var firstTier = networkAt(UNTIERED_SOURCE);
            require(!level.isLoaded(LATE_LIMITER) && firstTier == networkAt(UNTIERED_RECEIVER)
                    && firstTier.calculateCapacity() == tier(LOW).getMaxSU(), "First offline tier bypassed");
            assertDemand(true);
            System.out.println("CT_WORLD_NETWORK_FIRST_TIER_PASS:native-only-consumer");
            var late = networkAt(LATE_SOURCE);
            require(!level.isLoaded(LATE_LIMITER) && late == networkAt(STALE_RECEIVER)
                    && late.calculateCapacity() == tier(LOW).getMaxSU(), "Returning motor bypassed late offline limiter");
            System.out.println("CT_WORLD_NETWORK_LATE_LIMIT_PASS:consumer-motor-limiter");
            require(level.isEmptyBlock(REMOVED_SOURCE), "Generator removal did not persist");
            var restored = networkAt(MOTOR);
            require(restored == networkAt(RECEIVER.east()) && restored.members.size() == NETWORK_SPAN + 2
                    && restored.getSize() == restored.members.size(), "Returning members counted twice");
            float fanStress = restored.getActualStressOf((KineticBlockEntity) level.getBlockEntity(RECEIVER.east()));
            require(fanStress > 0 && restored.calculateStress() == fanStress, "Returning fan stress counted twice");
            ((IAttachedTierBlockEntity) level.getBlockEntity(RECEIVER)).clearAttachedTier();
            require(restored.calculateCapacity() > tier(LOW).getMaxSU(), "Obsolete offline cap survived restoration");
            System.out.println("CT_WORLD_NETWORK_RECONCILIATION_PASS:count-stress-limits");
            startFactory();
            next();
        } else if (step == 3 && elapsed(80)) {
            verifyMill(MOTOR.south(4), 64);
            verifyMill(MOTOR.south(8), 512);
            System.out.println("CT_WORLD_FACTORY_PASS:millstone-64-512");
            next();
        } else if (step >= 4) {
            runPreTierReturns(false);
        }
    }

    private void runPreTierReturns(boolean reverse) {
        if (!elapsed(5)) return;
        int index = step - 4;
        int chunks = 2 * NETWORK_SPAN / 16;
        if (index > chunks && !reverse) {
            if (elapsed(60)) pass("verified native-only returns with limiter unloaded");
            return;
        }
        var network = networkAt(UNTIERED_SOURCE);
        if (index <= chunks) {
            float capacity = network.calculateCapacity();
            System.out.println("CT_WORLD_PRETIER_RETURN:index=" + index + " size=" + network.getSize()
                    + " live=" + network.members.size() + " capacity=" + capacity + " stress=" + network.calculateStress());
            require(network.getSize() == LONG_SPAN + 2 && network.calculateStress() > 0,
                    "Lost pre-tier members or stress at " + index);
            require(!level.isLoaded(LATE_LIMITER) && capacity == tier(LOW).getMaxSU(),
                    "Lost offline tier during partial return at " + index);
            if (index < chunks) {
                int offset = reverse ? LONG_SPAN - 16 * index : 2 * NETWORK_SPAN + 16 * (index + 1);
                force(UNTIERED_SOURCE.east(offset), true);
                next();
                return;
            }
            require(network.getSize() == LONG_SPAN + 2, "Incorrect partial membership");
            float demand = network.getActualStressOf((KineticBlockEntity) level.getBlockEntity(FAR_FAN));
            require(demand > 0 && network.calculateStress() == demand, "Incorrect partial fan debit");
            if (!reverse) {
                for (int x = 0; x <= LONG_SPAN; x += 16) force(LATE_SOURCE.east(x), false);
            } else {
                for (int x = 0; x <= 2 * NETWORK_SPAN; x += 16) force(LATE_SOURCE.east(x), true);
                require(level.isEmptyBlock(REVOKED_SOURCE), "Removed motor still present");
                // The eastern shaft still carries its real 512 SU restriction.
                // Reuse the position with a fresh, ordinary load on the west.
                placeShaft(REVOKED_SOURCE.west(), null, Direction.Axis.X);
                level.setBlock(REVOKED_SOURCE, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                        .setValue(CreativeMotorBlock.FACING, Direction.WEST), 3);
            }
            next();
        } else if (elapsed(60)) {
            require(network.members.size() == LONG_SPAN + 2 && network.getSize() == network.members.size(),
                    "Wrong final membership");
            float demand = network.getActualStressOf((KineticBlockEntity) level.getBlockEntity(FAR_FAN));
            require(demand > 0 && network.calculateStress() == demand, "Wrong final stress");
            ((IAttachedTierBlockEntity) level.getBlockEntity(UNTIERED_SOURCE.east(NETWORK_SPAN))).clearAttachedTier();
            require(network.calculateCapacity() > tier(LOW).getMaxSU(), "Phantom limiter after full return");
            var replacement = networkAt(REVOKED_SOURCE);
            require(replacement.id == REVOKED_SOURCE.asLong() && replacement == networkAt(REVOKED_SOURCE.west()),
                    "Replacement motor did not reuse the network ID");
            require(!TierNetworkData.get(level).revoked(replacement.id), "Replacement source still revoked");
            require(replacement.calculateCapacity() > tier(LOW).getMaxSU(), "Unrelated limit followed the reused ID");
            System.out.println("CT_WORLD_NETWORK_REPEAT_PASS:reverse-order");
            pass("reverse reload, exact counts and limiter retirement");
        }
    }

    private void startFactory() {
        // This world is disposable. Keep the startup profile identical across
        // recovery boots and authorize only the two components under test.
        TierUpgradeRegistry.unfreeze();
        try {
            for (String id : new String[]{"creative_motor", "millstone"})
                TierUpgradeRegistry.register(ResourceLocation.tryParse("create:" + id), TIER, false);
            TierUpgradeRegistry.validateTargets();
        } finally {
            TierUpgradeRegistry.freeze();
        }
        startMill(MOTOR.south(4), false);
        startMill(MOTOR.south(8), true);
    }

    private void startMill(BlockPos pos, boolean upgraded) {
        level.setBlock(pos, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, Direction.UP), 3);
        level.setBlock(pos.above(), AllBlocks.MILLSTONE.getDefaultState(), 3);
        var motor = (CreativeMotorBlockEntity) level.getBlockEntity(pos);
        var mill = (MillstoneBlockEntity) level.getBlockEntity(pos.above());
        if (upgraded) {
            ((IAttachedTierBlockEntity) motor).setAttachedTier(tier(TIER));
            ((IAttachedTierBlockEntity) mill).setAttachedTier(tier(TIER));
        }
        motor.generatedSpeed.setValue(upgraded ? 512 : 64);
        mill.inputInv.setStackInSlot(0, new ItemStack(Items.WHEAT));
    }

    private void verifyMill(BlockPos pos, int rpm) {
        var mill = (MillstoneBlockEntity) level.getBlockEntity(pos.above());
        require(mill != null && Math.abs(mill.getSpeed()) == rpm, "Millstone failed to receive " + rpm + " RPM");
        require(mill.inputInv.getStackInSlot(0).isEmpty(), "Millstone did not process wheat");
        int flour = 0;
        for (int i = 0; i < mill.outputInv.getSlots(); i++) {
            var output = mill.outputInv.getStackInSlot(i);
            if (output.is(AllItems.WHEAT_FLOUR.get())) flour += output.getCount();
        }
        require(flour > 0, "Native milling recipe produced no flour at " + rpm + " RPM");
    }

    private void assertNetwork(boolean fullyLoaded) {
        var be = level.getBlockEntity(RECEIVER);
        require(be instanceof KineticBlockEntity, "Missing far receiver");
        var network = TierNetworkLookup.find((KineticBlockEntity) be);
        require(network != null, "Far receiver lost native network");
        var stored = ((TierNetworkPersistenceAccess) network).createtiers$snapshotFor((KineticBlockEntity) be);
        require(stored != null && stored.snapshot().rawCapacity() > tier(LOW).getMaxSU(),
                "Lost raw generator capacity (loaded=" + fullyLoaded + ")");
        float cap = network.calculateCapacity();
        require(cap == tier(LOW).getMaxSU(), "Lost effective unloaded tier cap: " + cap);
    }
}
