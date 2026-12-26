package org.kanger;

import org.kanger.interfaces.IRule;
import org.kanger.enums.DataType;
import org.kanger.internal.CompiledCVarScope;
import org.kanger.internal.StructuralIdentity;
import org.kanger.interfaces.ITerm;
import org.kanger.factory.RuleFactory;
import org.kanger.primitives.Argument;
import org.kanger.primitives.ArgumentsList;
import org.kanger.units.Domain;
import org.kanger.units.Function;
import org.kanger.units.Rule;
import org.kanger.units.TVariable;
import org.kanger.units.Term;

import java.util.Collections;
import java.util.List;

public final class IdentityProbe {
    public static void main(String[] args) throws Exception {
        Mind mind = root();
        Rule a = some(mind, 23, 12, false);
        Rule b = some(mind, 56, 3, false);
        both(a, b, true, "relative CVar shape some(%%1,n,q,%%0)");
        require(a.getDomain().getHashStruct() == b.getDomain().getHashStruct(), "relative structural hash");
        require(a.getHash() == b.getHash(), "completed Rule must use structural hash");
        System.out.println("SINGLE completed Rule uses structural hash before stored mark");
        both(a, some(mind, 12, 23, false), false, "relative declaration order changed");
        both(a, some(mind, 23, 12, true), false, "independent vs repeated occurrence");
        a.setStored(mind);
        b.setStored(mind);
        both(a, b, true, "stored Rule.equalsTo still accepts relative shape");
        require(a.getHash() == b.getHash() && a.getIndexHash() != b.getIndexHash(), "split structural and operational hashes");
        System.out.printf("STORED HASH agreement %d <> %d%n", a.getHash(), b.getHash());

        both(scoped(mind, true), scoped(mind, true), true, "same ordered quantified scope");
        both(scoped(mind, true), scoped(mind, false), false, "changed quantifier order and scope");

        Rule shared = cross(mind, false);
        Rule independent = cross(mind, true);
        both(shared, independent, false, "cross-domain correlation differs");
        require(!StructuralIdentity.registration(shared).equals(StructuralIdentity.registration(independent)), "registration merged correlation");
        both(shared, cross(mind, false), true, "equivalent rule with shifted absolute indices");
        Rule reordered = rule(mind);
        TVariable reorderedVariable = variable(mind, reordered, "x");
        append(mind, reordered, "q", reorderedVariable);
        append(mind, reordered, "p", reorderedVariable);
        both(shared, reordered, true, "permuted domains");
        require(shared.getHash() == reordered.getHash()
                && shared.equalsTo(cross(mind, false)) && reordered.equalsTo(cross(mind, false)),
                "hash/transitivity for equivalent rules");
        shared.getTree().add(new java.util.ArrayList<>(java.util.Collections.singletonList(shared.getTree().get(0).get(0))));
        reordered.getTree().add(0, new java.util.ArrayList<>(java.util.Collections.singletonList(reordered.getTree().get(0).get(1))));
        both(shared, reordered, true, "permuted branches");
        require(shared.getHash() == reordered.getHash(), "branch permutations must hash equally");
        shared.getTree().remove(1);
        Rule subset = rule(mind);
        append(mind, subset, "p", variable(mind, subset, "a"));
        require(!shared.equalsTo(subset) && !subset.equalsTo(shared), "branch sizes symmetric");
        System.out.println("BRANCH unequal sizes rejected in both directions");

        Rule left = rule(mind);
        Rule right = rule(mind);
        Term lc = cvar(mind, left, "u", 101);
        Term rc = cvar(mind, right, "u", 202);
        Function lf = function(mind, lc);
        Function rf = function(mind, rc);
        require(lf.equalsToStruct(rf, left, right) && lf.getHashStruct(left) == rf.getHashStruct(right), "function CVar normalization");
        System.out.println("FUNCTION structural TERM position normalizes CVar");

        Function nestedLeft = new Function(mind);
        Function nestedRight = new Function(mind);
        for (Function function : new Function[]{nestedLeft, nestedRight}) {
            function.setName(mind.getTerms().add("outer"));
            function.setRange(1);
            function.getArguments().add(new Argument(function == nestedLeft ? lf : rf));
            function.getArguments().add(new Argument());
        }
        require(nestedLeft.equalsToStruct(nestedRight, left, right)
                && nestedLeft.getHashStruct(left) == nestedRight.getHashStruct(right), "nested function shape");

        Mind compoundLeft = root();
        Mind compoundRight = root();
        compilePadding(compoundRight);
        Rule leftSet = rule(compoundLeft);
        Rule rightSet = rule(compoundRight);
        append(compoundLeft, leftSet, "collection", compound(compoundLeft, false));
        append(compoundRight, rightSet, "collection", compound(compoundRight, true));
        both(leftSet, rightSet, true, "typed nested set/interval across dictionaries");
        require(leftSet.getHash() == rightSet.getHash(), "compound semantic hash");

        Rule rangeSet = rule(compoundLeft);
        Rule expandedSet = rule(compoundLeft);
        Term interval = (Term) compoundLeft.getTerms().add(new ITerm[]{
                compoundLeft.getTerms().add(1), compoundLeft.getTerms().add(100)});
        Term rawRange = new Term(compoundLeft);
        rawRange.setPersistentState(DataType.SET, Collections.singletonList(interval), 0, 0, -1, -1, false);
        Term rawValues = new Term(compoundLeft);
        rawValues.setPersistentState(DataType.SET, Collections.singletonList(compoundLeft.getTerms().add(1)),
                0, 0, -1, -1, false);
        append(compoundLeft, rangeSet, "collection", rawRange);
        append(compoundLeft, expandedSet, "collection", rawValues);
        int dictionarySize = compoundLeft.getTerms().size();
        both(rangeSet, expandedSet, false, "range nested in SET remains a structural node");
        rangeSet.getHash();
        require(dictionarySize == compoundLeft.getTerms().size(), "comparison expanded interval into Dictionary");

        Mind legacy = root();
        Rule legacyStored = some(legacy, 23, 12, false);
        legacyStored.setOrigin(legacy.getTerms().add("diagnostic"));
        legacyStored.setStored(legacy);
        legacyStored.setGenerated(true);
        legacy.getRules().add(legacyStored);
        Rule legacySwapped = some(legacy, 12, 23, false);
        require(!legacyStored.equalsTo(legacySwapped), "relative order lost");
        require(GeneratedCVarMaterializer.findAlphaEquivalent((RuleFactory) legacy.getRules(),
                legacySwapped.getDomain(), legacy) == legacyStored, "legacy fallback should use first occurrence");
        System.out.println("LEGACY alpha fallback ignores relative declaration order");

        Mind foreign = root();
        compilePadding(foreign);
        Rule foreignSome = some(foreign, 56, 3, false);
        require(a.getDomain().getPredicate(mind).equalsTo(foreignSome.getDomain().getPredicate(foreign)),
                "typed predicate name/arity must compare semantically");
        require(a.equalsTo(foreignSome) && a.getHash() == foreignSome.getHash(), "dictionary-independent Rule keys");
        System.out.println("CROSS-MIND typed predicates and terms compare structurally");

        Mind registration = root();
        require(registration.compile("!@x (p(x) && q(x)) -> r(x);", null, false), "shared rule compile");
        int count = registration.getRules().size();
        require(registration.compile("!@y (q(y) && p(y)) -> r(y);", null, false), "equivalent rule compile");
        require(registration.getRules().size() == count, "equivalent rule registered twice");
        require(registration.compile("!@x @y (p(x) && q(y)) -> r(x);", null, false), "independent rule compile");
        require(registration.getRules().size() == count + 1, "wrong structural dedup");
        System.out.println("REGISTRATION exact equivalence reused; independent bindings retained");

        Mind nativeMind = root();
        require(nativeMind.compile("!@a $u rel(a,u); !@v rel(1,v) -> out(v);"
                + "!@v rel(1,v) -> shared(v); !@v rel(2,v) -> other(v);"
                + "!@v (out(v) && shared(v)) -> joined(v);"
                + "!@v (out(v) && other(v)) -> false_join(v);"
                + "!@a $v deep(a,v); !@x @y (out(x) && deep(x,y)) -> nested(y);", null, false), "compile failed");
        Rule out = find(nativeMind, "out");
        Term v1 = term(nativeMind, out);
        Term v2 = term(nativeMind, find(nativeMind, "other"));
        require(CanonicalCVarInstance.isCarrier(v1) && CanonicalCVarInstance.isCarrier(v2), "missing carriers");
        require(v1.getId() == term(nativeMind, find(nativeMind, "shared")).getId()
                && v1.getId() == term(nativeMind, find(nativeMind, "joined")).getId(), "shared native join");
        require(v1.getId() != v2.getId() && !v1.equalsTo(v2)
                && find(nativeMind, "false_join") == null, "different environments were identified");

        Term nested = term(nativeMind, find(nativeMind, "nested"));
        require(CanonicalCVarInstance.isCarrier(nested)
                && ((List<?>) nested.getValue()).get(1).equals(v1.getId()), "nested dependency identity");

        Rule otherOut = rule(nativeMind);
        Domain otherDomain = append(nativeMind, otherOut, "out", v2);
        otherOut.setStored(nativeMind);
        require(!out.getDomain().equalsToStruct(otherDomain), "different witness environments have different structure");
        require(out.getIndexHash() != otherOut.getIndexHash(), "expected operational carrier hash mismatch");
        require(GeneratedCVarMaterializer.findAlphaEquivalent(
                (RuleFactory) nativeMind.getRules(), otherDomain, nativeMind) == null, "alpha merged carriers");
        int before = nativeMind.getRules().size();
        require(nativeMind.queryCheck(false), "requalification failed");
        require(nativeMind.getRules().size() == before && term(nativeMind, find(nativeMind, "out")).getId() == v1.getId(),
                "requalification did not converge");
        System.out.println("WITNESS same declaration/different environments: structural/native/alpha distinct");
        System.out.println("NATIVE shared references, positive join, absent false join and stable CHECK PASS");
    }

