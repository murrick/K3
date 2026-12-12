package org.kanger;

import org.kanger.enums.DataType;
import org.kanger.interfaces.ITerm;
import org.kanger.primitives.Argument;
import org.kanger.primitives.ArgumentsList;
import org.kanger.units.Domain;
import org.kanger.units.Predicate;
import org.kanger.units.Term;

import java.util.Objects;

/** Qualification of logical comparison independently of dictionary equality. */
public final class CoreSemanticComparisonGate {
    private static int checks;

    private CoreSemanticComparisonGate() {}

    private static void require(boolean passed, String label) {
        checks++;
        if (!passed) throw new AssertionError(label);
    }

    private static Mind fresh() throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private static void ruleControls(String source, boolean equal, boolean different) throws Exception {
        String[] comparisons = {"u = v", "u != v", "~(u = v)", "~(u != v)"};
        boolean[] produces = {equal, different, different, equal};
        for (int i = 0; i < comparisons.length; i++) {
            Mind mind = fresh();
            String comparison = comparisons[i];
            String label = source + " " + comparison;
            require(mind.compile(source), "source " + label);
            require(mind.compile("!@u @v left(u) && right(v) && (" + comparison + ") -> hit(1);"),
                    "rule " + label);
            require(Objects.equals(mind.query("?hit(1);"), produces[i] ? Boolean.TRUE : null),
                    "production " + label);
            require(mind.compile("!~hit(1);") != produces[i], "collision " + label);
        }
    }

    private static int execute(Mind mind, String name, ITerm left, ITerm right) throws Exception {
        ArgumentsList arguments = new ArgumentsList();
        arguments.add(new Argument(left));
        arguments.add(new Argument(right));
        return mind.getCalculator().execute(
                new Domain(new Predicate(mind.getTerms().add(name), 2), true, arguments));
    }

    private static void compare(Mind mind, ITerm left, ITerm right, int eq, int ne) throws Exception {
        require(execute(mind, "_eq", left, right) == eq, "structural or unresolved equality");
        require(execute(mind, "_ne", left, right) == ne, "structural or unresolved inequality");
    }

    private static Term wrapper(Mind mind, ITerm member) {
        Term term = new Term(mind);
        term.setPersistentState(DataType.TERM, member, 0, 0, -1, -1, false);
        return term;
    }

    private static Term set(Mind mind, ITerm first, ITerm second) throws Exception {
        ArgumentsList members = new ArgumentsList();
        members.add(new Argument(first));
        members.add(new Argument(second));
        return new Term(members, mind);
    }

    private static void structures() throws Exception {
        Mind mind = fresh();
        Term first = (Term) mind.getTerms().add("first");
        first.setIndex(1);
        Term second = (Term) mind.getTerms().add("second");
        second.setIndex(2);
        ITerm one = mind.getTerms().add(1);
        ITerm two = mind.getTerms().add(2);

        compare(mind, null, null, -1, -1);
        compare(mind, first, null, -1, -1);
        compare(mind, wrapper(mind, first), wrapper(mind, first), 1, 0);
        compare(mind, wrapper(mind, first), wrapper(mind, second), -1, -1);
        compare(mind, wrapper(mind, first), wrapper(mind, one), -1, -1);
        compare(mind, set(mind, first, one), set(mind, one, first), 1, 0);
        compare(mind, set(mind, first, one), set(mind, second, one), -1, -1);
        compare(mind, set(mind, first, one), set(mind, two, one), -1, -1);
        compare(mind, set(mind, one, two), set(mind, two, one), 1, 0);
        compare(mind, new Term(new ITerm[]{first, one}, mind),
                new Term(new ITerm[]{first, one}, mind), 1, 0);
        compare(mind, new Term(new ITerm[]{first, one}, mind),
                new Term(new ITerm[]{second, one}, mind), -1, -1);
    }

    public static void main(String[] args) throws Exception {
        ruleControls("!$u (left(u) && right(u));", true, false);
        ruleControls("!$u left(u); !$v right(v);", false, false);
        ruleControls("!$u left(u); !right(1);", false, false);
        ruleControls("!left(1); !right(1);", true, false);
        ruleControls("!left(1); !right(2);", false, true);
        String project = "!@a $u @b rel(a,u,b); !@u rel(1,u,1) -> left(u);";
        ruleControls(project + "!@u rel(1,u,2) -> right(u);", true, false);
        ruleControls(project + "!@u rel(2,u,1) -> right(u);", false, false);
        structures();
        System.out.println("CORE_SEMANTIC_COMPARISON_PASS checks=" + checks);
    }
}
