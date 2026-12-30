package org.kanger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kanger.NativeOpinionPass.Fact;
import org.kanger.NativeOpinionPass.Unsupported;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeEndpoint;

/** One suspended pass. Snapshots are kept per occurrence until a native leaf is chosen. */
record NativeVariantPlan(NativeSeparation separation, Map<NativeEndpoint, SentenceProjection.Assertion> snapshots) {
    NativeVariantPlan {
        snapshots = Map.copyOf(snapshots);
    }

    static NativeVariantPlan capture(Mind work, CollisionProofCapture capture, boolean collision,
                                     PassObservation.Boundary boundary) throws Exception {
        var observation = PassObservation.captureNative(work, capture, collision, boundary);
        var separation = NativeSeparation.build(observation);
        Map<NativeEndpoint, SentenceProjection.Assertion> snapshots = new LinkedHashMap<>();
        for (var entry : observation.rules().entrySet()) {
            if (entry.getValue().membership() == Membership.FIXED) continue;
            NativeEndpoint address = entry.getKey();
            var rule = work.getRules().get(address.ruleId());
            if (rule.isQuery() || rule.getTree().size() != 1 || rule.getTree().get(0).size() != 1) continue;
            try {
                snapshots.put(address, SentenceProjection.extract(work, address.ruleId()));
            } catch (IllegalArgumentException unsupported) {
                // Reject only a leaf that actually selects this unsupported record.
            }
        }
        return new NativeVariantPlan(separation, snapshots);
    }

    boolean fixedBoundary() {
        return separation.rows().stream().anyMatch(row -> row.kind() == NativeSeparation.Kind.FIXED);
    }

    Set<Fact> project(NativeResidue.Variant variant, NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        Set<NativeEndpoint> selected = new LinkedHashSet<>(variant.selected());
        selected.addAll(variant.included());
        List<SentenceProjection.Assertion> assertions = new ArrayList<>();
        for (NativeEndpoint endpoint : selected.stream().sorted(Comparator.comparingLong(NativeEndpoint::ruleId)).toList()) {
            var assertion = snapshots.get(endpoint);
            if (assertion == null) throw new Unsupported("unprojectable native selection " + NativeSeparation.address(endpoint));
            assertions.add(assertion);
        }

        // Register only this leaf in a neutral dictionary before opinion dedup.
        Mind root = new Mind(new User());
        Mind overlay = Mind.ephemeralChild(root);
        try {
            Set<Fact> facts = new LinkedHashSet<>();
            for (long id : SentenceProjection.stage(overlay, assertions))
                facts.add(vocabulary.resolve(overlay.getRules().get(id), overlay));
            return NativeOpinionPass.freeze(facts);
        } catch (IllegalArgumentException failure) {
            throw new Unsupported("native variant projection: " + failure.getMessage());
        } finally {
            root.discardEphemeral(overlay);
        }
    }
}
