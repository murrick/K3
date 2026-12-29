package org.kanger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kanger.interfaces.IRule;
import org.kanger.primitives.Cause;
import org.kanger.units.Rule;

/** A detached view of a single CHECK. Native addresses are local to this observation. */
record PassObservation(
        ObservationScope scope,
        long workMindId,
        Map<PassObservation.NativeEndpoint, PassObservation.NativeRule> rules,
        List<PassObservation.NativePair> pairs,
        Map<PassObservation.NativeEndpoint, NativeOpinionPass.Fact> facts) {

    /** Opaque identity for one snapshot, independent of all native IDs. */
    static final class ObservationScope {
        private ObservationScope() {}
    }

    record NativeEndpoint(ObservationScope scope, long ownerMindId, long ruleId) {}
    enum Membership { FIXED, D, P }
    enum RuleKind { PRIMARY, GENERATED }

    /** Fixed comes from An/X; movable D/P comes from the current CHECK boundary. */
    record Boundary(Set<Long> fixed, Set<Long> before) {
        Boundary {
            fixed = Set.copyOf(fixed);
            before = Set.copyOf(before);
        }

        static Boundary beforeCheck(Mind fixedLayer, Mind work) throws Exception {
            return new Boundary(visibleIds(fixedLayer), visibleIds(work));
        }

        private static Set<Long> visibleIds(Mind mind) throws Exception {
            Set<Long> ids = new HashSet<>();
            for (IRule rule : mind.getRules()) {
                if (!rule.isDeleted(mind)) ids.add(rule.getId());
            }
            return ids;
        }

        Membership membership(long id) {
            if (fixed.contains(id)) return Membership.FIXED;
            return before.contains(id) ? Membership.D : Membership.P;
        }
    }

    record NativeRule(String origin, Membership membership, RuleKind kind, List<NativeCause> causes) {
        NativeRule {
            causes = List.copyOf(causes);
        }
    }

    /** One alternative Cause. Its donors are a joint group. */
    record NativeCause(NativeEndpoint basis, List<NativeEndpoint> donors) {
        NativeCause {
            donors = List.copyOf(donors);
        }
    }

    record NativePair(NativeEndpoint left, NativeEndpoint right) {}

    PassObservation {
        rules = Map.copyOf(rules);
        pairs = List.copyOf(pairs);
        facts = Map.copyOf(facts);
    }

    /** Captures the already completed CHECK while its T4 is still open. */
    static PassObservation capture(Mind work, CollisionProofCapture capture, boolean collision,
            NativeOpinionPass.Vocabulary vocabulary, Boundary boundary) throws Exception {
        return captureNative(work, capture, collision, boundary).withFacts(work, vocabulary);
    }

    static NativeSeparation separate(Mind work, CollisionProofCapture capture, boolean collision,
            NativeOpinionPass.Vocabulary vocabulary, Boundary boundary) throws Exception {
        PassObservation nativeGraph = captureNative(work, capture, collision, boundary);
        NativeSeparation separation = NativeSeparation.build(nativeGraph);
        return new NativeSeparation(nativeGraph.withFacts(work, vocabulary), separation.rows(), separation.areas(),
                separation.residue());
    }

    private static PassObservation captureNative(Mind work, CollisionProofCapture capture, boolean collision,
            Boundary boundary) throws Exception {
        int grouped = capture.branchClosureSnapshot().size();
        if (grouped != 0) {
            throw new NativeOpinionPass.Unsupported("grouped native collision: " + grouped
                    + " branch closures; PassObservation requires ordinary native pairs");
        }
        var capturedPairs = capture.snapshot();
        if (collision != !capturedPairs.isEmpty()) {
            throw new NativeOpinionPass.Unsupported("native collision result and pair evidence disagree");
        }

        ObservationScope scope = new ObservationScope();
        Map<Long, NativeEndpoint> addresses = new LinkedHashMap<>();
        List<Rule> live = new ArrayList<>();
        for (IRule entry : work.getRules()) {
            if (entry.isDeleted(work)) continue;
            Rule rule = (Rule) entry;
            addresses.put(rule.getId(), new NativeEndpoint(scope, rule.getMindId(), rule.getId()));
            live.add(rule);
        }

        List<NativePair> pairs = new ArrayList<>();
        for (var pair : capturedPairs) {
            pairs.add(new NativePair(address(addresses, pair.left.nodes.get(pair.left.root).nativeRule),
                    address(addresses, pair.right.nodes.get(pair.right.root).nativeRule)));
        }
        Map<NativeEndpoint, NativeRule> rules = new LinkedHashMap<>();
        for (Rule rule : live) {
            List<NativeCause> causes = new ArrayList<>();
            for (var cause : rule.getCauses()) {
                if (!(cause instanceof Cause nativeCause) || nativeCause.getDonor() != null) {
                    throw new NativeOpinionPass.Unsupported("legacy flat Cause");
                }
                IRule basis = cause.getRule(work);
                if (basis == null) throw new NativeOpinionPass.Unsupported("unresolved Cause basis");
                List<NativeEndpoint> donors = new ArrayList<>();
                for (IRule donor : cause.getDonors(work)) {
                    if (donor == null) throw new NativeOpinionPass.Unsupported("unresolved Cause donor");
                    donors.add(address(addresses, donor.getId()));
                }
                if (donors.isEmpty()) throw new NativeOpinionPass.Unsupported("Cause has no native donors");
                causes.add(new NativeCause(address(addresses, basis.getId()), donors));
            }
            RuleKind kind = work.getRules().isGenerated(rule) ? RuleKind.GENERATED : RuleKind.PRIMARY;
            rules.put(address(addresses, rule.getId()),
                    new NativeRule(rule.getOrigin(), boundary.membership(rule.getId()), kind, causes));
        }

        return new PassObservation(scope, work.getId(), rules, pairs, Map.of());
    }

    private PassObservation withFacts(Mind work, NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        // Only transportable atomic records belong to the detached catalog.
        Map<NativeEndpoint, NativeOpinionPass.Fact> facts = new LinkedHashMap<>();
        for (IRule entry : work.getRules()) {
            Rule rule = (Rule) entry;
            if (rule.isDeleted(work) || !rule.isStored() || rule.isQuery()
                    || rule.getTree().size() != 1 || rule.getTree().get(0).size() != 1) continue;
            var endpoint = new NativeEndpoint(scope, rule.getMindId(), rule.getId());
            if (!rules.containsKey(endpoint))
                throw new NativeOpinionPass.Unsupported("Rule changed before detached projection #" + rule.getId());
            facts.put(endpoint, vocabulary.resolve(rule, work));
        }
        return new PassObservation(scope, workMindId, rules, pairs, facts);
    }

    private static NativeEndpoint address(Map<Long, NativeEndpoint> addresses, long id)
            throws NativeOpinionPass.Unsupported {
        NativeEndpoint endpoint = addresses.get(id);
        if (endpoint == null) throw new NativeOpinionPass.Unsupported("missing live Rule #" + id);
        return endpoint;
    }
}
