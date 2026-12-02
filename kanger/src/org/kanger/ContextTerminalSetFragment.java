/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.kanger.enums.ArgumentType;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IRule;
import org.kanger.units.Domain;
import org.kanger.units.Function;
import org.kanger.units.Rule;

/** Structural preflight for explicit facts and terminal flat-set Horn heads. */
final class ContextTerminalSetFragment {
    static void requireFactBoundTerminalRules(List<Mind> views, List<ContextProductionInventory> inventories,
            Runnable work) throws Exception {
        if (views.isEmpty() || views.size() != inventories.size())
            throw new IllegalArgumentException("One production inventory per terminal set view required");
        Set<String> inputs = new HashSet<>(), outputs = new HashSet<>();
        for (int i = 0; i < views.size(); i++) {
            work.run();
            Mind view = views.get(i);
            ContextProductionInventory inventory = inventories.get(i);
            requireExactInventory(view, inventory);
            for (ContextProductionInventory.Row row : inventory.primary) {
                work.run();
                IRule item = view.getRules().get(row.nativeRule);
                if (!(item instanceof Rule) || item.isQuery() || item.isDeleted(view) || view.getRules().isGenerated(item))
                    throw new IllegalStateException("Live original assertion required in terminal set fragment");
                checkRule((Rule) item, view, inputs, outputs, work);
            }
        }
        for (String input : inputs) {
            work.run();
            if (outputs.contains(input))
                throw new IllegalStateException("Set-producing predicate is also a premise: " + input);
        }
        for (int i = 0; i < views.size(); i++) {
            work.run();
            requireExactInventory(views.get(i), inventories.get(i));
        }
    }

    private static void requireExactInventory(Mind view, ContextProductionInventory expected) throws Exception {
        ContextProductionInventory actual = ContextProductionInventory.inspect(view, expected.context, expected.revision,
                expected.localX, expected.initialization, expected.rows.size());
        if (!expected.fingerprint.equals(actual.fingerprint))
            throw new IllegalStateException("Terminal set production inventory changed");
    }

    private static void checkRule(Rule rule, Mind view, Set<String> inputs, Set<String> outputs,
            Runnable work) throws Exception {
        List<List<Domain>> tree = rule.getTree();
        if (tree.size() != 1 || tree.get(0).isEmpty() || tree.get(0).size() > 8)
            throw new IllegalStateException("One bounded clause required in terminal set fragment");
        List<Domain> clause = tree.get(0);
        Set<Integer> bound = new HashSet<>(), used = new HashSet<>();
        String head = null;
        boolean constructor = false;
        for (Domain atom : clause) {
            work.run();
            String predicate = atom.getPredicate(view).toString(view);
            if (atom.isSystem(view) || atom.isCalculated(view) || "rule(1)".equals(predicate))
                throw new IllegalStateException("Ordinary predicate required in terminal set fragment");
            boolean fact = clause.size() == 1;
            if (!fact && atom.isAntc()) {
                if (head != null) throw new IllegalStateException("Exactly one positive rule head required");
                head = predicate;
            } else if (!fact) {
                inputs.add(predicate);
            }
            for (IArgument argument : atom.getArguments()) {
                work.run();
                if (argument.getType() == ArgumentType.TERM
                        && SemanticTermSnapshot.isOrdinaryValue(argument.getValue(view))) continue;
                if (!fact && argument.getType() == ArgumentType.TVARIABLE) {
                    int position = ContextSetPattern.variablePosition(argument, rule, view);
                    if (atom.isAntc()) used.add(position);
                    else bound.add(position);
                } else if (!fact && atom.isAntc() && argument.getType() == ArgumentType.FUNCTION) {
                    ContextSetPattern.capture((Function) argument.getObject(view), rule, view, work)
                            .collectVariables(used, work);
                    constructor = true;
                } else {
                    throw new IllegalStateException("Fact terms and ordinary premise arguments required");
                }
            }
        }
        if (clause.size() == 1) return;
        if (head == null || !constructor || !bound.containsAll(used))
            throw new IllegalStateException("Set head variables must all be bound by factual premises");
        outputs.add(head);
    }
}
