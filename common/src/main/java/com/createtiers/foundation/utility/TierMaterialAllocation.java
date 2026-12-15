package com.createtiers.foundation.utility;

import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Complete-shot allocation shared by the printer and checklist. Slots with
 * identical matching predicates and capacities are interchangeable. Split their
 * aggregate role counts rather than enumerating every permutation of tools.
 */
public final class TierMaterialAllocation {
    // A deterministic work limit (matching, graph construction, edge scans and
    // expansion), not a limit on the number of material units. General addon
    // predicates with heterogeneous tool capacities are not polynomial in all
    // cases. Fail closed rather than hold the server thread indefinitely.
    static final long WORK_LIMIT = 2_000_000L;
    private TierMaterialAllocation() {}

    public record Demand(ItemRequirement.StackRequirement requirement, int count) {
        public boolean damage() { return requirement.usage == ItemRequirement.ItemUseType.DAMAGE; }
    }

    public record Plan(int[][] assigned, int[] available, long total, boolean supported,
                       long work, int groups, int explored) {
        public boolean complete(List<Demand> demands) {
            if (!supported) return false;
            for (int i = 0; i < demands.size(); i++)
                if (available[i] != demands.get(i).count()) return false;
            return true;
        }
    }

    public static List<Demand> demands(List<ItemRequirement.StackRequirement> required) {
        return required.stream().map(r -> new Demand(r, r.stack.isEmpty() ? 0 : r.stack.getCount())).toList();
    }

    public static Plan allocate(List<Demand> demands, List<ItemStack> stock) {
        return allocate(demands, stock, 0);
    }

    static Plan allocate(List<Demand> demands, List<ItemStack> stock, long preparationWork) {
        Budget budget = new Budget();
        try {
            budget.spend(preparationWork);
            return new Search(demands, stock, budget).solve();
        } catch (WorkLimit ignored) {
            // An incomplete search must never be advertised as a payable plan.
            return new Plan(new int[0][], new int[demands.size()], 0, false, budget.used, 0, 0);
        }
    }

    private static final class WorkLimit extends RuntimeException {
        WorkLimit() { super(null, null, false, false); }
    }

    static final class Budget {
        long used;

        long remaining() { return WORK_LIMIT - used; }

        boolean trySpend(long amount) {
            if (amount < 0 || amount > remaining()) return false;
            used += amount;
            return true;
        }

        void spend(long amount) {
            if (!trySpend(amount)) throw new WorkLimit();
        }
    }

    private record Key(BitSet matches, int consume, int damage) {}
    private record Group(Key key, List<Integer> slots) {
        int size() { return slots.size(); }
    }
    private record Range(int[] lo, int[] hi) {}
    private record Flow(int[][] assigned, int[] available, long total) {}

    private static final class Search {
        final List<Demand> demands;
        final List<Group> groups;
        final int stockSize;
        final Budget budget;
        final long requested;
        int explored;

        Search(List<Demand> demands, List<ItemStack> stock, Budget budget) {
            this.demands = demands;
            this.stockSize = stock.size();
            this.budget = budget;
            budget.spend((long) demands.size() + stock.size());
            // Check the full predicate matrix/output expansion before allocating
            // any graph or dense result. Empty/ineligible slots make no groups.
            budget.spend((long) demands.size() * stock.size());
            requested = demands.stream().mapToLong(Demand::count).sum();
            Map<Key, Group> grouped = new LinkedHashMap<>();
            for (int j = 0; j < stock.size(); j++) {
                ItemStack stack = stock.get(j);
                if (stack.isEmpty()) continue;
                BitSet matches = new BitSet(demands.size());
                int consume = 0, damage = 0;
                for (int i = 0; i < demands.size(); i++) {
                    Demand d = demands.get(i);
                    if (d.count() <= 0 || d.damage() && !stack.isDamageableItem()
                            || !d.requirement().matches(stack)) continue;
                    matches.set(i);
                    if (d.damage())
                        damage = (int) Math.min(Integer.MAX_VALUE,
                                Math.max(0L, (long) stack.getMaxDamage() - stack.getDamageValue() + 1));
                    else consume = stack.getCount();
                }
                if (consume == 0 && damage == 0) continue;
                Key key = new Key(matches, consume, damage);
                grouped.computeIfAbsent(key, k -> new Group(k, new ArrayList<>())).slots().add(j);
            }
            groups = List.copyOf(grouped.values());
        }