    private static ITerm compound(Mind mind, boolean reversed) throws Exception {
        ITerm interval = mind.getTerms().add(new ITerm[]{mind.getTerms().add(1), mind.getTerms().add(7)});
        ITerm text = mind.getTerms().add("\"1\"");
        ArgumentsList members = new ArgumentsList();
        members.add(new Argument(reversed ? text : interval));
        members.add(new Argument(reversed ? interval : text));
        return mind.getTerms().add(members);
    }

    private static void compilePadding(Mind mind) throws Exception {
        require(mind.compile("!padding(dummy);", null, false), "padding fixture");
    }

    private static Rule some(Mind mind, int first, int last, boolean repeated) throws Exception {
        Rule rule = rule(mind);
        Term a = cvar(mind, rule, "u", first);
        Term b = repeated ? a : cvar(mind, rule, "v", last);
        append(mind, rule, "some", a, mind.getTerms().add("n"), mind.getTerms().add("q"), b);
        return rule;
    }

    private static Rule scoped(Mind mind, boolean universalFirst) throws Exception {
        Rule rule = rule(mind);
        TVariable a = universalFirst ? variable(mind, rule, "a") : null;
        Term u = (Term) mind.getTerms().createCVar(rule, mind.getTerms().add("u"), null);
        CompiledCVarScope.record(u, universalFirst ? Collections.singletonList(a)
                : Collections.<TVariable>emptyList());
        if (!universalFirst) a = variable(mind, rule, "a");
        append(mind, rule, "scoped", a, u);
        return rule;
    }

