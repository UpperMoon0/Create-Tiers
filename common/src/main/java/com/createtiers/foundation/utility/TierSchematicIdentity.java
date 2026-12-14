package com.createtiers.foundation.utility;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.TreeSet;
import java.util.UUID;

/** Stable identity for records that predate the transaction format. */
public final class TierSchematicIdentity {
    private TierSchematicIdentity() {}

    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static void text(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }

    private static void visit(MessageDigest digest, Tag tag) {
        digest.update(tag.getId());
        if (tag instanceof CompoundTag compound) {
            text(digest, Integer.toString(compound.size()));
            for (String key : new TreeSet<>(compound.getAllKeys())) {
                text(digest, key);
                visit(digest, compound.get(key));
            }
        } else if (tag instanceof ListTag list) {
            text(digest, Integer.toString(list.size()));
            for (Tag value : list) visit(digest, value);
        } else {
            // Primitive and array SNBT is deterministic. Compound key order is
            // deliberately handled above, not delegated to HashMap iteration.
            text(digest, tag.toString());
        }
    }

    public static String fingerprint(Tag tag) {
        MessageDigest digest = digest();
        visit(digest, tag);
        return HexFormat.of().formatHex(digest.digest());
    }

    public static UUID scoped(String... components) {
        MessageDigest digest = digest();
        text(digest, "createtiers-schematic-identity-v1");
        for (String component : components) text(digest, component);
        return UUID.nameUUIDFromBytes(digest.digest());
    }
}
