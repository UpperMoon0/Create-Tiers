package com.createtiers.foundation.utility;

import com.createtiers.api.Tier;
import com.createtiers.api.TierRegistry;
import com.createtiers.foundation.item.TierUpgradeItemData;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.schematics.cannon.MaterialChecklist;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.utility.CreateLang;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/** Checklist rows use the same predicates the survival cannon will actually extract with. */
public final class TierMaterialChecklist {
    private static final class Cost {
        final ItemRequirement.StackRequirement requirement;
        int count;
        Cost(ItemRequirement.StackRequirement requirement) {
            this.requirement = requirement;
            count = requirement.stack.getCount();
        }
    }

    public record Row(ItemStack stack, int required, int available, boolean damage, boolean tierSensitive) {
        public int missing() { return Math.max(0, required - available); }

        MutableComponent text(boolean book) {
            MutableComponent name = stack.getHoverName().copy();
            Tier tier = TierUpgradeItemData.getTier(stack);
            if (tierSensitive && tier != null)
                name.append(Component.translatable("createtiers.schematic.material.tier",
                        tier.getDisplayName(), TierRegistry.getId(tier).toString()));
            else if (tierSensitive && !(stack.getItem() instanceof net.minecraft.world.item.BlockItem block
                    && block.getBlock() instanceof com.createtiers.content.kinetics.TieredShaftBlock))
                name.append(Component.translatable("createtiers.schematic.material.plain"));
            name.setStyle(Style.EMPTY.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM,
                    new HoverEvent.ItemStackInfo(stack))));
            if (book && missing() == 0) name.append(" ✓");
            name.withStyle(missing() == 0 ? ChatFormatting.DARK_GREEN : ChatFormatting.BLUE);
            return name.append(Component.translatable(damage
                    ? "createtiers.schematic.material.uses" : "createtiers.schematic.material.stock",
                    available, required).withStyle(ChatFormatting.GRAY));
        }
    }

    // A native written book has at most 100 pages. Reserve space for all
    // warning pages and use the smaller of the book/clipboard row limits.
    // Never produce a giant unchecked tooltip or a truncated "all paid" list.
    private static final int MAX_ROWS = (100 - 3) * Math.min(
            MaterialChecklist.MAX_ENTRIES_PER_PAGE, MaterialChecklist.MAX_ENTRIES_PER_CLIPBOARD_PAGE);

    private record MaterialKey(ItemRequirement.ItemUseType usage, Class<?> predicate, Object identity) {}

    private final List<Cost> costs = new ArrayList<>();
    private final Map<IndexedKey, Cost> indexed = new HashMap<>();
    private final List<ItemStack> stock = new ArrayList<>();
    private boolean tierSensitive;
    private boolean blockedBelt;
    private boolean preparationUnsupported;
    private long preparationWork;
    private TierMaterialAllocation.Plan cachedAllocation;

    private static final class PreparationLimit extends RuntimeException {
        PreparationLimit() { super(null, null, false, false); }
    }

    // Count equality probes too, so adversarial metadata hash collisions cannot
    // turn bounded preparation into another quadratic path.
    private final class IndexedKey {
        final Object key;
        final int hash;
        IndexedKey(Object key) {
            this.key = key;
            hash = key.hashCode();
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            charge(1);
            return other instanceof TierMaterialChecklist.IndexedKey indexedKey && key.equals(indexedKey.key);
        }
    }

    private void charge(long work) {
        if (work < 0 || work > TierMaterialAllocation.WORK_LIMIT - preparationWork) throw new PreparationLimit();
        preparationWork += work;
    }

    private void unsupported() {
        preparationUnsupported = true;
        cachedAllocation = null;
        costs.clear();
        indexed.clear();
        stock.clear();
    }

    /** Charge inventory discovery against the same budget used by checklist preparation and allocation. */
    public boolean chargeInventoryWork(long work) {
        if (preparationUnsupported) return false;
        try {
            charge(work);
            return true;
        } catch (PreparationLimit limit) {
            unsupported();
            return false;
        }
    }

    public void markInventoryUnsupported() {
        unsupported();
    }

    private TierMaterialAllocation.Plan allocation() {
        if (cachedAllocation == null) {
            List<TierMaterialAllocation.Demand> demands = costs.stream()
                    .map(c -> new TierMaterialAllocation.Demand(c.requirement, c.count)).toList();
            cachedAllocation = TierMaterialAllocation.allocate(demands, stock, preparationWork);
        }
        return cachedAllocation;
    }

    public boolean supported() {
        return !preparationUnsupported && allocation().supported();
    }

    public boolean preparationUnsupported() { return preparationUnsupported; }

    public long preparationWork() { return preparationWork; }

    public void clear() {
        cachedAllocation = null;
        costs.clear();
        indexed.clear();
        stock.clear();
        tierSensitive = false;
        blockedBelt = false;
        preparationUnsupported = false;
        preparationWork = 0;
    }

    public void warnUnsupportedBelt() { blockedBelt = true; }

    public boolean hasTierRequirements() { return tierSensitive || blockedBelt || !supported(); }

    public void require(ItemRequirement itemRequirement) {
        if (preparationUnsupported || itemRequirement.isInvalid() || itemRequirement.isEmpty()) return;
        cachedAllocation = null;
        try {
            for (var requirement : itemRequirement.getRequiredItems()) {
                charge(1);
                if (requirement.stack.isEmpty()) continue;
                if (requirement.getClass() != ItemRequirement.StackRequirement.class
                        || requirement.usage == ItemRequirement.ItemUseType.DAMAGE) tierSensitive = true;
                Object key = semanticKey(requirement);
                IndexedKey lookup = key == null ? null : new IndexedKey(key);
                Cost found = lookup == null ? null : indexed.get(lookup);
                if (found == null) {
                    if (costs.size() >= MAX_ROWS) throw new PreparationLimit();
                    Cost cost = new Cost(requirement);
                    costs.add(cost);
                    if (lookup != null) indexed.put(lookup, cost);
                } else {
                    long count = (long) found.count + requirement.stack.getCount();
                    if (count > Integer.MAX_VALUE) throw new PreparationLimit();
                    found.count = (int) count;
                }
            }
        } catch (PreparationLimit limit) {
            unsupported();
        }
    }

    private static Object semanticKey(ItemRequirement.StackRequirement requirement) {
        if (requirement instanceof TierSchematicRequirements.TierRequirement tier)
            return tier.checklistIdentity();
        Class<?> type = requirement.getClass();
        if (type == ItemRequirement.StackRequirement.class)
            return new MaterialKey(requirement.usage, type, requirement.stack.getItem());
        if (type == ItemRequirement.StrictNbtStackRequirement.class)
            return new MaterialKey(requirement.usage, type, TierChecklistIdentity.strict(requirement.stack));
        // Arbitrary predicates are never equated by their display stack or
        // class. Append directly; no scan over previously recorded costs.
        return null;
    }

    public void collect(ItemStack stack) {
        if (preparationUnsupported || stack.isEmpty() || costs.isEmpty()) return;
        cachedAllocation = null;
        try {
            charge(1);
            // The allocator needs at least this many compatibility checks and
            // slots. Refuse before retaining an input it cannot possibly solve.
            long slots = (long) stock.size() + 1;
            if (slots * (costs.size() + 1L) > TierMaterialAllocation.WORK_LIMIT - preparationWork)
                throw new PreparationLimit();
            stock.add(stack.copy());
        } catch (PreparationLimit limit) {
            unsupported();
        }
    }

    public List<Row> rows() {
        if (!supported()) return List.of();
        TierMaterialAllocation.Plan plan = allocation();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < costs.size(); i++) {
            Cost cost = costs.get(i);
            rows.add(new Row(cost.requirement.stack.copy(), cost.count, plan.available()[i],
                    cost.requirement.usage == ItemRequirement.ItemUseType.DAMAGE,
                    cost.requirement instanceof TierSchematicRequirements.TierRequirement));
        }
        rows.sort(Comparator.comparing((Row r) -> r.missing() == 0)
                .thenComparing(r -> r.stack().getDescriptionId())
                .thenComparing(r -> {
                    Tier tier = TierUpgradeItemData.getTier(r.stack());
                    return tier == null ? "" : TierRegistry.getId(tier).toString();
                }));
        return List.copyOf(rows);
    }

    private List<MutableComponent> warnings(boolean blocksNotLoaded) {
        List<MutableComponent> warnings = new ArrayList<>();
        if (blocksNotLoaded)
            warnings.add(CreateLang.translateDirect("materialChecklist.blocksNotLoaded").withStyle(ChatFormatting.RED));
        if (!supported())
            warnings.add(Component.translatable("createtiers.schematic.unsupported_allocation").withStyle(ChatFormatting.RED));
        if (blockedBelt)
            warnings.add(Component.translatable("createtiers.schematic.unsupported_belt").withStyle(ChatFormatting.RED));
        return warnings;
    }

    public List<MutableComponent> bookPages(boolean blocksNotLoaded) {
        List<MutableComponent> pages = new ArrayList<>(warnings(blocksNotLoaded));
        if (!supported()) return pages;
        List<Row> rows = rows();
        for (int i = 0; i < rows.size(); i += MaterialChecklist.MAX_ENTRIES_PER_PAGE) {
            MutableComponent page = Component.empty();
            for (int j = i; j < Math.min(i + MaterialChecklist.MAX_ENTRIES_PER_PAGE, rows.size()); j++)
                page.append(rows.get(j).text(true)).append("\n");
            pages.add(page);
        }
        if (pages.isEmpty()) pages.add(Component.empty());
        return pages;
    }

    public List<List<ClipboardEntry>> clipboardPages(boolean blocksNotLoaded) {
        List<List<ClipboardEntry>> pages = new ArrayList<>();
        for (MutableComponent warning : warnings(blocksNotLoaded))
            pages.add(List.of(new ClipboardEntry(false, warning)));
        if (!supported()) return pages;
        List<Row> rows = rows();
        for (int i = 0; i < rows.size(); i += MaterialChecklist.MAX_ENTRIES_PER_CLIPBOARD_PAGE) {
            List<ClipboardEntry> page = new ArrayList<>();
            for (int j = i; j < Math.min(i + MaterialChecklist.MAX_ENTRIES_PER_CLIPBOARD_PAGE, rows.size()); j++) {
                Row row = rows.get(j);
                page.add(new ClipboardEntry(row.missing() == 0, row.text(false))
                        .displayItem(row.stack().copy(), row.damage() ? 0 : row.missing()));
            }
            pages.add(page);
        }
        if (pages.isEmpty()) pages.add(new ArrayList<>());
        return pages;
    }
}
