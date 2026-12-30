package org.kanger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeCause;
import org.kanger.PassObservation.NativeEndpoint;
import org.kanger.PassObservation.NativeRule;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;

/** The live fixture structurally loads a shared T3 conjunction with the native compiler. */
final class NativeCutQualification {
    private static final String AN = "!g(1); !h(1); !@x a(x)&&g(1)->p(x);"
            + " !@x b(x)&&h(1)->p(x); !@x a(x)->~p(x);";
    private static final String INPUT = "!$u (a(u)&&b(u));";

    public static void main(String[] args) throws Exception {
        var cut = check(AN, List.of(INPUT));
        var observation = cut.observation();
        var area = cut.areas().values().stream().filter(candidate ->
                candidate.stopped().containsValue(NativeSeparation.Stop.ROOT_ANTIPODE)
                && observation.rules().get(candidate.root()).origin().startsWith("?a("))
                .findFirst().orElseThrow();
        var positive = endpoint(observation, "!p(");
        var stopped = area.stopped().keySet().iterator().next();
        require(!area.nodes().containsKey(stopped) && !area.members().contains(stopped)
                && observation.rules().containsKey(stopped) && cut.areas().containsKey(stopped),
                "cut did not preserve the stopped endpoint as another root");
        var groups = area.groups().get(positive);
        require(groups.stream().anyMatch(group -> group.cause().donors().contains(stopped)
                        && group.cause().donors().size() == 2 && !group.complete() && !group.supported()),
                "directly cut AND group was claimed as proof");
        require(groups.stream().anyMatch(group -> group.complete() && group.supported()
                        && group.cause().donors().size() == 2 && !group.cause().donors().contains(stopped)),
                "full independent AND alternative was lost");
        var shared = groups.stream().filter(NativeSeparation.Group::supported)
                .flatMap(group -> group.cause().donors().stream())
                .filter(id -> observation.rules().get(id).origin().equals(INPUT)).findFirst().orElseThrow();
        require(area.members().contains(positive) && area.members().contains(shared)
                && cut.areas().get(positive).members().contains(shared), "shared donor or intermediate lost");
        require(area.members().stream().noneMatch(id -> observation.rules().get(id).membership() == Membership.FIXED),
                "fixed basis or donor appeared in movable membership");
        require(!area.unresolvedPairs().isEmpty(), "incompatible descendants silently accepted");
        System.out.println("LIVE CUT AND/OR SHARED DONOR PASS");

        preserveIndependent();
        var fixed = check("!$u seed(u); !@x seed(x)->p(x); !@x seed(x)->~p(x);", List.of());
        require(fixed.areas().values().stream().anyMatch(fixedArea ->
                        fixedArea.stopped().get(fixedArea.root()) == NativeSeparation.Stop.FIXED_BOUNDARY
                        && fixedArea.nodes().isEmpty() && fixedArea.members().isEmpty()),
                "fixed-blocked root was traversed");
        System.out.println("FIXED CUT PASS");
        cycle(observation, positive, shared);
        System.out.println("WC_NATIVE_CUT_QUALIFICATION_PASS");
    }

    private static void preserveIndependent() throws Exception {
        var cut = check("!@x a(x)->p(x); !@x b(x)->p(x); !@x a(x)->~p(x);",
                List.of("!$u a(u);", "!$v b(v);"));
        var observation = cut.observation();
        var positive = cut.rows().stream().filter(row -> row.kind() == NativeSeparation.Kind.INTERNAL)
                .map(NativeSeparation.Row::pair)
                .flatMap(pair -> java.util.stream.Stream.of(pair.left(), pair.right()))
                .filter(id -> observation.rules().get(id).origin().startsWith("!p("))
                .findFirst().orElseThrow();
        var fact = observation.facts().get(positive);
        var independent = observation.facts().entrySet().stream()
                .filter(row -> row.getValue().equals(fact) && !row.getKey().equals(positive))
                .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
        require(cut.areas().values().stream().noneMatch(area -> area.stopped().containsKey(independent)),
                "native cut incorrectly removed an independent alias of the same Fact");
        var donor = observation.rules().get(independent).causes().get(0).donors().get(0);
        require(observation.rules().get(donor).origin().equals("!$v b(v);"), "independent donor lost");
        System.out.println("INDEPENDENT SAME-FACT ENDPOINT NOT CUT PASS");
    }

    private static void cycle(PassObservation observation, NativeEndpoint root, NativeEndpoint anchor) throws Exception {
        // Isolated graph fixture: use captured addresses, replacing one node's supports
        // to exercise a cycle without claiming Core emitted a self-supporting Cause.
        var rules = new LinkedHashMap<>(observation.rules());
        var original = rules.get(root);
        var basis = original.causes().get(0).basis();
        var backEdge = new NativeCause(basis, List.of(root));
        rules.put(root, new NativeRule(original.origin(), original.membership(), original.kind(), List.of(backEdge)));
        var cyclic = NativeSeparation.build(new PassObservation(observation.scope(), observation.workMindId(),
                rules, observation.pairs(), observation.facts())).areas().get(root);
        var ungrounded = cyclic.groups().get(root).get(0);
        require(ungrounded.complete() && !ungrounded.supported(), "ungrounded cycle considered proven");
        rules.put(root, new NativeRule(original.origin(), original.membership(), original.kind(),
                List.of(backEdge, new NativeCause(basis, List.of(anchor)))));
        var grounded = NativeSeparation.build(new PassObservation(observation.scope(), observation.workMindId(),
                rules, observation.pairs(), observation.facts())).areas().get(root);
        require(grounded.groups().get(root).stream().allMatch(NativeSeparation.Group::supported),
                "cycle did not retain an anchored alternative");
        System.out.println("ISOLATED GRAPH CYCLE PASS");
    }

    private static NativeEndpoint endpoint(PassObservation observation, String prefix) {
        return observation.rules().entrySet().stream()
                .filter(entry -> entry.getValue().origin().startsWith(prefix)).map(java.util.Map.Entry::getKey)
                .findFirst().orElseThrow();
    }

    private static NativeSeparation check(String an, List<String> inputs) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        var results = new ArrayList<NativeOpinionPass.Result>();
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, ""), vocabulary, System.out)) {
            pass.child(pass.base, t3 -> {
                var compiler = new Compiller(t3);
                for (String input : inputs) {
                    compiler.compileLine(Parser.parse(input.substring(1), 1), true, input, false, new java.util.LinkedList<>());
                }
                pass.child(t3, t4 -> results.add(pass.check(t4, Set.of())));
            });
        } finally {
            vocabulary.clearWitnesses();
        }
        var result = results.get(0);
        require(result.nativeSeparation() != null && result.next().isEmpty()
                && result.rows().isEmpty() && result.status().endsWith("continuation blocked"),
                "cut did not stop at native result: " + result.status());
        return result.nativeSeparation();
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
