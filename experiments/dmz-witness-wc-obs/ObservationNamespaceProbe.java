package org.kanger;

import java.util.ArrayList;
import java.util.List;

final class ObservationNamespaceProbe {
    private static PassObservation capture(String head, NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        List<PassObservation> observed = new ArrayList<>();
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space("!@x seed(x)->" + head + "(x);", ""), vocabulary, System.out)) {
            List<java.util.Set<NativeOpinionPass.Fact>> input = new ArrayList<>();
            pass.child(pass.base, source -> input.add(pass.parseOpinion(source, "!$u seed(u);")));
            pass.child(pass.base, t3 -> {
                pass.add(t3, input.get(0));
                pass.child(t3, t4 -> {
                    var boundary = PassObservation.Boundary.beforeCheck(pass.base, t4);
                    try (var proof = CollisionProofCapture.begin()) {
                        boolean collision = t4.checkEphemeralOverlay(false);
                        if (collision) throw new AssertionError("unexpected collision");
                        observed.add(PassObservation.capture(t4, proof, collision, vocabulary, boundary));
                    }
                });
            });
        }
        return observed.get(0);
    }
    public static void main(String[] args) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        try {
            var first = capture("p", vocabulary);
            var second = capture("q", vocabulary);
            var p = first.facts().entrySet().stream().filter(e -> e.getValue().source().contains(" p(")).findFirst().orElseThrow();
            var q = second.facts().entrySet().stream().filter(e -> e.getValue().source().contains(" q(")).findFirst().orElseThrow();
            System.out.printf("first work=%d address=%s Fact=%s%n", first.workMindId(), p.getKey(), p.getValue());
            System.out.printf("second work=%d address=%s Fact=%s%n", second.workMindId(), q.getKey(), q.getValue());
            System.out.printf("cross-observation endpoint equality=%s lookup in second=%s%n", p.getKey().equals(q.getKey()), second.facts().get(p.getKey()));
            if (p.getKey().ruleId() != q.getKey().ruleId()
                    || p.getKey().ownerMindId() != q.getKey().ownerMindId())
                throw new AssertionError("independent An did not reproduce both native IDs");
            if (p.getKey().equals(q.getKey()) || second.facts().containsKey(p.getKey())
                    || second.rules().containsKey(p.getKey()) || first.facts().containsKey(q.getKey())
                    || first.rules().containsKey(q.getKey()))
                throw new AssertionError("NAMESPACE_RED: foreign endpoint resolved in an independent An");
            System.out.println("NAMESPACE_ISOLATION_PASS");
        } finally { vocabulary.clearWitnesses(); }
    }
}
