package org.kanger;

import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeCause;
import org.kanger.PassObservation.NativeEndpoint;
import org.kanger.PassObservation.NativePair;
import org.kanger.PassObservation.NativeRule;
import org.kanger.PassObservation.RuleKind;

/** Frozen native areas pending qualification of witness continuation. */
record NativeSeparation(PassObservation observation, List<Row> rows,
                        Map<NativeEndpoint, Area> areas, NativeResidue residue) {
    enum Kind { INTERNAL, CROSS, OLD, FIXED }
    record Row(NativePair pair, Kind kind) {}
    enum Stop { ROOT_ANTIPODE, FIXED_BOUNDARY }
    record Group(NativeCause cause, boolean complete, boolean supported) {}
    record Area(NativeEndpoint root, Map<NativeEndpoint, NativeRule> nodes,
                Map<NativeEndpoint, Stop> stopped, Set<NativeEndpoint> members,
                Map<NativeEndpoint, List<Group>> groups, List<NativePair> unresolvedPairs) {
        Area {
            nodes = Map.copyOf(nodes);
            stopped = Map.copyOf(stopped);
            members = Set.copyOf(members);
            groups = Map.copyOf(groups);
            unresolvedPairs = List.copyOf(unresolvedPairs);
        }
    }

    NativeSeparation {
        rows = List.copyOf(rows);
        areas = Map.copyOf(areas);
    }

    static NativeSeparation build(PassObservation observation) throws NativeOpinionPass.Unsupported {
        for (var entry : observation.rules().entrySet()) {
            if (entry.getValue().membership() == Membership.P
                    && (entry.getValue().kind() != RuleKind.GENERATED
                    || entry.getKey().ownerMindId() != observation.workMindId())) {
                throw new NativeOpinionPass.Unsupported("unattributed native P " + address(entry.getKey()));
            }
        }
        var rows = new java.util.ArrayList<Row>();
        Set<NativeEndpoint> fixedBlocked = new HashSet<>();
        for (NativePair pair : observation.pairs()) {
            if (observation.rules().get(pair.left()).membership() == Membership.FIXED)
                fixedBlocked.add(pair.right());
            if (observation.rules().get(pair.right()).membership() == Membership.FIXED)
                fixedBlocked.add(pair.left());
        }
        Map<NativeEndpoint, Area> areas = new LinkedHashMap<>();
        for (NativePair pair : observation.pairs()) {
            Membership left = observation.rules().get(pair.left()).membership();
            Membership right = observation.rules().get(pair.right()).membership();
            Kind kind = left == Membership.FIXED || right == Membership.FIXED ? Kind.FIXED
                    : left != right ? Kind.CROSS : left == Membership.P ? Kind.INTERNAL : Kind.OLD;
            rows.add(new Row(pair, kind));
            for (NativeEndpoint root : List.of(pair.left(), pair.right())) {
                if (observation.rules().get(root).membership() != Membership.FIXED)
                    areas.computeIfAbsent(root, endpoint -> area(observation, endpoint, fixedBlocked));
            }
        }
        return new NativeSeparation(observation, rows, areas,
                NativeResidue.distribute(observation, rows, areas, fixedBlocked));
    }

    private static Area area(PassObservation observation, NativeEndpoint root, Set<NativeEndpoint> fixedBlocked) {
        Set<NativeEndpoint> antipodes = new HashSet<>();
        for (NativePair pair : observation.pairs()) {
            if (pair.left().equals(root)) antipodes.add(pair.right());
            if (pair.right().equals(root)) antipodes.add(pair.left());
        }
        Map<NativeEndpoint, NativeRule> nodes = new LinkedHashMap<>();
        Map<NativeEndpoint, Stop> stopped = new LinkedHashMap<>();
        Set<NativeEndpoint> members = new HashSet<>();
        var pending = new ArrayDeque<NativeEndpoint>();
        pending.push(root);
        while (!pending.isEmpty()) {
            NativeEndpoint address = pending.pop();
            if (nodes.containsKey(address) || stopped.containsKey(address)) continue;
            if (fixedBlocked.contains(address) || antipodes.contains(address)) {
                stopped.put(address, fixedBlocked.contains(address) ? Stop.FIXED_BOUNDARY : Stop.ROOT_ANTIPODE);
                continue;
            }
            NativeRule rule = observation.rules().get(address);
            nodes.put(address, rule);
            if (rule.membership() == Membership.FIXED) continue;
            members.add(address);
            for (var cause : rule.causes()) {
                pending.push(cause.basis());
                pending.addAll(cause.donors());
            }
        }

        Set<NativeEndpoint> grounded = grounded(nodes);
        Map<NativeEndpoint, List<Group>> groups = new LinkedHashMap<>();
        for (NativeEndpoint member : members) {
            var causes = nodes.get(member).causes();
            if (!causes.isEmpty()) groups.put(member, causes.stream()
                    .map(cause -> new Group(cause, present(cause, nodes.keySet()), present(cause, grounded))).toList());
        }
        List<NativePair> unresolvedPairs = observation.pairs().stream()
                .filter(pair -> nodes.containsKey(pair.left()) && nodes.containsKey(pair.right())).toList();
        return new Area(root, nodes, stopped, members, groups, unresolvedPairs);
    }

    /** Closure of registered support groups over the records allowed in one selection. */
    static Set<NativeEndpoint> grounded(Map<NativeEndpoint, NativeRule> nodes) {
        Set<NativeEndpoint> grounded = new HashSet<>();
        nodes.forEach((endpoint, rule) -> {
            if (rule.membership() == Membership.FIXED || rule.kind() == RuleKind.PRIMARY)
                grounded.add(endpoint);
        });
        boolean changed;
        do {
            changed = false;
            for (NativeEndpoint member : nodes.keySet()) {
                if (!grounded.contains(member) && nodes.get(member).causes().stream()
                        .anyMatch(cause -> present(cause, grounded))) {
                    grounded.add(member);
                    changed = true;
                }
            }
        } while (changed);
        return grounded;
    }

    private static boolean present(NativeCause cause, Set<NativeEndpoint> addresses) {
        return addresses.contains(cause.basis()) && addresses.containsAll(cause.donors());
    }

    void dump(PrintStream out, boolean diagnostic) throws Exception {
        for (Row row : rows)
            out.println("NATIVE PAIR " + row.kind() + " " + address(row.pair().left())
                    + " <> " + address(row.pair().right()));
        for (Area area : areas.values().stream().sorted(java.util.Comparator.comparing(a -> address(a.root()))).toList()) {
            out.println("NATIVE AREA " + address(area.root()));
            if (!area.unresolvedPairs().isEmpty())
                out.println("  UNSUPPORTED AREA incompatible descendants " + area.unresolvedPairs().stream()
                        .map(pair -> address(pair.left()) + " <> " + address(pair.right())).toList());
            area.stopped().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(NativeSeparation::address)))
                    .forEach(entry -> out.println("  NATIVE CUT " + address(entry.getKey()) + " " + entry.getValue()));
            for (var entry : area.nodes().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(NativeSeparation::address))).toList())
                dumpAreaRule(out, entry.getKey(), entry.getValue(), area.groups().getOrDefault(entry.getKey(), List.of()));
        }
        var included = new java.util.HashSet<NativeEndpoint>();
        for (Area area : areas.values()) included.addAll(area.nodes().keySet());
        observation.rules().entrySet().stream()
                .filter(row -> row.getValue().membership() != Membership.FIXED && !included.contains(row.getKey()))
                .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(NativeSeparation::address)))
                .forEach(row -> {
                    out.println("NATIVE OUTSIDE AREAS");
                    dumpRule(out, row.getKey(), row.getValue());
                });
        if (diagnostic) residue.dump(out);
        Map<String, List<String>> byFact = new TreeMap<>();
        for (var entry : observation.facts().entrySet()) {
            if (observation.rules().get(entry.getKey()).membership() == Membership.FIXED) continue;
            String name = entry.getValue().source() + " [Fact " + entry.getValue().atom() + "]";
            byFact.computeIfAbsent(name, ignored -> new java.util.ArrayList<>()).add(address(entry.getKey()));
        }
        byFact.forEach((fact, endpoints) -> {
            endpoints.sort(String::compareTo);
            out.println("NATIVE DETACHED " + fact + " <- " + endpoints);
        });
    }

    private static void dumpAreaRule(PrintStream out, NativeEndpoint endpoint, NativeRule rule, List<Group> groups) {
        out.println("  " + address(endpoint) + " " + rule.membership() + " " + rule.kind() + " " + rule.origin());
        for (Group group : groups)
            out.println("    CAUSE " + address(group.cause().basis()) + " AND="
                    + group.cause().donors().stream().map(NativeSeparation::address).sorted().toList()
                    + " " + (group.complete() ? "COMPLETE" : "TRUNCATED")
                    + " supported=" + group.supported());
    }

    private static void dumpRule(PrintStream out, NativeEndpoint endpoint, NativeRule rule) {
        out.println("  " + address(endpoint) + " " + rule.membership() + " " + rule.kind() + " " + rule.origin());
        for (var cause : rule.causes())
            out.println("    CAUSE " + address(cause.basis()) + " AND="
                    + cause.donors().stream().map(NativeSeparation::address).sorted().toList());
    }

    static String address(NativeEndpoint endpoint) {
        return "#" + endpoint.ruleId() + "@" + endpoint.ownerMindId();
    }
}
