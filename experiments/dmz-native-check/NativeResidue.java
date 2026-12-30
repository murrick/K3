package org.kanger;

import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeEndpoint;
import org.kanger.PassObservation.NativePair;
import org.kanger.PassObservation.NativeRule;

/** Frozen inputs for depth-first native selection; no stored Cartesian product. */
record NativeResidue(Set<NativeEndpoint> candidates, PassObservation observation,
                     List<NativeSeparation.Row> rows, Map<NativeEndpoint, NativeSeparation.Area> areas,
                     Set<NativeEndpoint> fixedBlocked) {
    @FunctionalInterface
    interface Visitor {
        void visit(Variant variant) throws Exception;
    }

    record Variant(Set<NativeEndpoint> roots, Set<NativeEndpoint> selected,
                   Set<NativeEndpoint> included, Set<NativeEndpoint> omitted) {
        Variant {
            roots = Set.copyOf(roots);
            selected = Set.copyOf(selected);
            included = Set.copyOf(included);
            omitted = Set.copyOf(omitted);
        }
    }

    NativeResidue {
        candidates = Set.copyOf(candidates);
        rows = List.copyOf(rows);
        areas = Map.copyOf(areas);
        fixedBlocked = Set.copyOf(fixedBlocked);
    }

    static NativeResidue distribute(PassObservation observation, List<NativeSeparation.Row> rows,
            Map<NativeEndpoint, NativeSeparation.Area> areas, Set<NativeEndpoint> fixedBlocked) {
        Set<NativeEndpoint> candidates = new HashSet<>();
        observation.rules().forEach((endpoint, rule) -> {
            if (rule.membership() != Membership.FIXED) candidates.add(endpoint);
        });
        candidates.removeAll(areas.keySet());
        candidates.removeAll(fixedBlocked);
        for (var area : areas.values()) {
            if (usable(area)) candidates.removeAll(area.members());
        }

        return new NativeResidue(candidates, observation, rows, areas, fixedBlocked);
    }

    @FunctionalInterface
    interface Budget {
        void enter() throws Exception;
    }

    /** Diagnostics use the same traversal with the budget disabled. */
    int visit(Visitor visitor) throws Exception {
        return cursor().resume(() -> {}, visitor);
    }

    Cursor cursor() {
        return new Cursor();
    }

    private record Prefix(Set<NativeEndpoint> roots, Set<NativeEndpoint> selected, Set<NativeEndpoint> stopped) {}

    private static final class Frame {
        final Prefix prefix;
        int choice;

        Frame(Prefix prefix) {
            this.prefix = prefix;
        }
    }

    /** Keeps one DFS path, and advances a leaf only after its visitor returns. */
    final class Cursor {
        private final List<NativeSeparation.Row> movableRows =
                rows.stream().filter(row -> row.kind() != NativeSeparation.Kind.FIXED).toList();
        private final ArrayDeque<Frame> path = new ArrayDeque<>();
        private boolean started;
        private int rejected;

        int resume(Budget budget, Visitor visitor) throws Exception {
            if (!started) {
                budget.enter();
                started = true;
                if (movableRows.isEmpty() || rows.stream().anyMatch(row ->
                        fixed(observation, row.pair().left()) && fixed(observation, row.pair().right()))) {
                    rejected++;
                } else {
                    path.push(new Frame(new Prefix(Set.of(), Set.of(), fixedBlocked)));
                }
            }

            while (!path.isEmpty()) {
                var frame = path.peek();
                var prefix = frame.prefix;
                int depth = path.size() - 1;
                if (depth == movableRows.size()) {
                    rejected += finish(prefix.roots(), prefix.selected(), prefix.stopped(), visitor);
                    path.pop();
                    continue;
                }

                var pair = movableRows.get(depth).pair();
                boolean covered = prefix.roots().contains(pair.left()) || prefix.roots().contains(pair.right());
                if (frame.choice == (covered ? 1 : 2)) {
                    path.pop();
                    continue;
                }
                // Charge attempts before advancing, including rejected prefixes.
                budget.enter();
                int choice = frame.choice++;
                Prefix next = covered ? prefix : extend(prefix, choice == 0 ? pair.left() : pair.right());
                if (next == null) rejected++;
                else path.push(new Frame(next));
            }
            return rejected;
        }
    }

    private Prefix extend(Prefix prefix, NativeEndpoint endpoint) {
        var area = areas.get(endpoint);
        if (!usable(area)) return null;
        Set<NativeEndpoint> roots = new LinkedHashSet<>(prefix.roots());
        roots.add(endpoint);
        Set<NativeEndpoint> selected = new HashSet<>(prefix.selected());
        selected.addAll(area.members());
        Set<NativeEndpoint> stopped = new HashSet<>(prefix.stopped());
        stopped.addAll(area.stopped().keySet());
        if (!java.util.Collections.disjoint(selected, stopped)
                || observation.pairs().stream().anyMatch(edge -> includesBoth(selected, edge))) return null;
        return new Prefix(roots, selected, stopped);
    }

    private int finish(Set<NativeEndpoint> roots, Set<NativeEndpoint> selected,
                       Set<NativeEndpoint> stopped, Visitor visitor) throws Exception {
        Map<NativeEndpoint, NativeRule> available = new LinkedHashMap<>();
        observation.rules().forEach((endpoint, rule) -> {
            if (!stopped.contains(endpoint) && (fixed(observation, endpoint) || selected.contains(endpoint)
                    || candidates.contains(endpoint))) {
                available.put(endpoint, rule);
            }
        });
        Set<NativeEndpoint> included = new HashSet<>(candidates);
        included.retainAll(NativeSeparation.grounded(available));
        Set<NativeEndpoint> actual = new HashSet<>(selected);
        actual.addAll(included);
        if (observation.pairs().stream().anyMatch(pair -> includesBoth(actual, pair))) return 1;
        Set<NativeEndpoint> omitted = new HashSet<>(candidates);
        omitted.removeAll(included);
        visitor.visit(new Variant(roots, selected, included, omitted));
        return 0;
    }

    // Only the small diagnostic controls collect complete variant lists.
    List<Variant> variants() throws Exception {
        List<Variant> result = new ArrayList<>();
        visit(result::add);
        return List.copyOf(result);
    }

    int rejectedSelections() throws Exception {
        return visit(variant -> {});
    }

    private static boolean usable(NativeSeparation.Area area) {
        return area != null && area.members().contains(area.root()) && area.unresolvedPairs().isEmpty();
    }

    private static boolean fixed(PassObservation observation, NativeEndpoint endpoint) {
        return observation.rules().get(endpoint).membership() == Membership.FIXED;
    }

    private static boolean includesBoth(Set<NativeEndpoint> members, NativePair pair) {
        return members.contains(pair.left()) && members.contains(pair.right());
    }

    void dump(PrintStream out) throws Exception {
        out.println("NATIVE RESIDUE CANDIDATES " + addresses(candidates));
        int rejected = visit(variant -> dumpVariant(out, variant));
        if (rejected != 0) out.println("NATIVE RESIDUE REJECT selections=" + rejected);
    }

    static void dumpVariant(PrintStream out, Variant variant) {
        out.println("NATIVE RESIDUE roots=" + addresses(variant.roots()) + " selected=" + addresses(variant.selected())
                + " include=" + addresses(variant.included()) + " omit=" + addresses(variant.omitted()));
    }

    private static List<String> addresses(Set<NativeEndpoint> endpoints) {
        return endpoints.stream().map(NativeSeparation::address).sorted().toList();
    }
}
