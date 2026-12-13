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

    private final List<Cost> costs = new ArrayList<>();
    private final List<ItemStack> stock = new ArrayList<>();
    private boolean tierSensitive;
    private boolean blockedBelt;

    public void clear() {
        costs.clear();
        stock.clear();
        tierSensitive = false;
        blockedBelt = false;
    }

    public void warnUnsupportedBelt() { blockedBelt = true; }

    public boolean hasTierRequirements() { return tierSensitive || blockedBelt; }

    public void require(ItemRequirement itemRequirement) {
        if (itemRequirement.isInvalid() || itemRequirement.isEmpty()) return;
        for (var requirement : itemRequirement.getRequiredItems()) {
            if (requirement.stack.isEmpty()) continue;
            if (requirement instanceof TierSchematicRequirements.TierRequirement) tierSensitive = true;
            Cost found = null;
            for (Cost cost : costs) {
                if (sameMaterial(cost.requirement, requirement)) {
                    found = cost;
                    break;
                }
            }
            if (found == null) costs.add(new Cost(requirement));
            else found.count += requirement.stack.getCount();
        }
    }

    private static boolean sameMaterial(ItemRequirement.StackRequirement a, ItemRequirement.StackRequirement b) {
        if (a.usage != b.usage) return false;
        if (a == b) return true;
        if (a instanceof TierSchematicRequirements.TierRequirement first
                && b instanceof TierSchematicRequirements.TierRequirement second)
            return first.sameMaterial(second);
        if (a.getClass() == ItemRequirement.StackRequirement.class
                && b.getClass() == ItemRequirement.StackRequirement.class)
            return a.stack.is(b.stack.getItem());
        if (a.getClass() == ItemRequirement.StrictNbtStackRequirement.class
                && b.getClass() == ItemRequirement.StrictNbtStackRequirement.class)
            return a.matches(b.stack) && b.matches(a.stack);
        // Never merge an addon's arbitrary predicates just because their display stacks match.
        return false;
    }

    public void collect(ItemStack stack) {
        if (!stack.isEmpty() && costs.stream().anyMatch(c -> c.requirement.matches(stack)))
            stock.add(stack.copy());
    }

    public List<Row> rows() {
        // Reserve specific costs before broad predicates. A physical stack is
        // allocated only once, including BlockItem aliases of a placed variant.
        List<Cost> ordered = new ArrayList<>(costs);
        ordered.sort(Comparator.comparingInt(c ->
                c.requirement.getClass() == ItemRequirement.StackRequirement.class ? 1 : 0));
        List<ItemStack> remaining = stock.stream().map(ItemStack::copy).toList();
        List<Row> rows = new ArrayList<>();
        for (Cost cost : ordered) {
            int available = 0;
            boolean damage = cost.requirement.usage == ItemRequirement.ItemUseType.DAMAGE;
            for (ItemStack stack : remaining) {
                if (available >= cost.count) break;
                if (stack.isEmpty() || !cost.requirement.matches(stack)) continue;
                if (damage) {
                    if (!stack.isDamageableItem()) continue;
                    // Track remaining usable durability on the copied inventory.
                    int uses = Math.min(cost.count - available,
                            Math.max(0, stack.getMaxDamage() - stack.getDamageValue() + 1));
                    available += uses;
                    if (stack.getDamageValue() + uses > stack.getMaxDamage()) stack.shrink(1);
                    else stack.setDamageValue(stack.getDamageValue() + uses);
                } else {
                    int consumed = Math.min(cost.count - available, stack.getCount());
                    available += consumed;
                    stack.shrink(consumed);
                }
            }
            rows.add(new Row(cost.requirement.stack.copy(), cost.count, available, damage,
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
        if (blockedBelt)
            warnings.add(Component.translatable("createtiers.schematic.unsupported_belt").withStyle(ChatFormatting.RED));
        return warnings;
    }

    public List<MutableComponent> bookPages(boolean blocksNotLoaded) {
        List<MutableComponent> pages = new ArrayList<>(warnings(blocksNotLoaded));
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