    private static Rule cross(Mind mind, boolean independent) throws Exception {
        Rule rule = rule(mind);
        TVariable a = variable(mind, rule, "a");
        TVariable b = independent ? variable(mind, rule, "b") : a;
        append(mind, rule, "p", a);
        append(mind, rule, "q", b);
        return rule;
    }

    private static Function function(Mind mind, Term operand) throws Exception {
        Function function = new Function(mind);
        function.setName(mind.getTerms().add("func"));
        function.setRange(1);
        function.getArguments().add(new Argument((ITerm) operand));
        function.getArguments().add(new Argument());
        return function;
    }

    private static Domain append(Mind mind, Rule rule, String name, Object... operands) throws Exception {
        ArgumentsList args = new ArgumentsList();
        boolean universal = false;
        for (Object operand : operands) {
            if (operand instanceof TVariable) {
                universal = true;
                args.add(new Argument((TVariable) operand));
            } else {
                args.add(new Argument((ITerm) operand));
            }
        }
        Domain domain = new Domain(mind.getPredicates().add(mind.getTerms().add(name), args.size()), true, args, rule);
        domain.setMind(mind);
        domain.setSubstitutable(universal);
        rule.getTree().get(0).add(domain);
        return domain;
    }

    private static Term cvar(Mind mind, Rule rule, String name, int order) throws Exception {
        Term term = (Term) mind.getTerms().createCVar(rule, mind.getTerms().add(name), null);
        // Controlled synthetic absolute index for the structural test only.
        term.setIndex(order);
        return term;
    }

    private static TVariable variable(Mind mind, Rule rule, String name) throws Exception {
        return mind.getTVars().createTVar(rule, mind.getTerms().add(name));
    }

    private static Term term(Mind mind, Rule rule) throws Exception {
        return (Term) rule.getDomain().getArguments().get(0).getValue(mind);
    }

    private static Rule find(Mind mind, String predicate) throws Exception {
        for (IRule entry : mind.getRules()) {
            Rule rule = (Rule) entry;
            if (!rule.isDeleted(mind) && rule.isStored()
                    && rule.getDomain().getPredicate(mind).getName(mind).equals(predicate)) return rule;
        }
        return null;
    }

    private static Rule rule(Mind mind) {
        Rule rule = new Rule(mind);
        mind.getRules().register(rule);
        return rule;
    }

    private static Mind root() throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private static void both(Rule a, Rule b, boolean equal, String label) throws Exception {
        require(a.equalsTo(b) == equal && b.equalsTo(a) == equal, label);
        System.out.println(label + " => equal=" + equal);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
