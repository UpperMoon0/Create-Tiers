package com.createtiers.foundation.utility;

import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Shared complete-shot/checklist allocator. Maximum flow accounts for overlapping
 * predicates without guessing specificity from requirement classes or slot order.
 * A tool assigned to durability cannot also be consumed by the same transaction.
 */
public final class TierMaterialAllocation {
    private TierMaterialAllocation() {}

    public record Demand(ItemRequirement.StackRequirement requirement, int count) {
        public boolean damage() { return requirement.usage == ItemRequirement.ItemUseType.DAMAGE; }
    }

    public record Plan(int[][] assigned, int[] available, long total) {
        public boolean complete(List<Demand> demands) {
            for (int i = 0; i < demands.size(); i++)
                if (available[i] != demands.get(i).count()) return false;
            return true;
        }
    }

    public static List<Demand> demands(List<ItemRequirement.StackRequirement> required) {
        return required.stream().map(r -> new Demand(r, r.stack.isEmpty() ? 0 : r.stack.getCount())).toList();
    }

    public static Plan allocate(List<Demand> demands, List<ItemStack> stock) {
        return new Search(demands, stock).solve();
    }

    private static final class Search {
        final List<Demand> demands;
        final List<ItemStack> stock;
        final boolean[][] matches;
        final int[] consume, damage;
        final byte[] roles;
        final long requested;
        Plan best;

        Search(List<Demand> demands, List<ItemStack> stock) {
            this.demands = demands;
            this.stock = stock;
            matches = new boolean[demands.size()][stock.size()];
            consume = new int[stock.size()];
            damage = new int[stock.size()];
            roles = new byte[stock.size()];
            long total = 0;
            for (int i = 0; i < demands.size(); i++) {
                Demand d = demands.get(i);
                total += d.count();
                for (int j = 0; j < stock.size(); j++) {
                    ItemStack s = stock.get(j);
                    matches[i][j] = !s.isEmpty() && d.count() > 0 && d.requirement().matches(s)
                            && (!d.damage() || s.isDamageableItem());
                    if (matches[i][j]) {
                        if (d.damage()) damage[j] = Math.max(0, s.getMaxDamage() - s.getDamageValue() + 1);
                        else consume[j] = s.getCount();
                    }
                }
            }
            requested = total;
        }

        Plan solve() {
            // Iterative branch-and-bound: only branch on slots actually double
            // allocated by the relaxed flows. No recursion per item or durability use.
            ArrayDeque<byte[]> pending = new ArrayDeque<>();
            pending.push(roles.clone());
            while (!pending.isEmpty()) {
                byte[] restriction = pending.pop();
                Plan c = flow(false, restriction);
                Plan d = flow(true, restriction);
                long upper = c.total() + d.total();
                if (best != null && upper <= best.total()) continue;
                int conflict = -1;
                for (int j = 0; j < stock.size(); j++) {
                    boolean used = false, worn = false;
                    for (int i = 0; i < demands.size(); i++) {
                        used |= c.assigned()[i][j] > 0;
                        worn |= d.assigned()[i][j] > 0;
                    }
                    if (used && worn) { conflict = j; break; }
                }
                if (conflict >= 0) {
                    byte[] onlyConsume = restriction.clone(), onlyDamage = restriction.clone();
                    onlyConsume[conflict] = 1;
                    onlyDamage[conflict] = 2;
                    pending.push(onlyDamage);
                    pending.push(onlyConsume);
                    continue;
                }
                int[][] assigned = new int[demands.size()][stock.size()];
                int[] available = new int[demands.size()];
                for (int i = 0; i < demands.size(); i++) {
                    assigned[i] = demands.get(i).damage() ? d.assigned()[i] : c.assigned()[i];
                    available[i] = c.available()[i] + d.available()[i];
                }
                best = new Plan(assigned, available, upper);
                if (upper == requested) break;
            }
            return best == null ? new Plan(new int[demands.size()][stock.size()], new int[demands.size()], 0) : best;
        }

        private Plan flow(boolean wear, byte[] restriction) {
            int n = demands.size(), m = stock.size(), sink = n + m + 1;
            Network net = new Network(sink + 1);
            Edge[][] links = new Edge[n][m];
            for (int i = 0; i < n; i++) {
                Demand d = demands.get(i);
                if (d.damage() != wear || d.count() <= 0) continue;
                net.add(0, i + 1, d.count());
                for (int j = 0; j < m; j++) {
                    if (matches[i][j] && (wear ? damage[j] > 0 && restriction[j] != 1
                            : consume[j] > 0 && restriction[j] != 2))
                        links[i][j] = net.add(i + 1, n + j + 1, d.count());
                }
            }
            for (int j = 0; j < m; j++) {
                int capacity = wear ? damage[j] : consume[j];
                if (capacity > 0 && restriction[j] != (wear ? 1 : 2))
                    net.add(n + j + 1, sink, capacity);
            }
            long total = net.maxFlow(0, sink);
            int[][] assigned = new int[n][m];
            int[] available = new int[n];
            for (int i = 0; i < n; i++)
                for (int j = 0; j < m; j++)
                    if (links[i][j] != null) {
                        assigned[i][j] = links[i][j].reverse.capacity;
                        available[i] += assigned[i][j];
                    }
            return new Plan(assigned, available, total);
        }
    }

    private static final class Edge {
        final int to;
        int capacity;
        Edge reverse;
        Edge(int to, int capacity) { this.to = to; this.capacity = capacity; }
    }

    /** Integral augmenting paths, including reverse edges to reroute broad matches. */
    private static final class Network {
        final List<List<Edge>> edges = new ArrayList<>();
        Network(int count) { for (int i = 0; i < count; i++) edges.add(new ArrayList<>()); }

        Edge add(int from, int to, int capacity) {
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
                Arrays.fill(previous, -1);
                previous[source] = source;
                ArrayDeque<Integer> queue = new ArrayDeque<>();
                queue.add(source);
                while (!queue.isEmpty() && previous[sink] < 0) {
                    int from = queue.remove();
                    for (Edge edge : edges.get(from)) {
                        if (edge.capacity <= 0 || previous[edge.to] >= 0) continue;
                        previous[edge.to] = from;
                        via[edge.to] = edge;
                        queue.add(edge.to);
                    }
                }
                if (previous[sink] < 0) return result;
                int count = Integer.MAX_VALUE;
                for (int at = sink; at != source; at = previous[at])
                    count = Math.min(count, via[at].capacity);
                for (int at = sink; at != source; at = previous[at]) {
                    via[at].capacity -= count;
                    via[at].reverse.capacity += count;
                }
                result += count;
            }
        }
    }
}
