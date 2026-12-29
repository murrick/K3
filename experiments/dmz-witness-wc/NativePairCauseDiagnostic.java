package org.kanger;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;
import org.kanger.interfaces.IRule;
import org.kanger.units.Rule;
import org.kanger.units.Term;

/** Observes the native records before the detached opinion catalog can coalesce them. */
final class NativePairCauseDiagnostic {
    private static final String SCOPED = "!@a $u rel(a,u);";

    private record Result(NativeOpinionPass.Pair detachedPolarities, boolean collision) {}

    public static void main(String[] args) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        try {
            var shared = scene("shared", "!@x seed(x)->p(x); !@x seed(x)->~p(x);",
                    List.of("!$u seed(u);"), vocabulary);
            var independent = scene("independent-products", "!@x a(x)->p(x); !@x b(x)->~p(x);",
                    List.of("!$u a(u);", "!$v b(v);"), vocabulary);
            require(shared.collision && !independent.collision
                    && shared.detachedPolarities.equals(independent.detachedPolarities),
                    "Fact/Pair should lose the difference between shared and independent binding");
            System.out.println("FACT_PAIR RED: same detached polarities, different native collision decisions");
            scene("independent", "", List.of("!$u p(u);", "!$v ~p(v);"), vocabulary);
            scene("different-environments", "!@x rel(1,x)->left(x); !@x rel(2,x)->right(x);"
                    + " !@x left(x)->p(x); !@x right(x)->~p(x);", List.of(SCOPED), vocabulary);
            scene("one-of-two-environments", "!@x rel(1,x)->p(x); !@x rel(2,x)->p(x);"
                    + " !@x rel(1,x)->~p(x);", List.of(SCOPED), vocabulary);
            scene("independent-causes-and", "!@x seed(x)&&a(1)->p(x); !@x seed(x)&&b(1)->p(x);",
                    List.of("!$u seed(u);", "!a(1);", "!b(1);"), vocabulary);
            scene("alternative-and", "!@x seed(x)->left(x); !@x seed(x)->right(x);"
                    + " !@x seed(x)->p(x); !@x left(x)&&right(x)->p(x);",
                    List.of("!$u seed(u);"), vocabulary);
        } finally {
            vocabulary.clearWitnesses();
        }
        System.out.println("WC_NATIVE_DIAGNOSTIC_PASS FACT_PAIR_INSUFFICIENT");
    }

    private static Result scene(String name, String an, List<String> inputs,
            NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        System.out.println("\nSCENE " + name + "\nT1 " + an + "\nT3 " + inputs);
        List<Result> result = new ArrayList<>();
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, ""), vocabulary, System.out)) {
            pass.child(pass.base, t3 -> {
                List<SentenceProjection.Assertion> detached = new ArrayList<>();
                for (String line : inputs) {
                    User user = new User();
                    Mind source = new Mind(user);
                    user.setCurrentMind(source);
                    Rule rule = (Rule) new Compiller(source).compileLine(
                            Parser.parse(line.substring(1), 1), true, line, false, new java.util.LinkedList<>());
                    detached.add(SentenceProjection.extract(source, rule.getId()));
                }
                List<Long> ids = SentenceProjection.stage(t3, detached);
                System.out.println("T3 owner=" + t3.getId() + " ids=" + ids);
                pass.child(t3, t4 -> result.add(inspect(name, t4, t3, ids, vocabulary)));
            });
        }
        return result.get(0);
    }

    private static Result inspect(String name, Mind t4, Mind t3, List<Long> input,
            NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        try (var capture = CollisionProofCapture.begin()) {
            boolean collision = t4.checkEphemeralOverlay(false);
            CanonicalCVarInstance.validateStoredGraph(t4);
            var grouped = capture.branchClosureSnapshot();
            require(collision == (name.equals("shared") || name.equals("one-of-two-environments")),
                    "unexpected native collision in " + name);
            System.out.printf("CHECK T4=%d collision=%s Values=%d Solutions=%d grouped=%d%n",
                    t4.getId(), collision, t4.getValues().size(), t4.getSolutions().size(), grouped.size());
            for (var entry : grouped)
                System.out.println("GROUP " + entry.getLeft() + " <> " + entry.getRight());
            var pairs = grouped.isEmpty() ? capture.snapshot()
                    : List.<CollisionProofCapture.Conflict>of();
            for (var pair : pairs) {
                System.out.println("NATIVE PAIR " + endpoint(t4, pair.left) + " <> " + endpoint(t4, pair.right));
                printGraph("left", pair.left);
                printGraph("right", pair.right);
            }
            var byFact = new java.util.LinkedHashMap<NativeOpinionPass.Fact, List<Rule>>();
            List<Rule> positive = new ArrayList<>();
            List<Rule> negative = new ArrayList<>();
            for (IRule entry : t4.getRules()) {
                Rule rule = (Rule) entry;
                if (rule.isDeleted(t4) || rule.getMindId() != t4.getId() && rule.getMindId() != t3.getId()) continue;
                System.out.println("RULE " + describe(t4, rule));
                for (var cause : rule.getCauses()) {
                    System.out.println("  CAUSE basis=" + address((Rule) cause.getRule(t4))
                            + " AND=" + cause.getDonors(t4).stream().map(r -> address((Rule) r)).sorted().toList());
                }
                if (rule.isStored() && rule.getTree().size() == 1 && rule.getTree().get(0).size() == 1) {
                    var fact = vocabulary.resolve(rule, t4);
                    byFact.computeIfAbsent(fact, ignored -> new ArrayList<>()).add(rule);
                    if (rule.getDomain().getPredicate(t4).getName(t4).equals("p"))
                        (rule.getDomain().isAntc() ? positive : negative).add(rule);
                }
            }
            var multiplicity = new TreeMap<String, List<Long>>();
            byFact.forEach((fact, rules) -> multiplicity.put(fact.atom() + " " + fact.source(),
                    rules.stream().map(IRule::getId).sorted().toList()));
            System.out.println("DETACHED -> NATIVE " + multiplicity);

            if (name.equals("one-of-two-environments")) {
                require(!grouped.isEmpty(), "expected native grouped witness");
                try {
                    capture.snapshot();
                    throw new AssertionError("grouped collision silently converted to pairs");
                } catch (IllegalStateException expected) {
                    System.out.println("NATIVE PAIR SNAPSHOT UNAVAILABLE: " + expected.getMessage());
                }
                require(positive.size() == 2 && witness(t4, positive.get(0)).getId()
                        != witness(t4, positive.get(1)).getId(), "lost live multiplicity");
                require(vocabulary.resolve(positive.get(0), t4).equals(vocabulary.resolve(positive.get(1), t4)),
                        "native structural registration did not coalesce alternate environments");
                return new Result(null, collision);
            }
            require(grouped.isEmpty(), "unexpected grouped closure");
            require(positive.size() == 1, "expected one p record");
            Rule p = positive.get(0);
            if (name.equals("independent-causes-and")) {
                List<List<String>> groups = new ArrayList<>();
                for (var cause : p.getCauses()) {
                    List<String> names = new ArrayList<>();
                    for (var donor : cause.getDonors(t4)) {
                        require(input.contains(donor.getId()), "expected actual T3 donor");
                        names.add(donorName(t4, donor.getId()));
                    }
                    names.sort(String::compareTo);
                    groups.add(names);
                }
                require(groups.size() == 2 && groups.containsAll(List.of(List.of("a", "seed"), List.of("b", "seed"))),
                        "lost independent support group " + groups);
                printGraph("independent-causes-and", CollisionProofCapture.build(t4, p));
                return new Result(null, collision);
            }
            if (name.equals("alternative-and")) {
                require(p.getCauses().size() == 2, "expected two distinct Cause");
                var graph = CollisionProofCapture.build(t4, p);
                var captured = graph.nodes.get(graph.root).causes;
                require(captured.size() == 2, "capture lost alternative");
                List<String> supportGroups = new ArrayList<>();
                for (var cause : captured) {
                    var donors = cause.donors.stream().map(index -> graph.nodes.get(index).nativeRule).toList();
                    if (donors.size() == 1) {
                        require(donors.equals(input), "unary Cause lost actual T3 donor");
                    } else {
                        require(donors.size() == 2, "AND group cardinality");
                        for (long donor : donors) require(t4.getRules().get(donor).getMindId() == t4.getId(),
                                "AND donor must be a live T4 production");
                    }
                    List<String> names = new ArrayList<>();
                    for (long id : donors) names.add(donorName(t4, id));
                    names.sort(String::compareTo);
                    supportGroups.add(names.toString());
                }
                require(supportGroups.containsAll(List.of("[seed]", "[left, right]")), "AND group composition");
                printGraph("alternative-and", graph);
                return new Result(null, collision);
            }
            require(negative.size() == 1, "expected one negative p record");
            Rule notP = negative.get(0);
            boolean shareWitness = witness(t4, p).getId() == witness(t4, notP).getId();
            require(shareWitness == collision, "wrong witness identity in native p pair");
            if (name.equals("different-environments")) {
                require(CanonicalCVarInstance.isCarrier(witness(t4, p))
                        && CanonicalCVarInstance.isCarrier(witness(t4, notP)), "expected resolved carriers");
            }
            if (collision) {
                require(p.getMindId() == t4.getId() && notP.getMindId() == t4.getId(), "pair not owned by T4");
                require(pairs.stream().anyMatch(pair -> nativePair(pair, p.getId(), notP.getId())),
                        "native snapshot dropped p pair");
                for (Rule endpoint : List.of(p, notP)) {
                    require(endpoint.getCauses().size() == 1, "unexpected pair endpoint supports");
                    var cause = endpoint.getCauses().iterator().next();
                    require(cause.getDonors(t4).stream().map(IRule::getId).toList().equals(input),
                            "pair endpoint lost actual T3 donor");
                }
            } else {
                require(pairs.isEmpty(), "false pair on independent witnesses");
            }
            var left = vocabulary.resolve(p, t4);
            var right = vocabulary.resolve(notP, t4);
            boolean opposite = NativeOpinionPass.opposite(left, right);
            System.out.println("P POLARITIES Fact=" + left.atom() + "/" + right.atom()
                    + " sameNativeWitness=" + shareWitness + " opposite(Fact,Fact)=" + opposite);
            if (collision) require(!opposite, "expected witness Fact/Pair counterexample");
            return new Result(new NativeOpinionPass.Pair(left, right), collision);
        }
    }

    private static Term witness(Mind mind, Rule rule) throws Exception {
        return (Term) rule.getDomain().getArguments().get(0).getValue(mind);
    }

    private static String donorName(Mind mind, long id) throws Exception {
        return mind.getRules().get(id).getDomain().getPredicate(mind).getName(mind);
    }

    private static boolean nativePair(CollisionProofCapture.Conflict pair, long first, long second) {
        long left = pair.left.nodes.get(pair.left.root).nativeRule;
        long right = pair.right.nodes.get(pair.right.root).nativeRule;
        return left == first && right == second || left == second && right == first;
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    private static String endpoint(Mind mind, CollisionProofCapture.Graph graph) throws Exception {
        var node = graph.nodes.get(graph.root);
        return describe(mind, mind.getRules().get(node.nativeRule)) + " ground=" + (node.ground != null);
    }

    private static void printGraph(String side, CollisionProofCapture.Graph graph) {
        for (var node : graph.nodes) {
            for (var cause : node.causes) {
                System.out.println("  CAPTURE " + side + " #" + node.nativeRule
                        + " basis=#" + graph.nodes.get(cause.rule).nativeRule
                        + " AND=" + cause.donors.stream().map(index -> graph.nodes.get(index).nativeRule)
                                .sorted().toList());
            }
        }
    }

    private static String address(Rule rule) {
        return "#" + rule.getId() + "@" + rule.getMindId();
    }

    private static String describe(Mind mind, Rule rule) throws Exception {
        List<Long> arguments = new ArrayList<>();
        if (rule.getTree().size() == 1 && rule.getTree().get(0).size() == 1) {
            for (var argument : rule.getDomain().getArguments()) {
                var value = argument.getValue(mind);
                if (value != null) arguments.add(value.getId());
            }
        }
        return address(rule) + " " + rule.getOrigin() + " " + rule.getDomain().toString(mind)
                + " args=" + arguments;
    }
}
