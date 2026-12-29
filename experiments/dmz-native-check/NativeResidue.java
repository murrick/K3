package org.kanger;

import java.io.PrintStream;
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

/** Native allocations for inspection only; no variant is published or replayed. */
record NativeResidue(Set<NativeEndpoint> candidates, List<NativeResidue.Variant> variants, int rejectedSelections) {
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
        variants = List.copyOf(variants);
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

        if (rows.stream().allMatch(row -> row.kind() == NativeSeparation.Kind.FIXED)) {
            return new NativeResidue(candidates, List.of(), 1);
        }

        int rejected = 0;
        Set<Set<NativeEndpoint>> prefixes = Set.of(Set.of());
        for (var row : rows) {
            var pair = row.pair();
            if (row.kind() == NativeSeparation.Kind.FIXED) {
                if (fixed(observation, pair.left()) && fixed(observation, pair.right()))
                    return new NativeResidue(candidates, List.of(), rejected + 1);
                continue;
            }
            Set<Set<NativeEndpoint>> next = new LinkedHashSet<>();
            for (Set<NativeEndpoint> prefix : prefixes) {
                for (NativeEndpoint endpoint : List.of(pair.left(), pair.right())) {
                    var area = areas.get(endpoint);
                    if (!usable(area)) {
                        rejected++;
                        continue;
                    }
                    Set<NativeEndpoint> roots = new LinkedHashSet<>(prefix);
                    roots.add(endpoint);
                    if (observation.pairs().stream().noneMatch(p -> includesBoth(roots, p)))
                        next.add(Set.copyOf(roots));
                    else rejected++;
                }
            }
            prefixes = next;
            if (prefixes.isEmpty()) break;
        }
        List<Variant> variants = new ArrayList<>();
        for (Set<NativeEndpoint> roots : prefixes) {
            Set<NativeEndpoint> selected = new HashSet<>();
            Set<NativeEndpoint> stopped = new HashSet<>(fixedBlocked);
            for (NativeEndpoint root : roots) {
                var area = areas.get(root);
                selected.addAll(area.members());
                stopped.addAll(area.stopped().keySet());
            }
            if (!java.util.Collections.disjoint(selected, stopped)
                    || observation.pairs().stream().anyMatch(pair -> includesBoth(selected, pair))) {
                rejected++;
                continue;
            }

            Map<NativeEndpoint, NativeRule> available = new LinkedHashMap<>();
            observation.rules().forEach((endpoint, rule) -> {
                if (!stopped.contains(endpoint) && (fixed(observation, endpoint) || selected.contains(endpoint)
                        || candidates.contains(endpoint))) {
                    available.put(endpoint, rule);
                }
            });
            Set<NativeEndpoint> supported = NativeSeparation.grounded(available);
            Set<NativeEndpoint> included = new HashSet<>(candidates);
            included.retainAll(supported);
            Set<NativeEndpoint> actual = new HashSet<>(selected);
            actual.addAll(included);
            if (observation.pairs().stream().anyMatch(pair -> includesBoth(actual, pair))) {
                rejected++;
                continue;
            }
            Set<NativeEndpoint> omitted = new HashSet<>(candidates);
            omitted.removeAll(included);
            variants.add(new Variant(roots, selected, included, omitted));
        }
        return new NativeResidue(candidates, variants, rejected);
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

    void dump(PrintStream out) {
        out.println("NATIVE RESIDUE CANDIDATES " + addresses(candidates));
        if (rejectedSelections != 0) out.println("NATIVE RESIDUE REJECT selections=" + rejectedSelections);
        if (variants.isEmpty()) out.println("NATIVE RESIDUE REJECT no compatible native selection");
        for (Variant variant : variants)
            out.println("NATIVE RESIDUE roots=" + addresses(variant.roots()) + " selected=" + addresses(variant.selected())
                    + " include=" + addresses(variant.included()) + " omit=" + addresses(variant.omitted()));
    }

    private static List<String> addresses(Set<NativeEndpoint> endpoints) {
        return endpoints.stream().map(NativeSeparation::address).sorted().toList();
    }
}
