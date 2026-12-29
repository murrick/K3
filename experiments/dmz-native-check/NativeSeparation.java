package org.kanger;

import java.io.PrintStream;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeEndpoint;
import org.kanger.PassObservation.NativePair;
import org.kanger.PassObservation.NativeRule;
import org.kanger.PassObservation.RuleKind;

/** Frozen native areas pending qualification of witness continuation. */
record NativeSeparation(PassObservation observation, List<Row> rows,
                        Map<NativeEndpoint, Area> areas) {
    enum Kind { INTERNAL, CROSS, OLD, FIXED }
    record Row(NativePair pair, Kind kind) {}
    record Area(NativeEndpoint root, Map<NativeEndpoint, NativeRule> nodes) {
        Area {
            nodes = Map.copyOf(nodes);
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
        Map<NativeEndpoint, Area> areas = new LinkedHashMap<>();
        for (NativePair pair : observation.pairs()) {
            Membership left = observation.rules().get(pair.left()).membership();
            Membership right = observation.rules().get(pair.right()).membership();
            Kind kind = left == Membership.FIXED || right == Membership.FIXED ? Kind.FIXED
                    : left != right ? Kind.CROSS : left == Membership.P ? Kind.INTERNAL : Kind.OLD;
            rows.add(new Row(pair, kind));
            for (NativeEndpoint root : List.of(pair.left(), pair.right())) {
                if (observation.rules().get(root).membership() != Membership.FIXED)
                    areas.computeIfAbsent(root, endpoint -> area(observation, endpoint));
            }
        }
        return new NativeSeparation(observation, rows, areas);
    }

    private static Area area(PassObservation observation, NativeEndpoint root) {
        Map<NativeEndpoint, NativeRule> nodes = new LinkedHashMap<>();
        var pending = new ArrayDeque<NativeEndpoint>();
        pending.push(root);
        while (!pending.isEmpty()) {
            NativeEndpoint address = pending.pop();
            NativeRule rule = observation.rules().get(address);
            if (nodes.putIfAbsent(address, rule) != null) continue;
            for (var cause : rule.causes()) {
                pending.push(cause.basis());
                pending.addAll(cause.donors());
            }
        }
        return new Area(root, nodes);
    }

    void dump(PrintStream out) {
        for (Row row : rows)
            out.println("NATIVE PAIR " + row.kind() + " " + address(row.pair().left())
                    + " <> " + address(row.pair().right()));
        for (Area area : areas.values().stream().sorted(java.util.Comparator.comparing(a -> address(a.root()))).toList()) {
            out.println("NATIVE AREA " + address(area.root()));
            for (var entry : area.nodes().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(NativeSeparation::address))).toList())
                dumpRule(out, entry.getKey(), entry.getValue());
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
