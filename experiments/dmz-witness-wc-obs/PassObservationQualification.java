package org.kanger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;

/** Targeted qualification using the same four native floors as WC-001. */
final class PassObservationQualification {
    public static void main(String[] args) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        try {
            List<PassObservation> saved = new ArrayList<>();
            withT3("!@x a(x)->p(x); !@x b(x)->p(x); !@x a(x)->~p(x);",
                    List.of("!$u a(u);", "!$v b(v);"), vocabulary, (pass, t3) -> {
                        pass.child(t3, first -> {
                            var observation = check(pass.base, first, vocabulary);
                            verifyMultiplicity(observation);
                            var repeat = check(pass.base, first, vocabulary);
                            isolated(observation, repeat);
                            require(nativeContents(repeat).equals(nativeContents(observation)), "repeat changed native graph");
                            require(products(observation, "!$v0 p(v0);").stream().allMatch(id ->
                                    observation.rules().get(id).membership() == PassObservation.Membership.P),
                                    "first products not marked P");
                            require(products(repeat, "!$v0 p(v0);").stream().allMatch(id ->
                                    repeat.rules().get(id).membership() == PassObservation.Membership.D),
                                    "repeat products were already present at the CHECK boundary");
                            require(observation.rules().values().stream().anyMatch(rule ->
                                    rule.membership() == PassObservation.Membership.FIXED
                                    && rule.kind() == PassObservation.RuleKind.PRIMARY)
                                    && observation.rules().values().stream().anyMatch(rule ->
                                    rule.membership() == PassObservation.Membership.D
                                    && rule.kind() == PassObservation.RuleKind.PRIMARY),
                                    "missing fixed primary or movable D primary");
                            pass.child(t3, second -> {
                                var sibling = check(pass.base, second, vocabulary);
                                verifyMultiplicity(sibling);
                                require(observation.workMindId() != sibling.workMindId(), "sibling owner reused");
                                isolated(observation, sibling);
                            });
                            pass.child(first, deeper -> {
                                var recursive = check(pass.base, deeper, vocabulary);
                                isolated(observation, recursive);
                                var inherited = products(observation, "!$v0 p(v0);").get(0);
                                var address = new PassObservation.NativeEndpoint(recursive.scope(),
                                        inherited.ownerMindId(), inherited.ruleId());
                                require(recursive.rules().get(address).membership() == PassObservation.Membership.D
                                        && recursive.rules().get(address).kind() == PassObservation.RuleKind.GENERATED,
                                        "recursive CHECK lost inherited D/generated membership");
                            });
                            require(nativeContents(observation).equals(nativeContents(check(pass.base, first, vocabulary))),
                                    "other passes changed first native contents");
                            saved.add(observation);
                            System.out.println("NAMESPACE AND MEMBERSHIP REPEAT SIBLING RECURSIVE PASS");
                        });
                    });
            verifyMultiplicity(saved.get(0));
            immutable(saved.get(0));
            System.out.println("IMMUTABLE AFTER DISCARD PASS");
            withT3("!@x a(x)->p(x); !@x b(x)->~p(x);", List.of("!$u a(u);", "!$v b(v);"),
                    vocabulary, (pass, t3) -> pass.child(t3, t4 -> {
                        var observation = check(pass.base, t4, vocabulary);
                        require(observation.pairs().isEmpty() && products(observation, "!$v0 p(v0);").size() == 1
                                && products(observation, "!$v0 ~p(v0);").size() == 1, "independent witness false pair");
                        System.out.println("INDEPENDENT WITNESSES PASS");
                    }));
            withT3("!@x rel(1,x)->left(x); !@x rel(2,x)->right(x);"
                    + " !@x left(x)->p(x); !@x right(x)->~p(x);", List.of("!@a $u rel(a,u);"),
                    vocabulary, (pass, t3) -> pass.child(t3, t4 -> {
                        var observation = check(pass.base, t4, vocabulary);
                        require(observation.pairs().isEmpty() && products(observation, "!$v0 p(v0);").size() == 1
                                && products(observation, "!$v0 ~p(v0);").size() == 1, "distinct environments false pair");
                        System.out.println("DISTINCT ENVIRONMENTS PASS");
                    }));
            withT3("!@x seed(x)&&a(1)->p(x); !@x seed(x)&&b(1)->p(x);",
                    List.of("!$u seed(u);", "!a(1);", "!b(1);"), vocabulary,
                    (pass, t3) -> pass.child(t3, t4 -> verifySupports(check(pass.base, t4, vocabulary), t3.getId())));
            withT3("!@x rel(1,x)->p(x); !@x rel(2,x)->p(x); !@x rel(1,x)->~p(x);",
                    List.of("!@a $u rel(a,u);"), vocabulary, (pass, t3) -> pass.child(t3, t4 -> {
                        try {
                            check(pass.base, t4, vocabulary);
                            throw new AssertionError("grouped collision accepted");
                        } catch (NativeOpinionPass.Unsupported expected) {
                            require(expected.getMessage().startsWith("grouped native collision: "), expected.getMessage());
                            System.out.println("GROUPED EXPLICIT REFUSAL " + expected.getMessage());
                        }
                    }));
        } finally {
            vocabulary.clearWitnesses();
        }
        System.out.println("PASS_OBSERVATION_QUALIFICATION_PASS");
    }

    private static void verifyMultiplicity(PassObservation observation) {
        var positive = products(observation, "!$v0 p(v0);");
        var negative = products(observation, "!$v0 ~p(v0);");
        require(positive.size() == 2 && negative.size() == 1, "expected two p and one ~p native records");
        var colliding = observation.pairs().stream()
                .flatMap(pair -> {
                    if (negative.contains(pair.left())) return java.util.stream.Stream.of(pair.right());
                    if (negative.contains(pair.right())) return java.util.stream.Stream.of(pair.left());
                    return java.util.stream.Stream.empty();
                }).filter(positive::contains).distinct().toList();
        require(colliding.size() == 1, "expected only one p in the native pair");
        var rejected = colliding.get(0);
        var independent = positive.stream().filter(endpoint -> !endpoint.equals(rejected)).findFirst().orElseThrow();
        var fact = observation.facts().get(rejected);
        require(fact.equals(observation.facts().get(independent)), "p records should share one Fact");
        // Project a selection of addresses only. The observation and live Mind stay untouched.
        var selection = new LinkedHashMap<>(observation.facts());
        selection.remove(rejected);
        require(fact.equals(selection.get(independent)) && observation.rules().containsKey(independent)
                && observation.facts().containsKey(rejected), "endpoint exclusion lost the independent p");
        var support = observation.rules().get(independent).causes();
        require(support.size() == 1 && support.get(0).donors().size() == 1, "independent p support lost");
        System.out.println("NATIVE PAIRS " + observation.pairs());
        System.out.println("SAME FACT " + fact + " excluded=" + rejected + " retained=" + independent + " Cause=" + support);
    }

    private static void verifySupports(PassObservation observation, long t3Id) {
        var endpoints = products(observation, "!$v0 p(v0);");
        require(endpoints.size() == 1, "expected one canonical p");
        var causes = observation.rules().get(endpoints.get(0)).causes();
        require(causes.size() == 2 && !causes.get(0).basis().equals(causes.get(1).basis()),
                "independent OR supports lost");
        List<Set<String>> groups = new ArrayList<>();
        for (var cause : causes) {
            require(cause.donors().size() == 2 && cause.donors().stream().allMatch(d -> d.ownerMindId() == t3Id),
                    "AND group lost actual T3 donor");
            groups.add(Set.copyOf(cause.donors().stream().map(d -> observation.rules().get(d).origin()).toList()));
        }
        require(groups.containsAll(List.of(Set.of("!$u seed(u);", "!a(1);"), Set.of("!$u seed(u);", "!b(1);"))),
                "AND group composition " + groups);
        System.out.println("OR WITH FULL AND GROUPS " + groups);
    }

    private static List<PassObservation.NativeEndpoint> products(PassObservation observation, String label) {
        return observation.facts().entrySet().stream()
                .filter(row -> row.getKey().ownerMindId() == observation.workMindId()
                        && observation.rules().get(row.getKey()).kind() == PassObservation.RuleKind.GENERATED && row.getValue().source().equals(label))
                .map(java.util.Map.Entry::getKey).toList();
    }

    private static void isolated(PassObservation first, PassObservation second) {
        require(first.scope() != second.scope(), "shared observation scope");
        require(first.rules().keySet().stream().noneMatch(second.rules()::containsKey)
                && second.rules().keySet().stream().noneMatch(first.rules()::containsKey)
                && first.facts().keySet().stream().noneMatch(second.facts()::containsKey),
                "foreign address resolved");
    }

    private static List<String> nativeContents(PassObservation observation) {
        var contents = new ArrayList<String>();
        observation.rules().forEach((id, rule) -> contents.add(address(id) + " " + rule.origin() + " "
                + rule.kind() + " " + rule.causes().stream().map(cause -> address(cause.basis()) + ":"
                        + cause.donors().stream().map(PassObservationQualification::address).sorted().toList())
                        .sorted().toList()));
        observation.facts().forEach((id, fact) -> contents.add("FACT " + address(id) + " " + fact.atom() + " " + fact));
        observation.pairs().forEach(pair -> contents.add("PAIR " + address(pair.left()) + " " + address(pair.right())));
        return contents.stream().sorted().toList();
    }

    private static String address(PassObservation.NativeEndpoint endpoint) {
        return endpoint.ownerMindId() + "/" + endpoint.ruleId();
    }

    private static void immutable(PassObservation observation) {
        var rule = observation.rules().values().stream().filter(r -> !r.causes().isEmpty()).findFirst().orElseThrow();
        cannotMutate(() -> observation.rules().clear());
        cannotMutate(() -> observation.pairs().clear());
        cannotMutate(() -> observation.facts().clear());
        cannotMutate(() -> rule.causes().clear());
        cannotMutate(() -> rule.causes().get(0).donors().clear());
    }

    private static void cannotMutate(Runnable action) {
        try {
            action.run();
            throw new AssertionError("observation exposes mutable contents");
        } catch (UnsupportedOperationException expected) {
            // Expected from the immutable snapshot.
        }
    }

    private static PassObservation check(Mind fixed, Mind t4, NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        var boundary = PassObservation.Boundary.beforeCheck(fixed, t4);
        try (var capture = CollisionProofCapture.begin()) {
            boolean collision = t4.checkEphemeralOverlay(false);
            CanonicalCVarInstance.validateStoredGraph(t4);
            return PassObservation.capture(t4, capture, collision, vocabulary, boundary);
        }
    }

    @FunctionalInterface
    private interface Scene {
        void run(NativeOpinionPass pass, Mind t3) throws Exception;
    }

    private static void withT3(String an, List<String> inputs,
            NativeOpinionPass.Vocabulary vocabulary, Scene scene) throws Exception {
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, ""), vocabulary, System.out)) {
            pass.child(pass.base, t3 -> {
                List<SentenceProjection.Assertion> detached = new ArrayList<>();
                for (String line : inputs) {
                    User user = new User();
                    Mind source = new Mind(user);
                    user.setCurrentMind(source);
                    var rule = new Compiller(source).compileLine(
                            Parser.parse(line.substring(1), 1), true, line, false, new java.util.LinkedList<>());
                    detached.add(SentenceProjection.extract(source, rule.getId()));
                }
                SentenceProjection.stage(t3, detached);
                scene.run(pass, t3);
            });
        }
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