        Plan solve() {
            int n = demands.size(), m = groups.size();
            int[] lo = new int[m], hi = new int[m];
            for (int j = 0; j < m; j++) {
                Group group = groups.get(j);
                if (group.key().consume() != 0) hi[j] = group.size();
                if (group.key().damage() == 0) lo[j] = group.size();
            }
            ArrayDeque<Range> pending = new ArrayDeque<>();
            pending.push(new Range(lo, hi));
            Flow bestConsume = null, bestDamage = null;
            long best = -1;
            while (!pending.isEmpty()) {
                budget.spend(1L + m);
                explored++;
                Range range = pending.pop();
                Flow consume = flow(false, range);
                Flow damage = flow(true, range);
                long upper = consume.total() + damage.total();
                if (upper <= best) continue;
                int conflict = -1;
                for (int j = 0; j < m; j++) {
                    Group group = groups.get(j);
                    long c = usedSlots(consume, j, group.key().consume());
                    long d = usedSlots(damage, j, group.key().damage());
                    if (c + d > group.size()) {
                        conflict = j;
                        break;
                    }
                }
                if (conflict < 0) {
                    best = upper;
                    bestConsume = consume;
                    bestDamage = damage;
                    if (best == requested) break;
                    continue;
                }
                Group group = groups.get(conflict);
                // A resource-aware upper bound: one physical slot cannot supply
                // both roles. Weight consumption and damage by their reciprocal
                // capacities in the conflicting group, then bound all groups.
                if (weightedBound(consume.total(), damage.total(), range,
                        group.key().damage(), group.key().consume()) <= best) continue;

                int lower = range.lo()[conflict], higher = range.hi()[conflict];
                if (lower >= higher) throw new IllegalStateException("Inconsistent group allocation");
                int mid = lower + (higher - lower) / 2;
                budget.spend(4L * m);
                int[] lowHi = range.hi().clone(), highLo = range.lo().clone();
                lowHi[conflict] = mid;
                highLo[conflict] = mid + 1;
                // Explore the larger per-slot contribution first. Each split
                // partitions group counts, not identities of individual tools.
                Range low = new Range(range.lo(), lowHi), high = new Range(highLo, range.hi());
                if (group.key().damage() >= group.key().consume()) {
                    pending.push(high);
                    pending.push(low);
                } else {
                    pending.push(low);
                    pending.push(high);
                }
            }
            if (bestConsume == null)
                return new Plan(new int[n][0], new int[n], 0, true, budget.used, m, explored);
            budget.spend((long) n * stockSize);
            int[][] assigned = new int[n][stockSize];
            int[] available = new int[n];
            for (int j = 0; j < m; j++) {
                Group group = groups.get(j);
                int used = expand(bestConsume, j, group, group.key().consume(), 0, assigned);
                expand(bestDamage, j, group, group.key().damage(), used, assigned);
            }
            for (int i = 0; i < n; i++) available[i] = bestConsume.available()[i] + bestDamage.available()[i];
            return new Plan(assigned, available, best, true, budget.used, m, explored);
        }

        private long usedSlots(Flow flow, int column, int capacity) {
            if (capacity == 0) return 0;
            long used = 0;
            budget.spend(demands.size());
            for (int[] row : flow.assigned()) used += row[column];
            return (used + capacity - 1) / capacity;
        }

        private int expand(Flow flow, int column, Group group, int capacity, int offset, int[][] output) {
            if (capacity == 0) return offset;
            int slot = offset, remaining = capacity;
            budget.spend(demands.size());
            for (int i = 0; i < demands.size(); i++) {
                int amount = flow.assigned()[i][column];
                while (amount > 0) {
                    budget.spend(1);
                    int count = Math.min(amount, remaining);
                    output[i][group.slots().get(slot)] = count;
                    amount -= count;
                    remaining -= count;
                    if (remaining == 0) { slot++; remaining = capacity; }
                }
            }
            return slot + (remaining < capacity ? 1 : 0);
        }

