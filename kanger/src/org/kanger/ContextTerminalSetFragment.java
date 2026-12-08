/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kanger.enums.ArgumentType;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IRule;
import org.kanger.units.Domain;
import org.kanger.units.Function;
import org.kanger.units.Rule;

/** Structural preflight for explicit facts and terminal flat-set Horn heads. */
public final class ContextTerminalSetFragment {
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
                throw new IllegalStateException("Terminal output predicate is also a premise: " + input);
        }
        for (int i = 0; i < views.size(); i++) {
            work.run();
            requireExactInventory(views.get(i), inventories.get(i));
        }
    }

    static List<ContextProductionCapture.Clause> groundFromFacts(Mind view, ContextProductionInventory inventory,
            Runnable work) throws Exception {
        return groundFromFacts(Collections.singletonList(view), Collections.singletonList(inventory), work);
    }

    /** Ground one explicitly composed cut. Callers keep independent sibling cuts distinct. */
    static List<ContextProductionCapture.Clause> groundFromFacts(List<Mind> views,
            List<ContextProductionInventory> inventories, Runnable work) throws Exception {
        requireFactBoundTerminalRules(views, inventories, work);
        Map<String, List<List<SemanticTermSnapshot>>> facts = new HashMap<>();
        for (int i = 0; i < views.size(); i++) {
            addFacts(views.get(i), inventories.get(i), true, facts, work);
        }
        List<ContextProductionCapture.Clause> result = new ArrayList<>();
        for (int i = 0; i < views.size(); i++) {
            groundRules(views.get(i), inventories.get(i), facts, result, work);
        }
        for (int i = 0; i < views.size(); i++) {
            work.run();
            requireExactInventory(views.get(i), inventories.get(i));
        }
        return Collections.unmodifiableList(result);
    }

    /** Audit semantic coverage using a fact-value product instead of the premise join. */
    static void auditForwardCoverage(List<Mind> views, List<ContextProductionInventory> inventories,
            List<ContextProductionCapture.Clause> observed, int maximumInstances, Runnable work) throws Exception {
        if (maximumInstances < 1) throw new IllegalArgumentException("Positive coverage instance limit required");
        requireFactBoundTerminalRules(views, inventories, work);
        Map<String, List<List<SemanticTermSnapshot>>> facts = new HashMap<>();
        for (int i = 0; i < views.size(); i++) {
            addFacts(views.get(i), inventories.get(i), true, facts, work);
        }
        List<SemanticTermSnapshot> domain = new ArrayList<>();
        for (List<List<SemanticTermSnapshot>> tuples : facts.values()) {
            for (List<SemanticTermSnapshot> tuple : tuples) {
                work.run();
                for (SemanticTermSnapshot value : tuple) {
                    work.run();
                    boolean known = false;
                    for (SemanticTermSnapshot old : domain) {
                        if (old.semanticallyEquals(value, work)) {
                            known = true;
                            break;
                        }
                    }
                    if (!known) domain.add(value);
                }
            }
        }
        if (domain.isEmpty() && !facts.isEmpty())
            throw new IllegalStateException("Terminal coverage requires a fact value domain");
        List<ContextProductionCapture.Clause> expected = new ArrayList<>();
        int remaining = maximumInstances;
        if (!domain.isEmpty()) {
            for (int i = 0; i < views.size(); i++) {
                Mind view = views.get(i);
                for (ContextProductionInventory.Row row : inventories.get(i).primary) {
                    work.run();
                    Rule rule = (Rule) view.getRules().get(row.nativeRule);
                    for (List<Domain> branch : rule.getTree()) {
                        if (branch.size() == 1) continue;
                        if (remaining == 0) throw new IllegalStateException("Terminal coverage instance limit");
                        List<ContextProductionCapture.Clause> instances = ContextProductionCapture.Clause
                                .enumerateSetInstances(branch, rule, view, domain, remaining, work);
                        remaining -= instances.size();
                        for (ContextProductionCapture.Clause instance : instances) {
                            work.run();
                            boolean applicable = true;
                            for (ContextProductionCapture.Atom atom : instance.literals) {
                                work.run();
                                if (!atom.positive && !hasMatchingFact(atom, facts, work)) {
                                    applicable = false;
                                    break;
                                }
                            }
                            if (applicable) expected.add(instance);
                        }
                    }
                }
            }
        }
        requireClauseCoverage(expected, observed, work);
        requireClauseCoverage(observed, expected, work);
        for (int i = 0; i < views.size(); i++) {
            work.run();
            requireExactInventory(views.get(i), inventories.get(i));
        }
    }

    private static void requireClauseCoverage(List<ContextProductionCapture.Clause> required,
            List<ContextProductionCapture.Clause> supplied, Runnable work) {
        for (ContextProductionCapture.Clause clause : required) {
            work.run();
            boolean present = false;
            for (ContextProductionCapture.Clause candidate : supplied) {
                work.run();
                if (clause.equivalent(candidate, work)) {
                    present = true;
                    break;
                }
            }
            if (!present) throw new IllegalStateException("Terminal forward coverage differs from fact-value audit");
        }
    }

    /** Check stored forward rows against derivations in the same original view. */
    public static void requireLocalForwardCacheCoverage(Mind view, ContextProductionInventory inventory, Runnable work)
            throws Exception {
        List<ContextProductionCapture.Clause> grounded = groundFromFacts(view, inventory, work);
        for (ContextProductionInventory.Row row : inventory.generated) {
            work.run();
            Rule cached = (Rule) view.getRules().get(row.nativeRule);
            List<List<Domain>> tree = cached.getTree();
            if (tree.size() != 1 || tree.get(0).size() != 1 || !tree.get(0).get(0).isAntc())
                throw new IllegalStateException("Only a positive ground cache row can be justified by terminal forward coverage");
            ContextProductionCapture.Atom atom = positiveHead(ContextProductionCapture.Clause.instantiateSetClause(
                    tree.get(0), cached, view, Collections.emptyMap(), work));
            boolean supported = false;
            for (ContextProductionCapture.Clause application : grounded) {
                work.run();
                if (sameGroundAtom(atom, positiveHead(application), work)) {
                    supported = true;
                    break;
                }
            }
            if (!supported)
                throw new IllegalStateException("Generated row lacks a local terminal forward derivation");
        }
        requireExactInventory(view, inventory);
    }

    /** Find forward heads contradicted by explicit negative facts in this checked cut. */
    public static List<ContextProductionCapture.Clause> findOpposedApplications(List<Mind> views,
            List<ContextProductionInventory> inventories, Runnable work) throws Exception {
        return findOppositions(views, inventories, false, 0, work);
    }

    /** Find explicit fact and forward-head oppositions in one checked cut. */
    public static List<ContextProductionCapture.Clause> findAuditedCutOppositions(List<Mind> views,
            List<ContextProductionInventory> inventories, int maximumInstances, Runnable work) throws Exception {
        if (maximumInstances < 1) throw new IllegalArgumentException("Positive coverage instance limit required");
        return findOppositions(views, inventories, true, maximumInstances, work);
    }

    private static List<ContextProductionCapture.Clause> findOppositions(List<Mind> views,
            List<ContextProductionInventory> inventories, boolean includeFacts, int maximumInstances,
            Runnable work) throws Exception {
        List<ContextProductionCapture.Clause> grounded = new ArrayList<>(groundFromFacts(views, inventories, work));
        if (maximumInstances > 0) auditForwardCoverage(views, inventories, grounded, maximumInstances, work);
        if (includeFacts) {
            for (int i = 0; i < views.size(); i++) {
                Mind view = views.get(i);
                for (ContextProductionInventory.Row row : inventories.get(i).primary) {
                    work.run();
                    Rule rule = (Rule) view.getRules().get(row.nativeRule);
                    List<Domain> clause = rule.getTree().get(0);
                    if (rule.getTree().size() == 1 && clause.size() == 1 && clause.get(0).isAntc()) {
                        grounded.add(ContextProductionCapture.Clause.instantiateSetClause(
                                clause, rule, view, Collections.emptyMap(), work));
                    }
                }
            }
        }
        Map<String, List<List<SemanticTermSnapshot>>> negatives = new HashMap<>();
        for (int i = 0; i < views.size(); i++) {
            addFacts(views.get(i), inventories.get(i), false, negatives, work);
        }
        List<ContextProductionCapture.Clause> matches = new ArrayList<>();
        for (ContextProductionCapture.Clause clause : grounded) {
            for (ContextProductionCapture.Atom atom : clause.literals) {
                work.run();
                if (atom.positive && hasMatchingFact(atom, negatives, work)) matches.add(clause);
            }
        }
        for (int i = 0; i < views.size(); i++) {
            work.run();
            requireExactInventory(views.get(i), inventories.get(i));
        }
        return Collections.unmodifiableList(matches);
    }

    /** Diagnostic delta relative to the same connected views without Source. */
    public static List<ContextProductionCapture.Clause> findSourceAnchoredOppositions(
            Mind source, ContextProductionInventory sourceRows, List<Mind> members,
            List<ContextProductionInventory> memberRows, Runnable work) throws Exception {
        return findSourceAnchoredOppositions(source, sourceRows, members, memberRows, 0, work);
    }

    /** Audit both compositions before subtracting opposition already present among the members. */
    public static List<ContextProductionCapture.Clause> findAuditedSourceAnchoredOppositions(
            Mind source, ContextProductionInventory sourceRows, List<Mind> members,
            List<ContextProductionInventory> memberRows, int maximumInstances, Runnable work) throws Exception {
        if (maximumInstances < 1) throw new IllegalArgumentException("Positive coverage instance limit required");
        return findSourceAnchoredOppositions(source, sourceRows, members, memberRows, maximumInstances, work);
    }

    private static List<ContextProductionCapture.Clause> findSourceAnchoredOppositions(
            Mind source, ContextProductionInventory sourceRows, List<Mind> members,
            List<ContextProductionInventory> memberRows, int maximumInstances, Runnable work) throws Exception {
        List<Mind> views = new ArrayList<>();
        views.add(source);
        views.addAll(members);
        List<ContextProductionInventory> inventories = new ArrayList<>();
        inventories.add(sourceRows);
        inventories.addAll(memberRows);
        List<ContextProductionCapture.Clause> complete = findOppositions(views, inventories, true, maximumInstances, work);
        if (members.isEmpty()) return complete;
        List<ContextProductionCapture.Clause> baseline = findOppositions(members, memberRows, true, maximumInstances, work);
        List<ContextProductionCapture.Clause> introduced = new ArrayList<>();
        for (ContextProductionCapture.Clause clause : complete) {
            ContextProductionCapture.Atom head = positiveHead(clause);
            boolean existing = false;
            for (ContextProductionCapture.Clause old : baseline) {
                work.run();
                if (sameGroundAtom(head, positiveHead(old), work)) {
                    existing = true;
                    break;
                }
            }
            if (!existing) introduced.add(clause);
        }
        for (int i = 0; i < views.size(); i++) {
            work.run();
            requireExactInventory(views.get(i), inventories.get(i));
        }
        return Collections.unmodifiableList(introduced);
    }

    private static ContextProductionCapture.Atom positiveHead(ContextProductionCapture.Clause clause) {
        return clause.literals.stream().filter(atom -> atom.positive).findFirst()
                .orElseThrow(() -> new IllegalStateException("Grounded terminal rule lost its positive head"));
    }

    private static boolean sameGroundAtom(ContextProductionCapture.Atom left, ContextProductionCapture.Atom right,
            Runnable work) {
        if (!left.predicate.equals(right.predicate) || left.arguments.size() != right.arguments.size()) return false;
        for (int i = 0; i < left.arguments.size(); i++) {
            if (!left.arguments.get(i).value.semanticallyEquals(right.arguments.get(i).value, work)) return false;
        }
        return true;
    }

    private static boolean hasMatchingFact(ContextProductionCapture.Atom atom,
            Map<String, List<List<SemanticTermSnapshot>>> facts, Runnable work) {
        String key = atom.predicate + "(" + atom.arguments.size() + ")";
        for (List<SemanticTermSnapshot> fact : facts.getOrDefault(key, Collections.emptyList())) {
            work.run();
            boolean same = true;
            for (int i = 0; i < fact.size(); i++) {
                if (!atom.arguments.get(i).value.semanticallyEquals(fact.get(i), work)) {
                    same = false;
                    break;
                }
            }
            if (same) return true;
        }
        return false;
    }

    private static void addFacts(Mind view, ContextProductionInventory inventory, boolean positive,
            Map<String, List<List<SemanticTermSnapshot>>> facts, Runnable work) throws Exception {
        for (ContextProductionInventory.Row row : inventory.primary) {
            work.run();
            Rule rule = (Rule) view.getRules().get(row.nativeRule);
            List<Domain> clause = rule.getTree().get(0);
            if (rule.getTree().size() == 1 && clause.size() == 1 && clause.get(0).isAntc() == positive) {
                Domain fact = clause.get(0);
                List<SemanticTermSnapshot> values = new ArrayList<>();
                for (IArgument argument : fact.getArguments()) {
                    values.add(SemanticTermSnapshot.capture(argument.getValue(view), work));
                }
                facts.computeIfAbsent(fact.getPredicate(view).toString(view), key -> new ArrayList<>()).add(values);
            }
        }
    }

    private static void groundRules(Mind view, ContextProductionInventory inventory,
            Map<String, List<List<SemanticTermSnapshot>>> facts, List<ContextProductionCapture.Clause> result,
            Runnable work) throws Exception {
        for (ContextProductionInventory.Row row : inventory.primary) {
            work.run();
            Rule rule = (Rule) view.getRules().get(row.nativeRule);
            for (List<Domain> clause : rule.getTree()) {
                if (clause.size() == 1) continue;
                List<Map<Integer, SemanticTermSnapshot>> bindings = Collections.singletonList(Collections.emptyMap());
                for (Domain premise : clause) {
                    work.run();
                    if (premise.isAntc()) continue;
                    List<List<SemanticTermSnapshot>> tuples =
                            facts.getOrDefault(premise.getPredicate(view).toString(view), Collections.emptyList());
                    List<Map<Integer, SemanticTermSnapshot>> joined = new ArrayList<>();
                    for (Map<Integer, SemanticTermSnapshot> binding : bindings) {
                        for (List<SemanticTermSnapshot> tuple : tuples) {
                            work.run();
                            Map<Integer, SemanticTermSnapshot> match = matchFact(premise, rule, view, binding, tuple, work);
                            if (match != null) joined.add(match);
                        }
                    }
                    bindings = joined;
                }
                for (Map<Integer, SemanticTermSnapshot> binding : bindings) {
                    work.run();
                    result.add(ContextProductionCapture.Clause.instantiateSetClause(clause, rule, view, binding, work));
                }
            }
        }
    }

    private static Map<Integer, SemanticTermSnapshot> matchFact(Domain premise, Rule rule, Mind view,
            Map<Integer, SemanticTermSnapshot> binding, List<SemanticTermSnapshot> values, Runnable work) throws Exception {
        Map<Integer, SemanticTermSnapshot> match = new HashMap<>(binding);
        for (int i = 0; i < values.size(); i++) {
            work.run();
            IArgument argument = premise.getArguments().get(i);
            SemanticTermSnapshot actual = values.get(i);
            SemanticTermSnapshot expected;
            if (argument.getType() == ArgumentType.TVARIABLE) {
                int position = ContextSetPattern.variablePosition(argument, rule, view);
                expected = match.putIfAbsent(position, actual);
                if (expected == null) continue;
            } else {
                expected = SemanticTermSnapshot.capture(argument.getValue(view), work);
            }
            if (!expected.semanticallyEquals(actual, work)) return null;
        }
        return match;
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
        if (tree.isEmpty() || tree.size() > 8)
            throw new IllegalStateException("Bounded clause count required in terminal set fragment");
        boolean constructor = false;
        for (List<Domain> clause : tree) {
            if (clause.isEmpty() || clause.size() > 8 || (tree.size() > 1 && clause.size() == 1))
                throw new IllegalStateException("Bounded rule clauses required in terminal set fragment");
            constructor |= checkClause(rule, clause, view, inputs, outputs, work);
        }
        if (!constructor && tree.get(0).size() > 1)
            throw new IllegalStateException("Set-producing declaration required in terminal set fragment");
    }

    private static boolean checkClause(Rule rule, List<Domain> clause, Mind view, Set<String> inputs,
            Set<String> outputs, Runnable work) throws Exception {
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
        if (clause.size() == 1) return false;
        if (head == null || !bound.containsAll(used))
            throw new IllegalStateException("Set head variables must all be bound by factual premises");
        outputs.add(head);
        return constructor;
    }
}
