package org.kanger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.kanger.interfaces.IRule;
import org.kanger.primitives.Cause;
import org.kanger.units.Rule;

/** A detached view of a single CHECK. Native addresses are local to this observation. */
record PassObservation(
        long workMindId,
        Map<PassObservation.NativeEndpoint, PassObservation.NativeRule> rules,
        List<PassObservation.NativePair> pairs,
        Map<PassObservation.NativeEndpoint, NativeOpinionPass.Fact> facts) {

    record NativeEndpoint(long ruleId, long ownerMindId) {}
    record NativeRule(String origin, boolean generated, List<NativeCause> causes) {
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
            NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        int grouped = capture.branchClosureSnapshot().size();
        if (grouped != 0) {
            throw new NativeOpinionPass.Unsupported("grouped native collision: " + grouped
                    + " branch closures; PassObservation requires ordinary native pairs");
        }
        var capturedPairs = capture.snapshot();
        if (collision != !capturedPairs.isEmpty()) {
            throw new NativeOpinionPass.Unsupported("native collision result and pair evidence disagree");
        }

        Map<Long, NativeEndpoint> addresses = new LinkedHashMap<>();
        List<Rule> live = new ArrayList<>();
        for (IRule entry : work.getRules()) {
            if (entry.isDeleted(work)) continue;
            Rule rule = (Rule) entry;
            addresses.put(rule.getId(), new NativeEndpoint(rule.getId(), rule.getMindId()));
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
            rules.put(address(addresses, rule.getId()),
                    new NativeRule(rule.getOrigin(), work.getRules().isGenerated(rule), causes));
        }

        // Catalog only the native assertion records eligible for detached projection.
        Map<NativeEndpoint, NativeOpinionPass.Fact> facts = new LinkedHashMap<>();
        for (Rule rule : live) {
            if (rule.isStored() && !rule.isQuery() && rule.getTree().size() == 1
                    && rule.getTree().get(0).size() == 1) {
                facts.put(address(addresses, rule.getId()), vocabulary.resolve(rule, work));
            }
        }
        return new PassObservation(work.getId(), rules, pairs, facts);
    }

    private static NativeEndpoint address(Map<Long, NativeEndpoint> addresses, long id)
            throws NativeOpinionPass.Unsupported {
        NativeEndpoint endpoint = addresses.get(id);
        if (endpoint == null) throw new NativeOpinionPass.Unsupported("missing live Rule #" + id);
        return endpoint;
    }
}
