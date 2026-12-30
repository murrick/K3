package org.kanger;

import java.util.List;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.internal.CompiledCVarScope;
import org.kanger.units.Rule;
import org.kanger.units.Term;
import org.kanger.units.TVariable;

final class WitnessProjectionProbe {
    public static void main(String[] args) throws Exception {
        Mind source = root("!@a $u rel(a,u); !@x rel(1,x)->hit(x); !@x rel(1,x)->out(x);"
                + "!@x rel(2,x)->other(x); !@x rel(1,x)->tuple(x,x);"
                + "!@x @y hit(x)&&other(y)->tuple(x,y); !@x rel(1,x)->typed(7,x,x,\"7\");");
        Rule repeated = tuple(source, true);
        Rule distinct = tuple(source, false);
        Rule typed = atom(source, "typed");
        Rule hit = atom(source, "hit");
        Rule out = atom(source, "out");
        ITerm carrier = argument(source, repeated, 0);
        require(CanonicalCVarInstance.isCarrier(carrier), "fixture lacks resolved dependent witness");
        require(source.getRules().isGenerated(repeated) && !repeated.getCauses().isEmpty(),
                "fixture lacks generated Rule or historical Cause");
        Counts original = counts(source);
        var causes = List.copyOf(repeated.getCauses());
        var graph = extract(source, repeated, distinct, typed, hit, out);
        require(counts(source).equals(original) && causes.equals(List.copyOf(repeated.getCauses()))
                && argument(source, repeated, 0) == carrier, "extraction changed source");
        System.out.println("PASS extraction of resolved dependent production with native Cause");

        Mind parent = root("!padding(17); !~padding(18);");
        Counts before = counts(parent);
        Mind target = Mind.ephemeralChild(parent);
        try {
            List<Long> ids = SentenceProjection.stage(target, graph);
            Rule same = target.getRules().get(ids.get(0));
            Rule different = target.getRules().get(ids.get(1));
            require(!ids.get(0).equals(ids.get(1)), "tuple shapes merged");
            require(!same.equalsTo(different), "repeated and distinct positions compare equal");
            require(argument(target, same, 0).getId() == argument(target, same, 1).getId(),
                    "repeated slot split");
            require(argument(target, different, 0).getId() != argument(target, different, 1).getId(),
                    "distinct slots merged");
            System.out.println("PASS tuple(u,u) and tuple(u,v) retain distinct binding patterns");
            for (long id : ids) {
                Rule r = target.getRules().get(id);
                require(!target.getRules().isGenerated(r) && r.getCauses().isEmpty(),
                        "transferred generated status or historical Cause");
                for (int i = 0; i < r.getDomain().getRange(); i++) {
                    ITerm term = argument(target, r, i);
                    if (term.isCVariable()) {
                        require(term instanceof Term && !CanonicalCVarInstance.isCarrier(term)
                                && ((Term) term).getRuleId() == id
                                && target.getTerms().get(term.getId()) == term
                                && ((Term) term).getParent(target) == null,
                                "witness does not belong to local primary Rule");
                    }
                }
            }
            require(argument(target, same, 0) != carrier, "source witness object shared");
            require(argument(source, hit, 0).getId() == argument(source, out, 0).getId(),
                    "source fixture lacks shared witness");
            require(argument(target, target.getRules().get(ids.get(3)), 0).getId()
                    != argument(target, target.getRules().get(ids.get(4)), 0).getId(),
                    "source cross-sentence binding carried over");
            Rule mixed = target.getRules().get(ids.get(2));
            for (int position : new int[]{0, 3}) {
                ITerm expected = argument(source, typed, position);
                ITerm actual = argument(target, mixed, position);
                require(expected.getType() == actual.getType()
                        && SemanticTermSnapshot.capture(expected).semanticallyEquals(
                                SemanticTermSnapshot.capture(actual)), "concrete argument changed");
            }
            require(argument(target, mixed, 0).getType() != argument(target, mixed, 3).getType(),
                    "typed numeric and string arguments collapsed");
            System.out.println("PASS independent dictionaries, concrete types and local declarations");

            CanonicalCVarInstance.validateStoredGraph(target);
            Counts known = counts(target);
            var repeatedIds = SentenceProjection.stage(target, graph);
            System.out.println("repeat ids: " + ids + " -> " + repeatedIds + "; " + known + " -> " + counts(target));
            require(ids.equals(repeatedIds), "repeat changed canonical Rule ID");
            Mind renamedSource = root("!$renamed tuple(renamed,renamed);");
            Rule renamed = atom(renamedSource, "tuple");
            require(same.equalsTo(renamed) && renamed.equalsTo(same)
                    && same.getHash() == renamed.getHash(), "alpha equality/hash differs");
            require(ids.get(0).equals(SentenceProjection.stage(target,
                    extract(renamedSource, renamed)).get(0)) && known.rules() == counts(target).rules(),
                    "alpha duplicate not resolved to canonical ID");
            require(TerminalSupportCapture.Ground.capture(same.getDomain(), target) == null,
                    "ground vocabulary accepted a witness");
            System.out.println("PASS native Rule equality/hash and scoped primary registration");
            System.out.println("LIMIT existing ground Vocabulary cannot admit a witness atom");
            require(target.queryCheck(false), "CHECK after stage");
            require(Boolean.TRUE.equals(target.query("?$x tuple(x,x);")), "repeat-position query");
            require(target.query("?$x hit(x)&&out(x);") == null, "projected independent witnesses joined");
        } finally {
            parent.discardEphemeral(target);
        }
        require(before.equals(counts(parent)) && parent.pendingTransactionCount() == 0,
                "parent graph differs after discard");
        require(original.equals(counts(source)) && causes.equals(List.copyOf(repeated.getCauses())),
                "source graph differs after discard");
        System.out.println("PASS historical Cause excluded, source preserved and receiving layer discarded");

        Mind scopeParent = root("");
        Mind scopeTarget = Mind.ephemeralChild(scopeParent);
        try {
            Mind early = root("!$u @a early(a,u);");
            Mind late = root("!@a $u late(a,u);");
            var ids = SentenceProjection.stage(scopeTarget, List.of(
                    extract(early, atom(early, "early")).get(0),
                    extract(late, atom(late, "late")).get(0)));
            for (int pass = 0; pass < 2; pass++) {
                Term independent = (Term) argument(scopeTarget, scopeTarget.getRules().get(ids.get(0)), 1);
                Term dependent = (Term) argument(scopeTarget, scopeTarget.getRules().get(ids.get(1)), 1);
                var scope = CompiledCVarScope.read(dependent, scopeTarget);
                require(CompiledCVarScope.read(independent, scopeTarget).isEmpty()
                        && scope.size() == 1
                        && scope.get(0).getId() == ((TVariable) scopeTarget.getRules().get(ids.get(1)).getDomain()
                                .getArguments().get(0).getObject(scopeTarget)).getId(),
                        "compiled scope changed");
                require(Boolean.TRUE.equals(scopeTarget.query("?$x early(1,x)&&early(2,x);"))
                        && scopeTarget.query("?$x late(1,x)&&late(2,x);") == null,
                        "quantifier order no longer affects common witness");
                if (pass == 0) require(scopeTarget.queryCheck(false), "scope CHECK");
            }
        } finally {
            scopeParent.discardEphemeral(scopeTarget);
        }
        System.out.println("PASS primary quantifier order, lexical scope and repeated CHECK");
        duplicateTermFootprint();
        System.out.println("WA_NATIVE_PROJECTION_DIAGNOSTIC_COMPLETE");
    }

