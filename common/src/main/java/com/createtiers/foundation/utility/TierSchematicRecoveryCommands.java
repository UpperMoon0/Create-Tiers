package com.createtiers.foundation.utility;

import com.createtiers.CreateTiers;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import java.util.UUID;

public final class TierSchematicRecoveryCommands {
    private TierSchematicRecoveryCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("recovery")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("list")
                .executes(ctx -> list(ctx.getSource(), 0))
                .then(Commands.argument("page", IntegerArgumentType.integer(0))
                    .executes(ctx -> list(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))))
            .then(Commands.literal("escrow")
                .executes(ctx -> escrow(ctx.getSource(), 0))
                .then(Commands.argument("page", IntegerArgumentType.integer(0))
                    .executes(ctx -> escrow(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))))
            .then(Commands.literal("inspect")
                .then(Commands.argument("transaction", StringArgumentType.word())
                    .executes(ctx -> inspect(ctx.getSource(), StringArgumentType.getString(ctx, "transaction")))))
            .then(Commands.literal("inspect_escrow")
                .then(Commands.argument("entry", StringArgumentType.word())
                    .executes(ctx -> inspectEscrow(ctx.getSource(), StringArgumentType.getString(ctx, "entry")))))
            .then(Commands.literal("acknowledge_escrow")
                .requires(source -> source.hasPermission(4))
                .then(Commands.argument("entry", StringArgumentType.word())
                    .then(Commands.argument("fingerprint", StringArgumentType.word())
                        .executes(ctx -> acknowledgeEscrow(ctx.getSource(),
                                StringArgumentType.getString(ctx, "entry"),
                                StringArgumentType.getString(ctx, "fingerprint"))))))
            .then(Commands.literal("acknowledge")
                .requires(source -> source.hasPermission(4))
                .then(Commands.argument("transaction", StringArgumentType.word())
                    .then(Commands.argument("fingerprint", StringArgumentType.word())
                        .executes(ctx -> acknowledge(ctx.getSource(),
                                StringArgumentType.getString(ctx, "transaction"),
                                StringArgumentType.getString(ctx, "fingerprint"))))));
    }

    private static void output(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }

    private static int list(CommandSourceStack source, int page) {
        var records = TierSchematicJournal.get(source.getLevel()).list(page, 20);
        output(source, "Ambiguous transactions, page " + page + ": " + records.size());
        for (var record : records)
            output(source, record.id() + " " + record.dimension() + " origin="
                    + BlockPos.of(record.origin()) + " target=" + BlockPos.of(record.target()));
        return records.size();
    }

    private static int escrow(CommandSourceStack source, int page) {
        var queue = TierSchematicEscrowData.get(source.getLevel());
        var records = queue.entriesForInspection(page, 20);
        output(source, "Retained escrow entries in current dimension, page " + page + ": " + records.size());
        for (var record : records) {
            output(source, record.summary());
            output(source, "dimension=" + source.getLevel().dimension().location() + " "
                    + queue.details(record.entry(), record.evidence()));
            output(source, bounded(record.evidence().toString()));
        }
        return records.size();
    }

    private static String bounded(String value) {
        return value.length() <= 4096 ? value : value.substring(0, 4096)
                + "... (complete evidence retained in world journal)";
    }

    private static int inspect(CommandSourceStack source, String value) {
        try {
            var record = TierSchematicJournal.get(source.getLevel()).inspect(UUID.fromString(value));
            if (record == null) { source.sendFailure(Component.literal("Unknown unresolved transaction")); return 0; }
            output(source, record.id() + " " + record.dimension() + " " + record.operation()
                    + " origin=" + BlockPos.of(record.origin()) + " target=" + BlockPos.of(record.target()));
            output(source, bounded(record.evidence()));
            output(source, "Fingerprint: " + TierSchematicJournal.confirmation(record)
                    + ". Acknowledge only after manually reconciling the saved inventory and world.");
            return 1;
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal("Invalid transaction UUID"));
            return 0;
        }
    }

    private static int inspectEscrow(CommandSourceStack source, String value) {
        try {
            UUID id = UUID.fromString(value);
            var entry = TierSchematicEscrowData.get(source.getLevel()).inspectConflict(id);
            if (entry == null) {
                source.sendFailure(Component.literal("Unknown quarantined escrow entry"));
                return 0;
            }
            output(source, "Quarantined escrow " + id + " in " + source.getLevel().dimension().location());
            output(source, TierSchematicEscrowData.get(source.getLevel()).details(id, entry));
            output(source, bounded(entry.toString()));
            output(source, "Dry-run fingerprint: " + TierSchematicIdentity.fingerprint(entry)
                    + ". Acknowledge only after verifying ownership; this never spawns items.");
            return 1;
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal("Invalid escrow entry UUID"));
            return 0;
        }
    }

    private static int acknowledgeEscrow(CommandSourceStack source, String value, String fingerprint) {
        try {
            UUID id = UUID.fromString(value);
            if (!TierSchematicEscrowData.get(source.getLevel()).acknowledgeConflict(
                    source.getLevel(), id, fingerprint, source.getTextName())) {
                source.sendFailure(Component.literal("Unknown quarantined entry or fingerprint mismatch"));
                return 0;
            }
            CreateTiers.LOGGER.warn("Schematic escrow acknowledged by {}: {}", source.getTextName(), id);
            output(source, "Acknowledged quarantined escrow " + id + "; no refund was issued.");
            return 1;
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal("Invalid escrow entry UUID"));
            return 0;
        }
    }

    private static int acknowledge(CommandSourceStack source, String value, String fingerprint) {
        try {
            UUID id = UUID.fromString(value);
            if (!TierSchematicJournal.get(source.getLevel()).acknowledge(id, fingerprint, source.getTextName())) {
                source.sendFailure(Component.literal("Unknown transaction or evidence fingerprint mismatch"));
                return 0;
            }
            CreateTiers.LOGGER.warn("Schematic recovery acknowledged by {}: {}", source.getTextName(), id);
            output(source, "Acknowledged " + id + "; no item or world mutation was performed.");
            return 1;
        } catch (IllegalArgumentException ex) {
            source.sendFailure(Component.literal("Invalid transaction UUID"));
            return 0;
        }
    }
}