        private long weightedBound(long consume, long damage, Range range, long wc, long wd) {
            budget.spend(groups.size());
            try {
                long capacity = 0;
                for (int j = 0; j < groups.size(); j++) {
                    Group g = groups.get(j);
                    long c = Math.multiplyExact(wc, (long) g.key().consume());
                    long d = Math.multiplyExact(wd, (long) g.key().damage());
                    int k = c >= d ? range.hi()[j] : range.lo()[j];
                    capacity = Math.addExact(capacity, Math.addExact(Math.multiplyExact(c, k),
                            Math.multiplyExact(d, g.size() - k)));
                }
                // Maximize the unweighted fulfilled-unit count under this
                // capacity constraint: spend the cheaper units first.
                if (wc <= wd) {
                    long first = Math.min(consume, capacity / wc);
                    return first + Math.min(damage, (capacity - first * wc) / wd);
                }
                long first = Math.min(damage, capacity / wd);
                return first + Math.min(consume, (capacity - first * wd) / wc);
            } catch (ArithmeticException overflow) {
                // Overflow must only weaken a bound, never prune a valid plan.
                return consume + damage;
            }
        }

        private Flow flow(boolean wear, Range range) {
            int n = demands.size(), m = groups.size(), sink = n + m + 1;
            budget.spend((long) n * m + n + m);
            Network net = new Network(sink + 1, budget);
            Edge[][] links = new Edge[n][m];
            for (int i = 0; i < n; i++) {
                Demand d = demands.get(i);
                if (d.damage() != wear || d.count() <= 0) continue;
                net.add(0, i + 1, d.count());
                for (int j = 0; j < m; j++) {
                    Group g = groups.get(j);
                    if (g.key().matches().get(i) && (wear
                            ? g.key().damage() > 0 && range.lo()[j] < g.size()
                            : g.key().consume() > 0 && range.hi()[j] > 0))
                        links[i][j] = net.add(i + 1, n + j + 1, d.count());
                }
            }
            for (int j = 0; j < m; j++) {
                Group g = groups.get(j);
                long capacity = wear
                        ? (long) g.key().damage() * (g.size() - range.lo()[j])
                        : (long) g.key().consume() * range.hi()[j];
                if (capacity > 0) net.add(n + j + 1, sink, capacity);
            }
            long total = net.maxFlow(0, sink);
            budget.spend((long) n * m);
            int[][] assigned = new int[n][m];
            int[] available = new int[n];
            for (int i = 0; i < n; i++)
                for (int j = 0; j < m; j++)
                    if (links[i][j] != null) {
                        assigned[i][j] = (int) links[i][j].reverse.capacity;
                        available[i] += assigned[i][j];
                    }
            return new Flow(assigned, available, total);
        }
    }

    private static final class Edge {
        final int to;
        long capacity;
        Edge reverse;
        Edge(int to, long capacity) { this.to = to; this.capacity = capacity; }
    }

    /** Integral augmenting paths, including reverse edges to reroute broad matches. */
    private static final class Network {
        final List<List<Edge>> edges = new ArrayList<>();
        final Budget budget;
        Network(int count, Budget budget) {
            this.budget = budget;
            budget.spend(count);
            for (int i = 0; i < count; i++) edges.add(new ArrayList<>());
        }

        Edge add(int from, int to, long capacity) {
            budget.spend(2);
            Edge forward = new Edge(to, capacity), reverse = new Edge(from, 0);
            forward.reverse = reverse;
            reverse.reverse = forward;
            edges.get(from).add(forward);
            edges.get(to).add(reverse);
            return forward;
        }

        long maxFlow(int source, int sink) {
            long result = 0;
            int[] previous = new int[edges.size()];
            Edge[] via = new Edge[edges.size()];
            while (true) {
                budget.spend(edges.size());
                Arrays.fill(previous, -1);
                previous[source] = source;
                ArrayDeque<Integer> queue = new ArrayDeque<>();
                queue.add(source);
                while (!queue.isEmpty() && previous[sink] < 0) {
                    int from = queue.remove();
                    for (Edge edge : edges.get(from)) {
                        budget.spend(1);
                        if (edge.capacity <= 0 || previous[edge.to] >= 0) continue;
                        previous[edge.to] = from;
                        via[edge.to] = edge;
                        queue.add(edge.to);
                    }
                }
                if (previous[sink] < 0) return result;
                long count = Long.MAX_VALUE;
                for (int at = sink; at != source; at = previous[at]) {
                    budget.spend(1);
                    count = Math.min(count, via[at].capacity);
                }
                for (int at = sink; at != source; at = previous[at]) {
                    budget.spend(1);
                    via[at].capacity -= count;
                    via[at].reverse.capacity += count;
                }
                result += count;
            }
        }
    }
}
