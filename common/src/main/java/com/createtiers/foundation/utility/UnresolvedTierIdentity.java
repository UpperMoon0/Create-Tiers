package com.createtiers.foundation.utility;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** Inactive, versioned metadata. Never grants a tier or replacement authorization. */
public record UnresolvedTierIdentity(ResourceLocation blockId, ResourceLocation tierId,
                                     ResourceLocation replacementSourceId) {
    public static final String KEY = "CreateTiersUnresolvedIdentity";
    private static final int VERSION = 1;

    public static ResourceLocation blockId(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock());
    }

    public static ResourceLocation parse(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_STRING) ? ResourceLocation.tryParse(tag.getString(key)) : null;
    }

    public static UnresolvedTierIdentity of(BlockState state, ResourceLocation tier, ResourceLocation source) {
        return tier == null && source == null ? null : new UnresolvedTierIdentity(blockId(state), tier, source);
    }

    public static UnresolvedTierIdentity read(CompoundTag container, BlockState state) {
        if (!container.contains(KEY, Tag.TAG_COMPOUND)) return null;
        CompoundTag tag = container.getCompound(KEY);
        ResourceLocation block = parse(tag, "Block");
        if (tag.getInt("Version") != VERSION || block == null || !block.equals(blockId(state))) return null;
        return of(state, parse(tag, "Tier"), parse(tag, "Source"));
    }

    public void write(CompoundTag container) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", VERSION);
        tag.putString("Block", blockId.toString());
        if (tierId != null) tag.putString("Tier", tierId.toString());
        if (replacementSourceId != null) tag.putString("Source", replacementSourceId.toString());
        container.put(KEY, tag);
    }

    public UnresolvedTierIdentity withoutTier() {
        return replacementSourceId == null ? null : new UnresolvedTierIdentity(blockId, null, replacementSourceId);
    }

    public UnresolvedTierIdentity withoutSource() {
        return tierId == null ? null : new UnresolvedTierIdentity(blockId, tierId, null);
    }
}