    /** One closed sentence is sufficient to expose the dictionary footprint. */
    private static void duplicateTermFootprint() throws Exception {
        Mind source = root("!$u tuple(u,u);");
        var sentence = extract(source, atom(source, "tuple"));
        Mind parent = root("");
        Counts clean = counts(parent);
        Mind target = Mind.ephemeralChild(parent);
        try {
            var first = SentenceProjection.stage(target, sentence);
            CanonicalCVarInstance.validateStoredGraph(target);
            Counts before = counts(target);
            var repeat = SentenceProjection.stage(target, sentence);
            Counts after = counts(target);
            require(first.equals(repeat) && before.rules() == after.rules(), "duplicate Rule in minimal scene");
            System.out.printf("CONTROL minimal !$u tuple(u,u);: Rule %s reused, rules=%d, terms=%d -> %d%n",
                    first, before.rules(), before.terms(), after.terms());
            try {
                CanonicalCVarInstance.validateStoredGraph(target);
                System.out.println("PASS duplicate overlay graph integrity");
            } catch (org.kanger.exception.StorageLifecycleException failure) {
                require("STORAGE_SEMANTIC_CORRUPTION".equals(failure.getCode())
                        && failure.toString().contains("Missing witness declaration owner"), "unexpected failure " + failure);
                System.out.println("BLOCKER duplicate overlay graph integrity: " + failure);
                Mind nextSource = root("!new_atom(2);");
                try {
                    SentenceProjection.stage(target, extract(nextSource, atom(nextSource, "new_atom")));
                    throw new AssertionError("new registration unexpectedly accepted the invalid overlay");
                } catch (org.kanger.exception.StorageLifecycleException next) {
                    require(failure.getCode().equals(next.getCode())
                            && next.toString().contains("Missing witness declaration owner"), "unexpected failure " + next);
                    System.out.println("BLOCKER subsequent staging: " + next);
                }
            }
        } finally {
            parent.discardEphemeral(target);
        }
        require(clean.equals(counts(parent)) && parent.pendingTransactionCount() == 0,
                "catalog diagnostic leaked into parent");
    }

    private static Rule tuple(Mind mind, boolean repeated) throws Exception {
        for (IRule entry : mind.getRules()) {
            Rule r = (Rule) entry;
            if (isAtom(mind, r, "tuple") && repeated ==
                    (argument(mind, r, 0).getId() == argument(mind, r, 1).getId())) return r;
        }
        throw new AssertionError("missing tuple with repeated=" + repeated);
    }

    private static Rule atom(Mind mind, String predicate) throws Exception {
        for (IRule entry : mind.getRules()) {
            Rule r = (Rule) entry;
            if (isAtom(mind, r, predicate)) return r;
        }
        throw new AssertionError("missing atom " + predicate);
    }

    private static boolean isAtom(Mind mind, Rule r, String predicate) throws Exception {
        return !r.isDeleted(mind) && !r.isQuery() && r.getTree().size() == 1
                && r.getTree().get(0).size() == 1
                && predicate.equals(r.getDomain().getPredicate(mind).getName(mind));
    }

    private static ITerm argument(Mind mind, Rule rule, int position) throws Exception {
        return rule.getDomain().getArguments().get(position).getValue(mind);
    }

    private static List<SentenceProjection.Assertion> extract(Mind mind, Rule... rules) throws Exception {
        var result = new java.util.ArrayList<SentenceProjection.Assertion>();
        for (Rule rule : rules) result.add(SentenceProjection.extract(mind, rule.getId()));
        return result;
    }

    private static Mind root(String code) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        require(code.isEmpty() || mind.compile(code, null, false), "fixture rejected: " + code);
        return mind;
    }

    private record Counts(int rules, int terms, int predicates) {}

    private static Counts counts(Mind mind) throws Exception {
        return new Counts(mind.getRules().size(), mind.getTerms().size(), mind.getPredicates().size());
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
