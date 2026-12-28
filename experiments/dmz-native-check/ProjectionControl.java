package org.kanger;

import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Rule;
import org.kanger.units.Term;
import org.kanger.primitives.Argument;
import org.kanger.primitives.ArgumentsList;
import org.kanger.enums.DataType;

final class ProjectionControl {
    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    private static Mind root(User user) throws Exception {
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private static Rule compile(Mind mind, String template, Queue<ITerm> arguments) throws Exception {
        return (Rule) new Compiller(mind).compileLine(Parser.parse(template, 1),
                true, "!" + template + ";", false, arguments);
    }

    private static void requireLocalGraph(Mind target, ITerm term) throws Exception {
        require(target.getTerms().get(term.getId()) == term, "term is outside the receiving dictionary");
        if (term.getType() == DataType.SET || term.getType() == DataType.INTERVAL) {
            for (Object member : (java.util.Collection<?>) ((Term) term).getValue())
                requireLocalGraph(target, (ITerm) member);
        }
    }

    public static void main(String[] args) throws Exception {
        User sourceUser = new User();
        Mind source = root(sourceUser);
        User targetUser = new User();
        Mind parent = root(targetUser);
        compile(parent, "anchor(padding)", new LinkedList<>());
        int termsBefore = parent.getTerms().size();
        int predicatesBefore = parent.getPredicates().size();
        Mind target = Mind.ephemeralChild(parent);
        targetUser.setCurrentMind(target);

        var vocabulary = new NativeOpinionPass.Vocabulary();
        var values = new LinkedList<ITerm>();
        values.add(source.getTerms().add("7"));
        values.add(source.getTerms().add("\"7\""));
        values.add(source.getTerms().add(new byte[]{1, 0, -1}));
        values.add(source.getTerms().add(new java.util.Date(1700000000000L)));
        values.add(source.getTerms().add(new ITerm[]{values.get(0), source.getTerms().add("9")}));
        var members = new ArgumentsList();
        members.add(new Argument(values.get(1)));
        members.add(new Argument(values.get(4)));
        values.add(source.getTerms().add(members));
        var types = values.stream().map(ITerm::getType).toList();
        require(!types.get(0).equals(types.get(1)), "fixture lost numeric/string distinction");
        require(types.get(4) == DataType.INTERVAL && types.get(5) == DataType.SET, "fixture is not structured");
        for (String template : List.of("item(?,?,?,?,?,?)", "~item(?,?,?,?,?,?)", "flag", "~flag")) {
            boolean nullary = template.endsWith("flag");
            Rule input = compile(source, template, nullary ? new LinkedList<>() : new LinkedList<>(values));
            var fact = vocabulary.resolve(input, source);
            Rule first = vocabulary.project(fact, target);
            Rule repeat = vocabulary.project(fact, target);
            var expected = TerminalSupportCapture.Ground.capture(input.getDomain(), source);
            var actual = TerminalSupportCapture.Ground.capture(first.getDomain(), target);
            require(expected.equivalent(actual), "typed ground/polarity mismatch");
            require(first.getId() == repeat.getId(), "rule was not canonicalized");
            for (int i = 0; i < first.getDomain().getArguments().size(); i++) {
                ITerm operand = first.getDomain().getArguments().get(i).getValue(target);
                require(operand.getType() == types.get(i), "type changed");
                require(target.getTerms().projectSemantic(values.get(i)).getId() == operand.getId(),
                        "term was not canonicalized");
                requireLocalGraph(target, operand);
            }
            System.out.printf("PASS %s sign=%s arity=%d types=%s canonical=%d%n",
                    template, actual.sign, actual.arguments.size(), nullary ? List.of() : types, first.getId());
        }
        parent.discardEphemeral(target);
        targetUser.setCurrentMind(parent);
        require(parent.pendingTransactionCount() == 0 && parent.getTerms().size() == termsBefore
                && parent.getPredicates().size() == predicatesBefore && parent.getRules().iterator().hasNext(),
                "target changed after discard");
        System.out.println("PASS overlay discard");
    }
}
