package org.kanger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Rule;
import org.kanger.units.Term;

/** Qualifies the same noncolliding pass and detached vocabulary used by the console. */
final class WitnessRuntimeQualification {
    private static final String INITIAL = "!@x rel(1,x)->hit(x); !@x rel(1,x)->out(x);"
            + "!@x rel(2,x)->other(x); !@x hit(x)&&out(x)->joined(1);"
            + "!@x hit(x)&&other(x)->crossed(1); !@x rel(1,x)->single(x);"
            + "!@x rel(2,x)->single(x); !@x rel(1,x)->tuple(x,x);"
            + "!@x @y rel(1,x)&&rel(2,y)->tuple(x,y); !@x rel(1,x)->typed(7,x,x,\"7\");";
    private static final String NEXT = "!@x hit(x)->continued(x);"
            + "!@x hit(x)&&out(x)->artificial(1); !concrete(7);";

    public static void main(String[] args) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        try {
            Set<NativeOpinionPass.Fact> exported = first(vocabulary);
            next(vocabulary, exported);
        } finally {
            vocabulary.clearWitnesses();
        }
        System.out.println("WB_RUNTIME_QUALIFICATION_PASS");
    }

    private static Set<NativeOpinionPass.Fact> first(NativeOpinionPass.Vocabulary vocabulary) throws Exception {
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(INITIAL, ""), vocabulary, System.out)) {
            var input = new ArrayList<Set<NativeOpinionPass.Fact>>();
            pass.child(pass.base, source -> input.add(pass.parseOpinion(source, "!@a $u rel(a,u);")));
            pass.child(pass.base, source -> require(input.get(0).equals(
                    pass.parseOpinion(source, "!@b $rename rel(b,rename);")), "alpha canonicalization"));
            var exports = new ArrayList<Set<NativeOpinionPass.Fact>>();
            pass.child(pass.base, t3 -> {
                pass.add(t3, input.get(0));
                var staged = own(t3);
                require(staged.keySet().equals(Set.of("rel")), "unexpected T3 productions " + staged.keySet());
                long donor = staged.get("rel").get(0).getId();
                pass.child(t3, t4 -> {
                    var result = pass.check(t4, input.get(0));
                    require(result.status().equals("ACCEPT"), "initial pass " + result.status());
                    var products = own(t4);
                    require(products.keySet().equals(Set.of("hit", "out", "other", "joined", "single", "tuple", "typed")),
                            "incorrect live productions " + products.keySet());
                    require(term(t4, products.get("hit").get(0), 0) == term(t4, products.get("out").get(0), 0)
                            && term(t4, products.get("hit").get(0), 0) != term(t4, products.get("other").get(0), 0),
                            "live environment binding");
                    require(products.get("single").size() == 2, "live environments were merged");
                    require(term(t4, products.get("single").get(0), 0) != term(t4, products.get("single").get(1), 0),
                            "single witnesses were merged");
                    require(result.next().stream().filter(fact -> fact.source().contains("single(")).count() == 1,
                            "detached sentences did not deduplicate natively");
                    require(products.get("tuple").size() == 2, "repeated/distinct tuple shape");
                    for (String head : List.of("hit", "out", "other", "single", "tuple", "typed")) {
                        for (Rule product : products.get(head)) {
                            require(product.getCauses().size() == 1, "Cause cardinality " + product.getOrigin());
                            var cause = product.getCauses().iterator().next();
                            require(cause.getRule(t4).getId() != donor
                                    && cause.getDonors(t4).stream().map(IRule::getId).toList().equals(List.of(donor)),
                                    "wrong T3 donor for " + product.getOrigin());
                        }
                    }
                    var joined = products.get("joined").get(0);
                    var donors = joined.getCauses().iterator().next().getDonors(t4).stream().map(IRule::getId).toList();
                    require(donors.size() == 2 && donors.contains(products.get("hit").get(0).getId())
                            && donors.contains(products.get("out").get(0).getId()), "joint Cause was flattened");
                    require(pass.check(t4, input.get(0)).next().equals(result.next())
                            && own(t4).equals(products), "repeat changed live or detached result");
                    pass.child(t4, deeper -> require(pass.check(deeper, result.next()).next().equals(result.next()),
                            "recursive pass changed export"));
                    pass.child(t3, sibling -> require(pass.check(sibling, input.get(0)).next().equals(result.next()),
                            "sibling detached result differs"));
                    require(own(t4).equals(products), "sibling discard changed T4");
                    CanonicalCVarInstance.validateStoredGraph(t4);
                    require(t4.getValues().isEmpty(), "CHECK returned Values");
                    exports.add(result.next());
                });
                require(own(t3).equals(staged), "discard changed structural T3");
            });
            return exports.get(0);
        }
    }

    private static void next(NativeOpinionPass.Vocabulary vocabulary, Set<NativeOpinionPass.Fact> exported) throws Exception {
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(NEXT, ""), vocabulary, System.out)) {
            pass.child(pass.base, t3 -> {
                pass.add(t3, exported);
                var rules = own(t3);
                var hit = rules.get("hit").get(0);
                var out = rules.get("out").get(0);
                require(term(t3, hit, 0) != term(t3, out, 0), "cross-sentence live identity escaped T4");
                for (String name : List.of("hit", "out", "other", "single", "tuple", "typed")) {
                    for (Rule rule : rules.get(name)) {
                        require(rule.getCauses().isEmpty() && !t3.getRules().isGenerated(rule), "historical Cause");
                        for (int i = 0; i < rule.getDomain().getRange(); i++) {
                            ITerm term = term(t3, rule, i);
                            if (term.isCVariable()) require(!CanonicalCVarInstance.isCarrier(term)
                                    && ((Term) term).getRuleId() == rule.getId(), "detached witness is not local");
                        }
                    }
                }
                List<Boolean> tupleShape = new ArrayList<>();
                for (Rule tuple : rules.get("tuple")) tupleShape.add(term(t3, tuple, 0) == term(t3, tuple, 1));
                require(tupleShape.size() == 2 && tupleShape.containsAll(List.of(true, false)), "export tuple binding");
                Rule typed = rules.get("typed").get(0);
                require(term(t3, typed, 0).getType() != term(t3, typed, 3).getType()
                        && term(t3, typed, 1) == term(t3, typed, 2), "export term types or repetition");
                CanonicalCVarInstance.validateStoredGraph(t3);
                pass.child(t3, t4 -> {
                    require(pass.check(t4, exported).status().equals("ACCEPT"), "next An pass");
                    require(own(t4).keySet().equals(Set.of("continued")), "export restored a shared witness");
                    Rule continued = own(t4).get("continued").get(0);
                    require(continued.getCauses().iterator().next().getDonors(t4).stream()
                            .map(IRule::getId).toList().equals(List.of(hit.getId())), "new Cause is not local");
                    require(Boolean.TRUE.equals(t4.query("?$x continued(x);")) && t4.getValues().isEmpty(),
                            "abstract Values control");
                    require(Boolean.TRUE.equals(t4.query("?$x concrete(x);")) && !t4.getValues().isEmpty(),
                            "concrete Values control");
                });
            });
        }
    }

    private static Map<String, List<Rule>> own(Mind mind) throws Exception {
        Map<String, List<Rule>> records = new TreeMap<>();
        for (IRule entry : mind.getRules()) {
            Rule rule = (Rule) entry;
            if (rule.isDeleted(mind) || rule.getMindId() != mind.getId()) continue;
            String name = rule.getDomain().getPredicate(mind).getName(mind);
            records.computeIfAbsent(name, ignored -> new ArrayList<>()).add(rule);
        }
        for (List<Rule> group : records.values()) group.sort(java.util.Comparator.comparingLong(IRule::getId));
        return Collections.unmodifiableMap(records);
    }

    private static ITerm term(Mind mind, Rule rule, int slot) throws Exception {
        return rule.getDomain().getArguments().get(slot).getValue(mind);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
