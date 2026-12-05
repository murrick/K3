/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger;

import java.util.*;
import org.kanger.enums.QueryPass;
import org.kanger.enums.ArgumentType;
import org.kanger.enums.Enums;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Domain;
import org.kanger.units.Rule;
import org.kanger.units.TVariable;

/**
 * Opt-in, detached observation of native qualification applications before
 * stored-conclusion suppression. This journal does not itself certify a
 * fixed point, completeness, attribution or acceptance of a Context candidate.
 */
public final class ContextProductionCapture implements AutoCloseable {
    private static final ThreadLocal<ContextProductionCapture> ACTIVE = new ThreadLocal<>();

    public static final class ExactAnswerObservation {
        public final Boolean result;
        public final List<Map<Integer, SemanticTermSnapshot>> rows;

        private ExactAnswerObservation(Boolean result, List<Map<Integer, SemanticTermSnapshot>> rows) {
            this.result = result;
            this.rows = rows;
        }
    }

    /** Observe only the true rows of one local canonical read, without federated continuation. */
    public static ExactAnswerObservation observeLocalExactAnswers(Mind boundary, String query, Map<String, Integer> positions,
            Runnable work) throws Exception {
        if (boundary.getUser().getCurrentMind() != boundary)
            throw new IllegalStateException("Current owning answer boundary required");
        return observeExactAnswers(boundary, boundary, query, positions, Collections.emptyList(), work);
    }

    /** Observe one live proposed child without publishing its staged rules or query state. */
    public static ExactAnswerObservation observePendingExactAnswers(Mind parent, Mind proposed, String query,
            Map<String, Integer> positions, Runnable work) throws Exception {
        return observePendingExactAnswers(parent, proposed, query, positions, Collections.emptyList(), work);
    }

    private static ExactAnswerObservation observePendingExactAnswers(Mind parent, Mind proposed, String query,
            Map<String, Integer> positions, List<SemanticTermSnapshot> parameters, Runnable work) throws Exception {
        Mind retained = parent.requirePendingValidationChild(proposed);
        org.kanger.interfaces.IMind active = parent.getUser().getCurrentMind();
        ExactAnswerObservation observed = observeExactAnswers(proposed, active, query, positions, parameters, work);
        if (parent.requirePendingValidationChild(proposed) != retained)
            throw new IllegalStateException("Pending answer ownership scope changed");
        return observed;
    }

    private static ExactAnswerObservation observeExactAnswers(Mind boundary, org.kanger.interfaces.IMind active,
            String query, Map<String, Integer> positions, List<SemanticTermSnapshot> parameters, Runnable work) throws Exception {
        if (query == null || query.isEmpty() || query.charAt(0) != Enums.SUC)
            throw new IllegalArgumentException("A native read query is required");
        work.run();
        Mind child = Mind.ephemeralChild(boundary);
        try {
            Queue<ITerm> arguments = new LinkedList<>();
            for (SemanticTermSnapshot parameter : parameters) {
                work.run();
                arguments.add(child.getTerms().projectSemantic(parameter.materialize()));
            }
            Boolean result = child.queryCanonical(query, arguments, false);
            if (boundary.getUser().getCurrentMind() != active)
                throw new IllegalStateException("Answer query changed its owning boundary");
            return new ExactAnswerObservation(result, Boolean.TRUE.equals(result)
                    ? captureExactAnswerRows(child.getValues(), positions, work) : Collections.emptyList());
        } finally {
            boundary.discardEphemeral(child);
        }
    }

    /** Ground a positive set head using an isolated query built from all its original premises. */
    public static List<Clause> groundPendingSetArgument(Mind parent, Mind mind, long ruleNumber, int branchIndex,
            String predicate, int argumentIndex, SemanticTermSnapshot target, Runnable work) throws Exception {
        IRule actual = mind.getRules().get(ruleNumber);
        if (!(actual instanceof Rule) || actual.isDeleted(mind) || actual.isQuery()
                || mind.getRules().isGenerated(actual))
            throw new IllegalArgumentException("Expected a live original rule for set grounding");
        Rule owner = (Rule) actual;
        List<Domain> branch = owner.getTree().get(branchIndex);
        Domain selected = null;
        for (Domain literal : branch) {
            work.run();
            if (!predicate.equals(literal.getPredicate(mind).getName(mind))) continue;
            if (selected != null) throw new IllegalArgumentException("Set grounding requires a unique selected literal");
            selected = literal;
        }
        if (selected == null || !selected.isAntc() || branch.size() < 2 || branch.size() > 8)
            throw new IllegalArgumentException("Positive set head and bounded ordinary premises required");
        Map<String, Integer> positions = new LinkedHashMap<>();
        List<String> premises = new ArrayList<>();
        Set<Integer> structuredPositions = new HashSet<>();
        List<SemanticTermSnapshot> parameters = new ArrayList<>();
        for (Domain premise : branch) {
            work.run();
            if (premise == selected) continue;
            String name = premise.getPredicate(mind).getName(mind);
            if (premise.isAntc() || premise.isSystem(mind) || premise.isCalculated(mind)
                    || !name.matches("[a-zA-Z_][a-zA-Z_0-9]*"))
                throw new IllegalArgumentException("Ordinary positive premise required");
            List<String> arguments = new ArrayList<>();
            for (IArgument argument : premise.getArguments()) {
                work.run();
                if (argument.getType() == ArgumentType.TERM) {
                    parameters.add(SemanticTermSnapshot.capture(argument.getValue(mind), work));
                    arguments.add("?");
                } else if (argument.getType() == ArgumentType.TVARIABLE) {
                    int position = ContextSetPattern.variablePosition(argument, owner, mind);
                    String variable = "v" + position;
                    positions.put(variable, position);
                    arguments.add(variable);
                } else if (argument.getType() == ArgumentType.FUNCTION) {
                    ContextSetPattern pattern = ContextSetPattern.capture(
                            (org.kanger.units.Function) argument.getObject(mind), owner, mind, work);
                    pattern.collectVariables(structuredPositions, work);
                    arguments.add(pattern.queryArgument(parameters, work));
                } else {
                    throw new IllegalArgumentException("Unsupported set grounding premise argument");
                }
            }
            if (arguments.isEmpty()) throw new IllegalArgumentException("Nonempty set grounding premise required");
            premises.add(name + "(" + String.join(",", arguments) + ")");
        }
        if (!new HashSet<>(positions.values()).containsAll(structuredPositions))
            throw new IllegalArgumentException("Set grounding premise positions must also occur as plain variables");
        if (positions.isEmpty()) throw new IllegalArgumentException("Variable binding required for set grounding");
        String query = "?$" + String.join(" $", positions.keySet()) + " " + String.join(",", premises) + ";";
        ExactAnswerObservation observed = observePendingExactAnswers(parent, mind, query, positions, parameters, work);
        return Clause.instantiateMatchingSetAssignments(
                branch, owner, mind, selected, argumentIndex, target, observed.rows, work);
    }

    /** Copy native answer rows into a detached, exact rule-relative assignment domain. */
    static List<Map<Integer, SemanticTermSnapshot>> captureExactAnswerRows(
            Iterable<Map<String, ITerm>> rows, Map<String, Integer> positions, Runnable work) throws Exception {
        if (positions.isEmpty()) throw new IllegalArgumentException("Explicit answer positions required");
        Set<Integer> seen = new HashSet<>();
        for (Map.Entry<String, Integer> binding : positions.entrySet()) {
            work.run();
            if (binding.getKey() == null || binding.getKey().isEmpty() || binding.getValue() == null
                    || binding.getValue() < 0 || !seen.add(binding.getValue()))
                throw new IllegalArgumentException("Unique named rule positions required");
        }
        List<Map<Integer, SemanticTermSnapshot>> captured = new ArrayList<>();
        for (Map<String, ITerm> row : rows) {
            work.run();
            Map<Integer, SemanticTermSnapshot> assignment = new HashMap<>();
            for (Map.Entry<String, Integer> binding : positions.entrySet()) {
                work.run();
                ITerm value = row.get(binding.getKey());
                if (value == null) throw new IllegalArgumentException("Missing answer value for " + binding.getKey());
                assignment.put(binding.getValue(), SemanticTermSnapshot.capture(value, work));
            }
            captured.add(Collections.unmodifiableMap(assignment));
        }
        return Collections.unmodifiableList(captured);
    }

    /** Exact primary source occurrence supplied by the isolated replay owner. */
    public static final class Source {
        public final UUID context;
        public final long revision, rule;
        public final boolean localX;
        public final String view;
        public Source(UUID context, long revision, long rule, boolean localX, String view) {
            if (context == null || revision < 0 || rule < 0 || view == null)
                throw new IllegalArgumentException("Exact source and effective-view identity required");
            this.context = context; this.revision = revision; this.rule = rule;
            this.localX = localX; this.view = view;
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Source)) return false;
            Source s = (Source) other;
            return context.equals(s.context) && revision == s.revision && rule == s.rule
                    && localX == s.localX && view.equals(s.view);
        }
        @Override public int hashCode() { return Objects.hash(context, revision, rule, localX, view); }
    }

    /** Semantic signed ground; transport never recompiles rendered argument text. */
    public static final class Fact {
        public final String predicate;
        public final boolean positive;
        public final List<SemanticTermSnapshot> arguments;
        private Fact(String predicate, boolean positive, List<SemanticTermSnapshot> arguments) {
            this.predicate = predicate; this.positive = positive;
            this.arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
        }
        static Fact ground(String predicate, boolean positive, List<SemanticTermSnapshot> arguments) {
            if (predicate == null || arguments == null || arguments.contains(null))
                throw new IllegalArgumentException("Complete ground atom required");
            return new Fact(predicate, positive, arguments);
        }

        static Fact of(Domain domain, Mind mind, boolean opposite) throws Exception {
            if (!domain.isComplete() || domain.isSystem(mind) || domain.isCalculated(mind)
                    || "rule(1)".equals(domain.getPredicate(mind).toString(mind))) return null;
            List<SemanticTermSnapshot> arguments = new ArrayList<>();
            for (IArgument argument : domain.getArguments()) {
                ITerm value = argument.getValue(mind);
                if (!SemanticTermSnapshot.isOrdinaryValue(value)) return null;
                arguments.add(SemanticTermSnapshot.capture(value));
            }
            return new Fact(domain.getPredicate(mind).getName(mind),
                    opposite ? !domain.isAntc() : domain.isAntc(), arguments);
        }
        public boolean equivalent(Fact other) {
            if (other == null || positive != other.positive || !predicate.equals(other.predicate)
                    || arguments.size() != other.arguments.size()) return false;
            for (int i = 0; i < arguments.size(); ++i)
                if (!arguments.get(i).semanticallyEquals(other.arguments.get(i))) return false;
            return true;
        }
        public Fact opposite() { return new Fact(predicate,!positive,arguments); }
        /** A placeholder carrier; arguments must be canonically projected into target. */
        public String assertion() {
            StringBuilder text = new StringBuilder(positive ? "!" : "!~").append(predicate).append('(');
            for (int i = 0; i < arguments.size(); ++i) {
                if (i != 0) text.append(',');
                text.append('?');
            }
            return text.append(");").toString();
        }
        public Queue<ITerm> project(Mind target) throws Exception {
            Queue<ITerm> result = new LinkedList<>();
            for (SemanticTermSnapshot argument : arguments)
                result.add(target.getTerms().projectSemantic(argument.materialize()));
            return result;
        }
    }

    /** A slot is either an ordinary semantic value or a clause-local universal variable. */
    public static final class Slot {
        public final SemanticTermSnapshot value;
        public final int variable;
        private Slot(SemanticTermSnapshot value, int variable) { this.value = value; this.variable = variable; }
    }
    public static final class Atom {
        public final String predicate;
        public final boolean positive;
        public final List<Slot> arguments;
        private Atom(String predicate, boolean positive, List<Slot> arguments) {
            this.predicate = predicate; this.positive = positive;
            this.arguments = Collections.unmodifiableList(new ArrayList<>(arguments));
        }
        private static Atom of(Fact fact) {
            List<Slot> slots = new ArrayList<>();
            for (SemanticTermSnapshot value : fact.arguments) slots.add(new Slot(value, -1));
            return new Atom(fact.predicate, fact.positive, slots);
        }
        private static Atom of(Domain domain, Mind mind, boolean unbound, Map<Long,Integer> variables) throws Exception {
            return of(domain,mind,unbound,variables,false);
        }
        private static Atom of(Domain domain, Mind mind, boolean unbound, Map<Long,Integer> variables,
                               boolean declaration) throws Exception {
            if (domain.isSystem(mind) || domain.isCalculated(mind)
                    || "rule(1)".equals(domain.getPredicate(mind).toString(mind))) return null;
            List<Slot> slots = new ArrayList<>();
            for (IArgument argument : domain.getArguments()) {
                if ((declaration && argument.getType() == ArgumentType.TVARIABLE) || argument.isEmpty(mind)) {
                    if (!unbound || argument.getType() != ArgumentType.TVARIABLE) return null;
                    Integer variable = variables.get(argument.getId());
                    if (variable == null) { variable = variables.size(); variables.put(argument.getId(), variable); }
                    slots.add(new Slot(null, variable));
                } else {
                    ITerm value = argument.getValue(mind);
                    if (!SemanticTermSnapshot.isOrdinaryValue(value)) return null;
                    slots.add(new Slot(SemanticTermSnapshot.capture(value), -1));
                }
            }
            return new Atom(domain.getPredicate(mind).getName(mind), domain.isAntc(), slots);
        }
        public Fact fact() {
            List<SemanticTermSnapshot> values = new ArrayList<>();
            for (Slot slot : arguments) { if (slot.variable >= 0) return null; values.add(slot.value); }
            return new Fact(predicate, positive, values);
        }
        private boolean matches(Atom other, Map<Integer,Integer> forward, Map<Integer,Integer> reverse) { return matches(other,forward,reverse,()->{}); }
        private boolean matches(Atom other, Map<Integer,Integer> forward, Map<Integer,Integer> reverse,Runnable work) {
            if (positive != other.positive || !predicate.equals(other.predicate) || arguments.size() != other.arguments.size()) return false;
            for (int i=0; i<arguments.size(); ++i) {
                work.run();Slot left = arguments.get(i), right = other.arguments.get(i);
                if (left.variable < 0 || right.variable < 0) {
                    if (left.variable != right.variable || !left.value.semanticallyEquals(right.value)) return false;
                } else {
                    Integer mapped = forward.get(left.variable), back = reverse.get(right.variable);
                    if ((mapped != null && mapped.intValue() != right.variable) || (back != null && back.intValue() != left.variable)) return false;
                    forward.put(left.variable, right.variable); reverse.put(right.variable, left.variable);
                }
            }
            return true;
        }
        private boolean identical(Atom other) {
            Map<Integer,Integer> identity = new HashMap<>();
            for (Slot slot : arguments) if (slot.variable >= 0) identity.put(slot.variable, slot.variable);
            return matches(other, new HashMap<>(identity), new HashMap<>(identity));
        }
    }

    /** Detached disjunction; scoped variables never become ordinary facts or values. */
    public static final class Clause {
        public final List<Atom> literals;
        public final Set<Integer> variables;
        public Clause(List<Fact> literals) { this(atoms(literals)); }
        private static List<Atom> atoms(List<Fact> facts) {
            List<Atom> atoms = new ArrayList<>(); for (Fact fact : facts) atoms.add(Atom.of(Objects.requireNonNull(fact))); return atoms;
        }
        private Clause(Collection<Atom> literals) {
            if (literals.isEmpty()) throw new IllegalArgumentException("Nonempty clause required");
            List<Atom> copy = new ArrayList<>();
            for (Atom atom : literals) { boolean exists = false;
                for (Atom old : copy) exists |= old.identical(atom);
                if (!exists) copy.add(atom);
            }
            this.literals = Collections.unmodifiableList(copy);
            Set<Integer> variables = new TreeSet<>();
            for (Atom atom : copy) for (Slot slot : atom.arguments) if (slot.variable >= 0) variables.add(slot.variable);
            this.variables = Collections.unmodifiableSet(variables);
        }
        static Clause of(List<Domain> branch, Mind mind, boolean unbound) throws Exception {
            List<Atom> atoms = new ArrayList<>(); Map<Long,Integer> variables = new HashMap<>();
            for (Domain domain : branch) {
                Atom atom = Atom.of(domain, mind, unbound, variables);
                if (atom == null) return null;
                atoms.add(atom);
            }
            return atoms.isEmpty() ? null : new Clause(atoms);
        }
        static Clause shapeOf(List<Domain> branch, Mind mind) throws Exception {
            List<Atom> atoms = new ArrayList<>(); Map<Long,Integer> variables = new HashMap<>();
            for (Domain domain : branch) {
                Atom atom = Atom.of(domain,mind,true,variables,true);
                if (atom == null) return null;
                atoms.add(atom);
            }
            return atoms.isEmpty() ? null : new Clause(atoms);
        }
        /** Instantiate a native clause with flat set constructors using rule-relative bindings. */
        static Clause instantiateSetClause(List<Domain> branch, org.kanger.units.Rule owner, Mind mind,
                Map<Integer, SemanticTermSnapshot> assignment, Runnable work) throws Exception {
            if (branch.isEmpty() || branch.size() > 8)
                throw new IllegalArgumentException("Native clause width limit");
            List<Atom> atoms = new ArrayList<>();
            for (Domain domain : branch) {
                work.run();
                if (domain.isSystem(mind) || domain.isCalculated(mind)
                        || "rule(1)".equals(domain.getPredicate(mind).toString(mind)))
                    throw new IllegalArgumentException("Ordinary native clause required");
                List<Slot> slots = new ArrayList<>();
                for (IArgument argument : domain.getArguments()) {
                    work.run();
                    SemanticTermSnapshot value;
                    switch (argument.getType()) {
                        case TVARIABLE:
                            value = ContextSetPattern.requireBinding(
                                    ContextSetPattern.variablePosition(argument, owner, mind), assignment);
                            break;
                        case FUNCTION:
                            value = ContextSetPattern.capture(
                                    (org.kanger.units.Function) argument.getObject(mind), owner, mind, work)
                                    .instantiate(assignment, work);
                            break;
                        case TERM:
                            ITerm term = argument.getValue(mind);
                            if (!SemanticTermSnapshot.isOrdinaryValue(term))
                                throw new IllegalArgumentException("Ordinary clause constant required");
                            value = SemanticTermSnapshot.capture(term, work);
                            break;
                        default:
                            throw new IllegalArgumentException("Unsupported native clause argument");
                    }
                    slots.add(new Slot(value, -1));
                }
                atoms.add(new Atom(domain.getPredicate(mind).getName(mind), domain.isAntc(), slots));
            }
            return new Clause(atoms);
        }

        /** Ground a one-position clause for each exact candidate satisfying its selected set argument. */
        static List<Clause> instantiateMatchingSetInputs(List<Domain> branch, org.kanger.units.Rule owner,
                Mind mind, Domain selected, int argumentIndex, SemanticTermSnapshot target,
                Map<Integer, SemanticTermSnapshot> fixed, Iterable<SemanticTermSnapshot> candidates, Runnable work) throws Exception {
            ContextSetPattern pattern = selectedSetPattern(branch, owner, mind, selected, argumentIndex, work)
                    .substituteFixed(fixed, work);
            Set<Integer> positions = new HashSet<>();
            pattern.collectVariables(positions, work);
            if (positions.size() != 1) throw new IllegalArgumentException("Exactly one unbound set position required");
            int position = positions.iterator().next();
            List<Clause> result = new ArrayList<>();
            Map<Integer, SemanticTermSnapshot> assignment = new HashMap<>();
            for (Map.Entry<Integer, SemanticTermSnapshot> entry : fixed.entrySet()) {
                work.run();
                assignment.put(entry.getKey(), entry.getValue());
            }
            for (SemanticTermSnapshot match : pattern.matchingExactInputs(target, candidates, work)) {
                work.run();
                assignment.put(position, match);
                result.add(instantiateSetClause(branch, owner, mind, assignment, work));
            }
            return Collections.unmodifiableList(result);
        }

        static final class SetTarget {
            final Domain literal;
            final int argument;
            final SemanticTermSnapshot value;

            SetTarget(Domain literal, int argument, SemanticTermSnapshot value) {
                this.literal = Objects.requireNonNull(literal);
                this.argument = argument;
                this.value = Objects.requireNonNull(value);
            }
        }

        static List<Clause> instantiateMatchingSetAssignments(List<Domain> branch, org.kanger.units.Rule owner,
                Mind mind, Domain selected, int argumentIndex, SemanticTermSnapshot target,
                Iterable<Map<Integer, SemanticTermSnapshot>> candidates, Runnable work) throws Exception {
            return instantiateMatchingSetAssignments(branch, owner, mind,
                    Collections.singletonList(new SetTarget(selected, argumentIndex, target)), candidates, work);
        }

        /** Ground only rows that satisfy every selected constructor together. */
        static List<Clause> instantiateMatchingSetAssignments(List<Domain> branch, org.kanger.units.Rule owner,
                Mind mind, List<SetTarget> targets, Iterable<Map<Integer, SemanticTermSnapshot>> candidates,
                Runnable work) throws Exception {
            if (targets.isEmpty()) throw new IllegalArgumentException("At least one set target required");
            List<ContextSetPattern> patterns = new ArrayList<>();
            for (SetTarget target : targets) {
                work.run();
                patterns.add(selectedSetPattern(branch, owner, mind, target.literal, target.argument, work));
            }
            List<Clause> result = new ArrayList<>();
            for (Map<Integer, SemanticTermSnapshot> assignment : candidates) {
                work.run();
                boolean matches = true;
                for (int i = 0; i < patterns.size(); i++) {
                    work.run();
                    if (!patterns.get(i).instantiate(assignment, work).semanticallyEquals(targets.get(i).value, work)) {
                        matches = false;
                        break;
                    }
                }
                if (matches) result.add(instantiateSetClause(branch, owner, mind, assignment, work));
            }
            return Collections.unmodifiableList(result);
        }

        private static ContextSetPattern selectedSetPattern(List<Domain> branch, org.kanger.units.Rule owner,
                Mind mind, Domain selected, int argumentIndex, Runnable work) throws Exception {
            if (!branch.contains(selected)) throw new IllegalArgumentException("Selected literal must belong to the clause");
            IArgument argument = selected.getArguments().get(argumentIndex);
            if (argument.getType() != ArgumentType.FUNCTION)
                throw new IllegalArgumentException("Selected argument must be a set constructor");
            return ContextSetPattern.capture((org.kanger.units.Function) argument.getObject(mind), owner, mind, work);
        }

        /** Finite instances over a caller-supplied domain. This operation issues no model verdict. */
        static List<Clause> enumerateSetInstances(List<Domain> branch, org.kanger.units.Rule owner,
                Mind mind, List<SemanticTermSnapshot> domain, int maximumInstances, Runnable work)
                throws Exception {
            if (domain.isEmpty() || maximumInstances < 1)
                throw new IllegalArgumentException("Nonempty domain and positive instance limit required");
            Set<Integer> positions = new TreeSet<>();
            for (Domain literal : branch) {
                work.run();
                for (IArgument argument : literal.getArguments()) {
                    work.run();
                    if (argument.getType() == ArgumentType.TVARIABLE) {
                        positions.add(ContextSetPattern.variablePosition(argument, owner, mind));
                    } else if (argument.getType() == ArgumentType.FUNCTION) {
                        ContextSetPattern.capture((org.kanger.units.Function) argument.getObject(mind),
                                owner, mind, work).collectVariables(positions, work);
                    }
                }
            }
            int count = 1;
            for (int ignored : positions) {
                work.run();
                if (count > maximumInstances / domain.size())
                    throw new IllegalStateException("Set clause instance limit");
                count *= domain.size();
            }
            List<Clause> instances = new ArrayList<>();
            for (int ordinal = 0; ordinal < count; ordinal++) {
                work.run();
                Map<Integer, SemanticTermSnapshot> assignment = new HashMap<>();
                int digits = ordinal;
                for (int position : positions) {
                    work.run();
                    assignment.put(position, Objects.requireNonNull(domain.get(digits % domain.size())));
                    digits /= domain.size();
                }
                instances.add(instantiateSetClause(branch, owner, mind, assignment, work));
            }
            return Collections.unmodifiableList(instances);
        }

        /**
         * Verify that every argument in these ground instances occurs in the explicit domain.
         * The result identifies the first missing value, if any.
         */
        static java.util.Optional<SemanticTermSnapshot> firstValueOutsideDomain(
                List<Clause> instances, List<SemanticTermSnapshot> domain, Runnable work) {
            for (Clause clause : instances) {
                if (!clause.variables.isEmpty())
                    throw new IllegalArgumentException("Ground set instances required");
                for (Atom literal : clause.literals) {
                    for (Slot argument : literal.arguments) {
                        boolean present = false;
                        for (SemanticTermSnapshot value : domain) {
                            work.run();
                            if (argument.value.semanticallyEquals(value)) {
                                present = true;
                                break;
                            }
                        }
                        if (!present) return java.util.Optional.of(argument.value);
                    }
                }
            }
            return java.util.Optional.empty();
        }

        public boolean equivalent(Clause other) { return equivalent(other,()->{}); }
        boolean equivalent(Clause other,Runnable work) {
            if (other == null || literals.size() != other.literals.size() || variables.size() != other.variables.size()) return false;
            return match(other, 0, new boolean[literals.size()], new HashMap<Integer,Integer>(), new HashMap<Integer,Integer>(), new int[]{10000},work);
        }
        private boolean match(Clause other, int slot, boolean[] used, Map<Integer,Integer> forward,
                              Map<Integer,Integer> reverse, int[] budget,Runnable work) {
            work.run();if (--budget[0] < 0) throw new IllegalStateException("Clause comparison budget; qualification incomplete");
            if (slot == literals.size()) return true;
            for (int i=0; i<used.length; ++i) if (!used[i]) {
                work.run();if (--budget[0] < 0) throw new IllegalStateException("Clause comparison budget; qualification incomplete");
                Map<Integer,Integer> next = new HashMap<>(forward), back = new HashMap<>(reverse);
                if (!literals.get(slot).matches(other.literals.get(i), next, back,work)) continue;
                used[i] = true;
                boolean found = match(other, slot+1, used, next, back, budget,work);
                used[i] = false;
                if (found) return true;
            }
            return false;
        }
        public String assertion() {
            StringBuilder text = new StringBuilder("!");
            for (int variable : variables) text.append("@ctxroundv").append(variable).append(' ');
            text.append('(');
            boolean first = true;
            for (Atom atom : literals) {
                if (!first) text.append(" || "); first = false;
                if (!atom.positive) text.append('~');
                text.append(atom.predicate).append('(');
                for (int i=0; i<atom.arguments.size(); ++i) {
                    if (i != 0) text.append(',');
                    Slot argument = atom.arguments.get(i);
                    if (argument.variable >= 0) text.append("ctxroundv").append(argument.variable);
                    else text.append('?');
                }
                text.append(')');
            }
            return text.append(");").toString();
        }
        public Queue<ITerm> project(Mind target) throws Exception {
            Queue<ITerm> values = new LinkedList<>();
            for (Atom atom : literals) for (Slot slot : atom.arguments) if (slot.variable < 0)
                values.add(target.getTerms().projectSemantic(slot.value.materialize()));
            return values;
        }
        /** Structural substitution only: this creates no assertion or proof. */
        public Clause instantiate(Map<Integer,SemanticTermSnapshot> assignment) {
            if (!assignment.keySet().equals(variables)) throw new IllegalArgumentException("Exact clause variable assignment required");
            List<Atom> result = new ArrayList<>();
            for (Atom atom : literals) {
                List<Slot> slots = new ArrayList<>();
                for (Slot slot : atom.arguments) slots.add(slot.variable < 0 ? slot
                        : new Slot(Objects.requireNonNull(assignment.get(slot.variable)),-1));
                result.add(new Atom(atom.predicate,atom.positive,slots));
            }
            return new Clause(result);
        }
        /** Structural audit obligation only: no assertion, inference or proof is created. */
        Clause remainder(Set<Integer> removed,Map<Integer,SemanticTermSnapshot> assignment) {
            if (removed.isEmpty() || removed.size() >= literals.size() || !variables.containsAll(assignment.keySet()))
                throw new IllegalArgumentException("Proper partial reduction required");
            for (Integer index : removed) if (index == null || index < 0 || index >= literals.size())
                throw new IllegalArgumentException("Reduction literal outside clause");
            List<Atom> result = new ArrayList<>();
            for (int i=0;i<literals.size();++i) if (!removed.contains(i)) {
                Atom atom = literals.get(i); List<Slot> slots = new ArrayList<>();
                for (Slot slot : atom.arguments) slots.add(slot.variable >= 0 && assignment.containsKey(slot.variable)
                        ? new Slot(Objects.requireNonNull(assignment.get(slot.variable)),-1) : slot);
                result.add(new Atom(atom.predicate,atom.positive,slots));
            }
            return new Clause(result);
        }
        private static List<Atom> apart(Clause clause,Map<Integer,Integer> variables,Runnable work) {
            List<Atom> result = new ArrayList<>();
            for (Atom atom : clause.literals) {
                List<Slot> slots = new ArrayList<>();
                for (Slot slot : atom.arguments) {
                    work.run(); slots.add(slot.variable < 0 ? slot : new Slot(null,variables.get(slot.variable)));
                }
                result.add(new Atom(atom.predicate,atom.positive,slots));
            }
            return result;
        }
        private static Slot dereference(Slot slot,Map<Integer,Slot> bindings,Runnable work) {
            int steps = 0;
            while (slot.variable >= 0 && bindings.containsKey(slot.variable)) {
                work.run(); if (++steps > bindings.size()) throw new IllegalStateException("Cyclic flat substitution");
                slot = bindings.get(slot.variable);
            }
            return slot;
        }
        static final class UnificationFailure extends IllegalStateException {
            private static final long serialVersionUID = 1L;
            UnificationFailure() { this("Composition pivots do not unify"); }
            UnificationFailure(String reason) { super(reason); }
        }
        /** Structural MGU resolvent only; supplies no source, proof, observation or publication authority. */
        Clause resolve(Clause other,int leftPivot,int rightPivot,Runnable work) {
            return resolution(other,leftPivot,rightPivot,work,false);
        }
        /** Null is the empty resolvent, only after successful unit/unit unification. */
        Clause resolveWithUnits(Clause other,int leftPivot,int rightPivot,Runnable work) {
            return resolution(other,leftPivot,rightPivot,work,true);
        }
        private Clause resolution(Clause other,int leftPivot,int rightPivot,Runnable work,boolean units) {
            if (other == null || literals.size() < (units ? 1 : 2) || other.literals.size() < (units ? 1 : 2)
                    || leftPivot < 0 || leftPivot >= literals.size() || rightPivot < 0 || rightPivot >= other.literals.size())
                throw new IllegalArgumentException("Two whole compound clauses and exact pivot indices required");
            Map<Integer,Integer> leftNames = new HashMap<>(),rightNames = new HashMap<>(); int next = 0;
            for (int variable : variables) { work.run(); leftNames.put(variable,next++); }
            for (int variable : other.variables) { work.run(); rightNames.put(variable,next++); }
            List<Atom> left = apart(this,leftNames,work),right = apart(other,rightNames,work);
            Atom a = left.get(leftPivot),b = right.get(rightPivot);
            if (a.positive == b.positive || !a.predicate.equals(b.predicate) || a.arguments.size() != b.arguments.size())
                throw new IllegalStateException("Composition pivots are not opposite-compatible");
            Map<Integer,Slot> bindings = new HashMap<>();
            for (int i=0;i<a.arguments.size();++i) {
                work.run(); Slot x = dereference(a.arguments.get(i),bindings,work),y = dereference(b.arguments.get(i),bindings,work);
                if (x.variable >= 0) {
                    if (y.variable != x.variable) bindings.put(x.variable,y);
                } else if (y.variable >= 0) bindings.put(y.variable,x);
                else if (!x.value.semanticallyEquals(y.value)) throw new UnificationFailure();
            }
            List<Atom> remaining = new ArrayList<>(); Map<Integer,Integer> canonical = new HashMap<>();
            for (int side=0;side<2;++side) {
                List<Atom> parent = side == 0 ? left : right; int pivot = side == 0 ? leftPivot : rightPivot;
                for (int i=0;i<parent.size();++i) if (i != pivot) {
                    work.run(); Atom atom = parent.get(i); List<Slot> slots = new ArrayList<>();
                    for (Slot original : atom.arguments) {
                        work.run(); Slot slot = dereference(original,bindings,work);
                        if (slot.variable >= 0) {
                            Integer name = canonical.get(slot.variable);
                            if (name == null) { name = canonical.size(); canonical.put(slot.variable,name); }
                            slot = new Slot(null,name);
                        }
                        slots.add(slot);
                    }
                    remaining.add(new Atom(atom.predicate,atom.positive,slots));
                }
            }
            return remaining.isEmpty() ? null : new Clause(remaining);
        }
        /** Structural same-parent MGU factor only; never creates knowledge or Source authority. */
        Clause factor(int first,int second,Runnable work) {
            if(literals.size()<2 || first<0 || second<0 || first>=literals.size() || second>=literals.size() || first==second)
                throw new IllegalArgumentException("Two distinct literal positions in a whole compound required");
            Atom a=literals.get(first),b=literals.get(second);
            if(a.positive!=b.positive || !a.predicate.equals(b.predicate) || a.arguments.size()!=b.arguments.size())
                throw new IllegalStateException("Factoring requires same-sign compatible literals");
            Map<Integer,Slot> bindings=new HashMap<>();
            for(int i=0;i<a.arguments.size();i++) {
                work.run(); Slot x=dereference(a.arguments.get(i),bindings,work),y=dereference(b.arguments.get(i),bindings,work);
                if(x.variable>=0) { if(y.variable!=x.variable) bindings.put(x.variable,y); }
                else if(y.variable>=0) bindings.put(y.variable,x);
                else if(!x.value.semanticallyEquals(y.value)) throw new UnificationFailure("Factor literals do not unify in their shared variable scope");
            }
            List<Atom> result=new ArrayList<>(); Map<Integer,Integer> canonical=new HashMap<>();
            for(int i=0;i<literals.size();i++) if(i!=second) {
                work.run(); Atom atom=literals.get(i); List<Slot> slots=new ArrayList<>();
                for(Slot original:atom.arguments) {
                    work.run(); Slot slot=dereference(original,bindings,work);
                    if(slot.variable>=0) {
                        Integer name=canonical.get(slot.variable);
                        if(name==null) { name=canonical.size(); canonical.put(slot.variable,name); }
                        slot=new Slot(null,name);
                    }
                    slots.add(slot);
                }
                result.add(new Atom(atom.predicate,atom.positive,slots));
            }
            return new Clause(result);
        }
        /** Eigenparameters absent from all primary knowledge are universally generalizable.
         * Only direct slots are generalized; structured parameter values are unsupported. */
        public Clause generalize(List<SemanticTermSnapshot> parameters) {
            List<Atom> result = new ArrayList<>();
            int offset = variables.isEmpty() ? 0 : Collections.max(variables) + 1;
            for (Atom atom : literals) {
                List<Slot> slots = new ArrayList<>();
                for (Slot slot : atom.arguments) {
                    Slot replacement = slot;
                    if (slot.variable < 0) for (int i=0; i<parameters.size(); ++i)
                        if (slot.value.semanticallyEquals(parameters.get(i))) {
                            replacement = new Slot(null, offset+i); break;
                        } else if (slot.value.containsSemanticValue(parameters.get(i)))
                            throw new IllegalStateException("Structured eigenparameter; qualification incomplete");
                    slots.add(replacement);
                }
                result.add(new Atom(atom.predicate,atom.positive,slots));
            }
            return new Clause(result);
        }
    }
    /** Each entry is one whole alternative proof, never an alias per premise. */
    public static final class Support {
        public final Set<Source> sources;
        public final int depth;
        public Support(Set<Source> sources, int depth) {
            if (sources.isEmpty() || depth < 0) throw new IllegalArgumentException("Proof required");
            this.sources = Collections.unmodifiableSet(new LinkedHashSet<>(sources)); this.depth = depth;
        }
        @Override public boolean equals(Object other) {
            return other instanceof Support && depth == ((Support) other).depth
                    && sources.equals(((Support) other).sources);
        }
        @Override public int hashCode() { return Objects.hash(sources, depth); }
    }
    public static final class Residual {
        public final Clause conclusion;
        public final List<Fact> premises;
        public final List<Support> producerSupports;
        public final int steps;
        Residual(Clause conclusion, List<Fact> premises, List<Support> supports) {
            this(conclusion, premises, supports, 1);
        }
        Residual(Clause conclusion, List<Fact> premises, List<Support> supports, int steps) {
            this.steps = steps;
            this.conclusion = conclusion; this.premises = Collections.unmodifiableList(new ArrayList<>(premises));
            producerSupports = Collections.unmodifiableList(new ArrayList<>(supports));
        }
    }

    /** Native ground branch interaction only. Neither pivot is a proved unit and no resolvent is asserted. */
    public static final class CompositionCandidate {
        public final Clause owner,partner;
        public final Fact pivot;
        public final List<Support> ownerSupports,partnerSupports;
        private CompositionCandidate(Clause owner,Clause partner,Fact pivot,List<Support> a,List<Support> b) {
            this.owner = owner; this.partner = partner; this.pivot = pivot;
            ownerSupports = Collections.unmodifiableList(new ArrayList<>(a));
            partnerSupports = Collections.unmodifiableList(new ArrayList<>(b));
        }
    }

    /** Detached native schema encounter. Structural metadata only, never a resolvent or proof. */
    public static final class SchemaInteraction {
        public final long ownerRule,partnerRule;
        public final Clause owner,partner;
        public final int ownerPivot,partnerPivot;
        public final List<Support> ownerSupports,partnerSupports;
        private SchemaInteraction(long a,long b,SchemaEndpoint left,SchemaEndpoint right,List<Support> x,List<Support> y) {
            ownerRule=a;partnerRule=b;owner=left.clause;partner=right.clause;ownerPivot=left.pivot;partnerPivot=right.pivot;
            ownerSupports=Collections.unmodifiableList(new ArrayList<>(x));partnerSupports=Collections.unmodifiableList(new ArrayList<>(y));
        }
    }
    private static final class SchemaEndpoint {
        final Clause clause;final int pivot;
        SchemaEndpoint(Clause clause,int pivot){this.clause=clause;this.pivot=pivot;}
    }
    private static List<SchemaEndpoint> schemaEndpoints(Mind mind,Domain endpoint)throws Exception {
        Rule rule=(Rule)endpoint.getRule();List<SchemaEndpoint> result=new ArrayList<>();
        if(rule==null||rule.isQuery()||rule.getTree().size()>8)return result;
        for(List<Domain> branch:rule.getTree()) {
            if(branch.isEmpty()||branch.size()>8)return Collections.emptyList();
            boolean present=false;for(Domain domain:branch)if(domain.getId()==endpoint.getId())present=true;
            if(!present)continue;
            Map<Long,Integer> variables=new HashMap<>();List<Atom> atoms=new ArrayList<>();Atom pivot=null;
            for(Domain domain:branch) {
                if(domain.getRange()<0||domain.getRange()>8)return Collections.emptyList();
                Atom atom=Atom.of(domain,mind,true,variables,true);if(atom==null)return Collections.emptyList();
                atoms.add(atom);if(domain.getId()==endpoint.getId())pivot=atom;
            }
            Clause clause=new Clause(atoms);int selected=-1;
            for(int i=0;i<clause.literals.size();++i)if(clause.literals.get(i).identical(pivot))selected=i;
            if(selected<0)return Collections.emptyList();result.add(new SchemaEndpoint(clause,selected));
        }
        return result;
    }

    public static final class Input {
        public final Source source;
        public final long nativeRule;
        public final String origin;
        public final Fact fact;
        public final Clause clause;
        public final List<Clause> clauses;
        /** Structural coverage metadata; never inserted into the proved-clause pool. */
        public final List<Clause> shapes;
        public final int branches;
        public final boolean quantified;
        public final int variableCount;
        public final boolean duplicate;
        final ContextUniversalInputResiduals.Residual typedClause;
        private Input(Source source, Rule rule, Mind mind, boolean duplicate,Map<ContextWitnessUnaryChainVerifier.Root,ContextWitnessResultTransport.Origin> carried,Runnable typedWork) throws Exception {
            this.source = source; nativeRule = rule.getId(); origin = rule.getOrigin();
            fact = rule.isStored() && !rule.isQuery() ? Fact.of(rule.getDomain(), mind, false) : null;
            List<Clause> captured = new ArrayList<>();
            List<Clause> shapes = new ArrayList<>();
            branches = rule.getTree().size();
            boolean quantified = false;
            Set<Long> declaredVariables = new HashSet<>();
            for (List<Domain> branch : rule.getTree()) {
                for (Domain domain : branch) for (org.kanger.units.TVariable variable : domain.getArguments().getTVariables(mind)) {
                    quantified = true; declaredVariables.add(variable.getId());
                }
                Clause clause = Clause.of(branch, mind, source == null || branch.size() == 1);
                if (clause != null) captured.add(clause);
                Clause shape = Clause.shapeOf(branch,mind);
                if (shape != null) shapes.add(shape);
            }
            this.shapes = Collections.unmodifiableList(shapes);
            this.quantified = quantified;
            variableCount = declaredVariables.size();
            clauses = Collections.unmodifiableList(captured);
            clause = rule.getTree().size() == 1 && captured.size() == 1 ? captured.get(0) : null;
            this.duplicate = duplicate;
            typedClause=carried==null?null:ContextUniversalInputResiduals.nativeClause(rule,mind,carried,typedWork);
        }
    }

    /** One native application with the whole ordinary donor group at its live binding. */
    public static final class Application {
        public final Fact conclusion;
        public final List<Fact> premises;
        public final List<Source> producers;
        public final List<Support> producerSupports;
        public final long nativeRule;
        public final String origin;
        public final int steps;
        private Application(Fact conclusion, List<Fact> premises, List<Support> supports, Rule rule, int steps) throws Exception {
            this.steps = steps;
            this.conclusion = conclusion;
            this.premises = Collections.unmodifiableList(new ArrayList<>(premises));
            producerSupports = Collections.unmodifiableList(new ArrayList<>(supports));
            Set<Source> producers = new LinkedHashSet<>();
            for (Support support : supports) producers.addAll(support.sources);
            this.producers = Collections.unmodifiableList(new ArrayList<>(producers));
            nativeRule = rule.getId(); origin = rule.getOrigin();
        }
    }

    /** Detached measurement, not a logical proof or a completeness certificate. */
    public static final class RotationAudit {
        public final long nativeRule;
        public final int branch, rank, expected, admitted, visited;
        private RotationAudit(RotationPlan plan) {
            nativeRule = plan.rule; branch = plan.branch; rank = plan.variables.size();
            expected = plan.expected; admitted = plan.admitted.size(); visited = plan.visited.size();
        }
    }
    private static final class RotationPlan {
        final long rule;
        final int branch, expected;
        final List<Long> variables;
        final Set<List<Integer>> visited = new HashSet<>();
        final Set<List<Integer>> admitted = new HashSet<>();
        RotationPlan(long rule,int branch,List<Long> variables,int expected) {
            this.rule = rule; this.branch = branch; this.variables = variables; this.expected = expected;
        }
    }
    public static final class Snapshot {
        public final List<Input> inputs;
        public final List<Application> applications;
        public final List<Residual> residuals;
        public final List<CompositionCandidate> compositionCandidates;
        public final boolean schemaInteractionsObserved;
        public final boolean schemaInteractionsMissed;
        public final List<SchemaInteraction> schemaInteractions;
        public final List<ContextWitnessProjection> witnessProjections;
        public final List<ContextWitnessProjection.Materialization> witnessMaterializations;
        public final List<String> gaps;
        public final List<SemanticTermSnapshot> primaryValues;
        public final int eventCount;
        public final boolean rotationsAudited;
        public final List<RotationAudit> rotations;
        public boolean allRotationsVisited() {
            if (!rotationsAudited) return false;
            for (RotationAudit audit : rotations) if (audit.visited != audit.expected) return false;
            return true;
        }
        public boolean allRotationsAdmitted() {
            if (!rotationsAudited) return false;
            for (RotationAudit audit : rotations) if (audit.admitted != audit.expected) return false;
            return true;
        }
        private Snapshot(ContextProductionCapture capture) {
            eventCount = capture.eventCount();
            rotationsAudited = capture.rotationBasis != null;
            List<RotationAudit> rotations = new ArrayList<>();
            for (RotationPlan plan : capture.rotationPlans) rotations.add(new RotationAudit(plan));
            this.rotations = Collections.unmodifiableList(rotations);
            inputs = Collections.unmodifiableList(new ArrayList<>(capture.inputs));
            applications = Collections.unmodifiableList(new ArrayList<>(capture.applications));
            residuals = Collections.unmodifiableList(new ArrayList<>(capture.residuals));
            compositionCandidates = Collections.unmodifiableList(new ArrayList<>(capture.compositionCandidates));
            schemaInteractionsObserved=capture.observeSchemas;
            schemaInteractionsMissed=capture.schemaInteractionsMissed;
            schemaInteractions=Collections.unmodifiableList(new ArrayList<>(capture.schemaInteractions));
            witnessProjections = Collections.unmodifiableList(new ArrayList<>(capture.witnessProjections));
            witnessMaterializations = Collections.unmodifiableList(new ArrayList<>(capture.witnessMaterializations));
            primaryValues = Collections.unmodifiableList(new ArrayList<>(capture.primaryValues));
            Set<String> gaps = new LinkedHashSet<>(capture.gaps);
            for (Materialization stored : capture.stored) {
                boolean covered = false;
                for (Application application : capture.applications)
                    if (application.nativeRule == stored.producer && application.conclusion.equivalent(stored.fact)) {
                        covered = true; break;
                    }
                if(!covered) covered=ContextWitnessProjection.coversGround(capture.witnessProjections,capture.witnessMaterializations,stored.producer,stored.fact);
                if (!covered) gaps.add("unobserved-materialization:" + stored.producer);
            }
            this.gaps = Collections.unmodifiableList(new ArrayList<>(gaps));
        }
    }
    private static final class Materialization {
        final long producer;
        final Fact fact;
        Materialization(long producer, Fact fact) { this.producer = producer; this.fact = fact; }
    }

    private final ContextProductionCapture previous;
    private final Thread owner = Thread.currentThread();
    private final Mind boundary;
    private final int maximumEvents;
    private final List<Input> inputs = new ArrayList<>();
    private final List<Application> applications = new ArrayList<>();
    private final List<Residual> residuals = new ArrayList<>();
    private final List<Materialization> stored = new ArrayList<>();
    private final List<SemanticTermSnapshot> primaryValues = new ArrayList<>();
    private final Set<String> gaps = new LinkedHashSet<>();
    private List<SemanticTermSnapshot> rotationBasis;
    private final List<RotationPlan> rotationPlans = new ArrayList<>();
    private int rotationVisits;
    private long rotationComparisons;
    private boolean residualSubsets;
    private boolean observeCompositions;
    private boolean observeSchemas;
    private boolean schemaInteractionsMissed;
    private final List<SchemaInteraction> schemaInteractions=new ArrayList<>();
    private final List<CompositionBranch> compositionBranches = new ArrayList<>();
    private static final class CompositionBranch {
        final Mind target;
        final Clause clause;
        final List<Support> supports;
        CompositionBranch(Mind target,Clause clause,List<Support> supports) { this.target = target; this.clause = clause; this.supports = supports; }
    }
    private final List<CompositionCandidate> compositionCandidates = new ArrayList<>();
    private boolean observeWitnesses;
    private final List<ContextWitnessProjection> witnessProjections = new ArrayList<>();
    private final List<ContextWitnessProjection.Materialization> witnessMaterializations = new ArrayList<>();
    private final Map<Mind, Map<Long, List<Support>>> labels = new IdentityHashMap<>();
    private Mind inputTarget;
    private Source inputSource;
    private List<Support> inputSupports;
    private Clause inputClause;
    private boolean closed;

    private ContextProductionCapture(Mind boundary, int maximumEvents) {
        if (boundary == null || maximumEvents < 1) throw new IllegalArgumentException("Bounded replay required");
        this.boundary = boundary; this.maximumEvents = maximumEvents;
        previous = ACTIVE.get(); ACTIVE.set(this);
    }
    public static ContextProductionCapture begin(Mind boundary, int maximumEvents) {
        return new ContextProductionCapture(boundary, maximumEvents);
    }
    /** Opt-in match-time metadata; never discharges ordinary capture gaps. */
    public void observeWitnessProjections() { check(); observeWitnesses = true; }
    /** Opt-in observation of partial reductions at actual native database visits. */
    public void observeResidualSubsets() {
        check(); residualSubsets = true;
    }
    /** Opt-in ground branch metadata. Absence does not certify composition coverage. */
    public void observeCompositionCandidates() { check(); observeCompositions = true; }
    /** Opt-in universal encounter metadata; never clears the existing schema gap. */
    public void observeSchemaInteractions(){check();observeSchemas=true;}
    public void verifyParametersFresh(List<SemanticTermSnapshot> parameters) {
        check();
        for (SemanticTermSnapshot value : primaryValues) for (SemanticTermSnapshot parameter : parameters)
            if (value.containsSemanticValue(parameter))
                throw new IllegalStateException("Eigenparameter occurs in primary knowledge; qualification incomplete");
    }
    private void check() {
        if (closed || Thread.currentThread() != owner || ACTIVE.get() != this)
            throw new IllegalStateException("Active owning production journal required");
    }
    private boolean visible(Mind mind) {
        for (Mind level = mind; level != null; level = (Mind) level.getNext())
            if (level == boundary) return true;
        return false;
    }
    private int eventCount() {
        return schemaInteractions.size() + compositionBranches.size() + compositionCandidates.size() + inputs.size() + applications.size() + residuals.size() + witnessProjections.size() + witnessMaterializations.size() + stored.size() + rotationPlans.size() + rotationVisits;
    }
    private void take() {
        if (eventCount() >= maximumEvents) {
            gaps.add("observation-budget-exhausted");
            throw new IllegalStateException("Context production observation limit exceeded; qualification incomplete");
        }
    }
    private void rotationComparison() {
        if (++rotationComparisons > 64L * maximumEvents)
            throw new IllegalStateException("Rotation audit comparison limit; qualification incomplete");
    }
    /** Register an exact finite vocabulary, without installing predicate assertions. */
    public void auditRotations(Mind target,List<SemanticTermSnapshot> basis) throws Exception {
        check();
        if (!visible(target) || rotationBasis != null || basis.isEmpty())
            throw new IllegalArgumentException("One nonempty rotation audit in this boundary required");
        for (int i=0;i<basis.size();++i) {
            Objects.requireNonNull(basis.get(i));
            for (int j=0;j<i;++j) {
                rotationComparison();
                if (basis.get(i).semanticallyEquals(basis.get(j))) throw new IllegalArgumentException("Distinct representatives required");
            }
        }
        List<RotationPlan> plans = new ArrayList<>(); long planned = eventCount();
        for (IRule entry : target.getRules()) if (!entry.isDeleted(target)) {
            Rule rule = (Rule)entry; SortedSet<TVariable> variables = new TreeSet<>();
            for (List<Domain> branch : rule.getTree()) for (Domain domain : branch)
                variables.addAll(domain.getArguments().getTVariables(target));
            if (variables.isEmpty()) continue;
            if (variables.size() > 3) throw new IllegalStateException("Rotation audit rank limit; qualification incomplete");
            List<Long> ids = new ArrayList<>(); for (TVariable variable : variables) ids.add(variable.getId());
            long expected = 1;
            for (int i=0;i<variables.size();++i) {
                expected *= basis.size();
                if (expected > maximumEvents) throw new IllegalStateException("Rotation audit plan limit; qualification incomplete");
            }
            for (int branch=0;branch<rule.getTree().size();++branch) {
                planned += 2 * expected + 1;
                if (planned > maximumEvents) throw new IllegalStateException("Rotation audit plan limit; qualification incomplete");
                plans.add(new RotationPlan(rule.getId(),branch,Collections.unmodifiableList(ids),(int)expected));
            }
        }
        rotationBasis = Collections.unmodifiableList(new ArrayList<>(basis)); rotationPlans.addAll(plans);
    }
    /** Observe the binding reaching database evaluation after native filtering/matching. */
    static void rotation(Mind mind,IRule rule,int branch,SortedSet<TVariable> variables) throws Exception {
        rotation(mind,rule,branch,variables,true);
    }
    /** Observe terminal admission before predicate matching can change current bindings. */
    static void rotationEntered(Mind mind,IRule rule,int branch,SortedSet<TVariable> variables) throws Exception {
        rotation(mind,rule,branch,variables,false);
    }
    private static void rotation(Mind mind,IRule rule,int branch,SortedSet<TVariable> variables,boolean database) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || capture.rotationBasis == null || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check(); if (variables.isEmpty()) return;
        RotationPlan plan = null;
        for (RotationPlan candidate : capture.rotationPlans) {
            capture.rotationComparison();
            if (candidate.rule == rule.getId() && candidate.branch == branch) { plan = candidate; break; }
        }
        if (plan == null) { capture.gaps.add("uncatalogued-rotation:"+rule.getId()+":"+branch); return; }
        List<Integer> tuple = new ArrayList<>(); int slot = 0;
        for (TVariable variable : variables) {
            if (slot >= plan.variables.size() || plan.variables.get(slot++) != variable.getId()) {
                capture.gaps.add("changed-rotation-scope:"+rule.getId()); return;
            }
            if (variable.isEmpty() || variable.getCurrent() == null) return;
            ITerm value = variable.getCurrent().getValue(mind);
            if (!SemanticTermSnapshot.isOrdinaryValue(value)) return;
            SemanticTermSnapshot semantic = SemanticTermSnapshot.capture(value); int index = -1;
            for (int i=0;i<capture.rotationBasis.size();++i) {
                capture.rotationComparison();
                if (semantic.semanticallyEquals(capture.rotationBasis.get(i))) { index = i; break; }
            }
            if (index < 0) return;
            tuple.add(index);
        }
        if (slot != plan.variables.size()) { capture.gaps.add("changed-rotation-scope:"+rule.getId()); return; }
        Set<List<Integer>> observations = database ? plan.visited : plan.admitted;
        if (!observations.contains(tuple)) { capture.take(); observations.add(tuple); ++capture.rotationVisits; }
    }
    public void replay(Mind target, Source source, String statement) throws Exception {
        replayProjected(target,source,statement,new LinkedList<ITerm>());
    }
    void replayProjected(Mind target,Source source,String statement,Queue<ITerm> values) throws Exception {
        check();
        if (!visible(target) || source == null || statement == null || !statement.startsWith("!"))
            throw new IllegalArgumentException("Sourced primary assertion in this boundary required");
        org.kanger.compiler.Token token = org.kanger.enums.Tools.extractLine(statement, null);
        if (token == null || org.kanger.enums.Tools.extractLine(statement, token) != null)
            throw new IllegalArgumentException("Exactly one complete source assertion required");
        Mind previousTarget = inputTarget;
        Source previousSource = inputSource;
        inputTarget = target; inputSource = source;
        int before = inputs.size();
        try {
            Queue<ITerm> queue = new LinkedList<>(values);
            target.compileLine(statement, false, queue);
            if (!queue.isEmpty()) throw new IllegalArgumentException("Unused projected input values");
            if (inputs.size() == before) gaps.add("unbound-input");
        }
        finally { inputTarget = previousTarget; inputSource = previousSource; }
    }
    private Map<ContextWitnessUnaryChainVerifier.Root,ContextWitnessResultTransport.Origin> inputTypedOrigins;
    private ContextUniversalInputResiduals.Residual inputTypedClause;
    private Runnable inputTypedWork;
    Input replayTypedInput(Mind target,ContextUniversalInputResiduals.Residual clause,List<Support> supports,
            Map<ContextWitnessUnaryChainVerifier.Root,ContextWitnessResultTransport.Origin> carried,Runnable work)throws Exception {
        check();if(!visible(target)||supports.isEmpty()||inputTarget!=null)throw new IllegalStateException("Supported nonnested typed replay required");
        inputTarget=target;inputSupports=new ArrayList<>(supports);inputTypedOrigins=carried;inputTypedClause=clause;inputTypedWork=work;
        int before=inputs.size();
        try {
            Queue<ITerm> values=ContextUniversalInputResiduals.project(clause,target,carried,work);
            target.compileLine(ContextUniversalInputResiduals.assertion(clause,work),false,values);
            if(!values.isEmpty()||inputs.size()!=before+1)throw new IllegalStateException("Exactly one complete typed native input required");
            return inputs.get(before);
        }finally{inputTarget=null;inputSupports=null;inputTypedOrigins=null;inputTypedClause=null;inputTypedWork=null;}
    }
    public void replayDerived(Mind target, Clause clause, List<Support> supports) throws Exception {
        check();
        if (!visible(target) || supports.isEmpty()) throw new IllegalArgumentException("Supported derived clause required");
        if (inputTarget != null) throw new IllegalStateException("Nested replay");
        inputTarget = target; inputSupports = new ArrayList<>(supports); inputClause = Objects.requireNonNull(clause);
        int before = inputs.size();
        try {
            target.compileLine(clause.assertion(), false, clause.project(target));
            if (inputs.size() == before) gaps.add("unbound-derived-input");
        } finally { inputTarget = null; inputSupports = null; inputClause = null; }
    }
    /** Exact detached input receipt without repeatedly copying the entire growing journal. */
    Input replayDerivedInput(Mind target,Clause clause,List<Support> supports)throws Exception {
        check();int before=inputs.size();replayDerived(target,clause,supports);
        if(inputs.size()!=before+1)throw new IllegalStateException("Exactly one derived native input required");
        return inputs.get(before);
    }
    static void compiled(Mind mind, Rule rule, boolean duplicate) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || capture.inputTarget != mind || (capture.inputSource == null && capture.inputSupports == null) || rule.isQuery()) return;
        capture.check(); capture.take();
        Map<Long, List<Support>> local = capture.labels.computeIfAbsent(mind, ignored -> new HashMap<>());
        List<Support> sources = local.computeIfAbsent(rule.getId(), ignored -> new ArrayList<>());
        List<Support> incoming = capture.inputSource != null
                ? Collections.singletonList(new Support(Collections.singleton(capture.inputSource), 0)) : capture.inputSupports;
        for (Support support : incoming) if (!sources.contains(support)) sources.add(support);
        Input input = new Input(capture.inputSource, rule, mind, duplicate,capture.inputTypedOrigins,capture.inputTypedWork);
        capture.inputs.add(input);
        if(capture.inputTypedClause!=null&&(input.typedClause==null||!capture.inputTypedClause.equivalent(input.typedClause,capture.inputTypedWork)))
            capture.gaps.add("typed-derived-clause-transport-mismatch:"+rule.getId());
        if (capture.inputClause != null && !capture.inputClause.equivalent(input.clause))
            capture.gaps.add("derived-clause-transport-mismatch:" + rule.getId());
        for (List<Domain> branch : rule.getTree()) if (branch.size() == 1
                && Clause.of(branch, mind, true) == null)
            capture.gaps.add("nonordinary-primary-fact:" + rule.getId());
        for (List<Domain> branch : rule.getTree()) for (Domain literal : branch) {
            if (literal.isSystem(mind) || literal.isCalculated(mind))
                capture.gaps.add("calculated-input:" + rule.getId());
            if ("rule(1)".equals(literal.getPredicate(mind).toString(mind)))
                capture.gaps.add("local-rule-id-input:" + rule.getId());
            for (IArgument argument : literal.getArguments()) {
                if (argument.getType() == ArgumentType.FUNCTION) {
                    capture.gaps.add("functional-input:" + rule.getId());
                } else if (!argument.isEmpty(mind)) {
                    ITerm value = argument.getValue(mind);
                    if (value != null && value.isCVariable()) capture.gaps.add("cvariable-input:" + rule.getId());
                    else if (!SemanticTermSnapshot.isOrdinaryValue(value)) capture.gaps.add("nonordinary-input:" + rule.getId());
                    else if (capture.inputSource != null && argument.getType() != ArgumentType.TVARIABLE)
                        capture.primaryValues.add(SemanticTermSnapshot.capture(value));
                }
            }
        }
    }
    private List<Support> sources(Mind mind, long rule) {
        List<Support> result = new ArrayList<>();
        for (Mind level = mind; level != null; level = (Mind) level.getNext()) {
            Map<Long, List<Support>> local = labels.get(level);
            if (local != null && local.containsKey(rule))
                for (Support source : local.get(rule)) if (!result.contains(source)) result.add(source);
            if (level == boundary) break;
        }
        return result;
    }
    static void record(Mind mind, Domain conclusion, List<Domain> branch) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        Rule rule = (Rule) conclusion.getRule();
        if (rule == null || rule.isQuery()) return;
        boolean instance = branch.size() == 1;
        if (instance && (!rule.isSubstitutable() || rule.isGenerated())) return;
        if (capture.observeWitnesses) {
            ContextWitnessProjection projection = ContextWitnessProjection.observe(mind,conclusion,branch,capture.sources(mind,rule.getId()));
            if (projection != null) { capture.take(); capture.witnessProjections.add(projection); }
        }
        Fact result = Fact.of(conclusion, mind, false);
        if (result == null) {
            if (!instance) capture.gaps.add("nonordinary-conclusion:" + rule.getId());
            return;
        }
        List<Fact> premises = new ArrayList<>();
        for (Domain literal : branch) {
            if (literal == conclusion) continue;
            if (literal.isSystem(mind) || literal.isCalculated(mind)) {
                capture.gaps.add("calculated-premise:" + rule.getId()); return;
            }
            if (!literal.isExcluded(mind)) { capture.gaps.add("unclosed-premise:" + rule.getId()); return; }
            Fact premise = Fact.of(literal, mind, true);
            if (premise == null) { capture.gaps.add("nonordinary-premise:" + rule.getId()); return; }
            premises.add(premise);
        }
        List<Support> producers = capture.sources(mind, rule.getId());
        if (producers.isEmpty()) capture.gaps.add("unlabelled-production:" + rule.getId());
        capture.take();
        capture.applications.add(new Application(result, premises, producers, rule, instance ? 0 : 1));
    }
    /** Observe unsupported schema interaction without treating a waiter assumption as a fact. */
    static void waiterComposition(Mind mind, Domain waiter, Domain literal) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        Rule rule = (Rule) literal.getRule();
        if (rule == null || rule.isQuery() || waiter.getPredicateId() != literal.getPredicateId()
                || waiter.isAntc() == literal.isAntc()) return;
        if (!waiter.getArguments().getTVariables(mind).isEmpty()
                && !literal.getArguments().getTVariables(mind).isEmpty()) {
            capture.gaps.add("unbound-waiter-composition:" + rule.getId());
            if(!capture.observeSchemas)capture.schemaInteractionsMissed=true;
            if(capture.observeSchemas) {
                try {
                    List<SchemaEndpoint> left=schemaEndpoints(mind,waiter),right=schemaEndpoints(mind,literal);
                    if(left.isEmpty()||right.isEmpty()) {
                        capture.schemaInteractionsMissed=true;capture.gaps.add("unobserved-schema-interaction:"+rule.getId());
                    }
                    for(SchemaEndpoint a:left)for(SchemaEndpoint b:right) {
                        capture.take();capture.schemaInteractions.add(new SchemaInteraction(waiter.getRuleId(),literal.getRuleId(),a,b,
                            capture.sources(mind,waiter.getRuleId()),capture.sources(mind,literal.getRuleId())));
                    }
                }catch(Exception failure){capture.schemaInteractionsMissed=true;throw failure;}
            }
        }
    }
    /** Compare whole ground branches actually visited by native traversal. Records obligations, never resolvents. */
    static void compositionBranch(Mind mind,List<Domain> branch) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.observeCompositions || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        if (branch.isEmpty()) return;
        Rule owner = (Rule)branch.get(0).getRule();
        if (owner == null || owner.isQuery()) return;
        Clause clause = Clause.shapeOf(branch,mind);
        if (clause == null || !clause.variables.isEmpty() || clause.literals.size() < 2) return;
        List<Support> supports = capture.sources(mind,owner.getId());
        if (supports.isEmpty()) { capture.gaps.add("unlabelled-composition-candidate"); return; }
        for (CompositionBranch old : capture.compositionBranches)
            if (old.target == mind && old.clause.equivalent(clause) && old.supports.equals(supports)) return;
        for (CompositionBranch old : capture.compositionBranches) if (old.target == mind)
            for (Atom left : clause.literals) for (Atom right : old.clause.literals) {
                Fact pivot = left.fact();
                if (!pivot.opposite().equivalent(right.fact())) continue;
                capture.take(); capture.compositionCandidates.add(new CompositionCandidate(clause,old.clause,pivot,supports,old.supports));
            }
        capture.take(); capture.compositionBranches.add(new CompositionBranch(mind,clause,new ArrayList<>(supports)));
    }
    static void incompleteResidual(Mind mind, List<Domain> branch) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        for (Domain literal : branch) if (literal.isExcluded(mind)) {
            compoundResidual(mind, branch); return;
        }
    }
    static void compoundResidual(Mind mind, List<Domain> branch) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        if (branch.isEmpty()) return;
        Rule rule = (Rule) branch.get(0).getRule();
        if (rule.isQuery()) return;
        List<Domain> remaining = new ArrayList<>(); List<Fact> premises = new ArrayList<>();
        for (Domain literal : branch) {
            if (!literal.isExcluded(mind)) { remaining.add(literal); continue; }
            Fact fact = Fact.of(literal, mind, true);
            if (fact == null) { capture.gaps.add("compound-residual:" + rule.getId()); return; }
            premises.add(fact);
        }
        if (remaining.isEmpty()) return;
        Clause conclusion = Clause.of(remaining, mind, true);
        // C-variable witnesses cannot be replaced by universal slots.
        if (conclusion == null) {
            capture.gaps.add("compound-residual:" + rule.getId()); return;
        }
        List<Support> supports = capture.sources(mind, rule.getId());
        if (supports.isEmpty()) capture.gaps.add("unlabelled-residual:" + rule.getId());
        capture.take(); capture.residuals.add(new Residual(conclusion, premises, supports));
    }
    /** Record only subsets of exclusions already established by native matching.
     * Remaining literals keep their current bindings; no branch metadata is used
     * as an asserted premise and no native rule or binding is installed. */
    static void residualSubsets(Mind mind,List<Domain> branch) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.residualSubsets || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        if (branch.isEmpty()) return;
        Rule rule = (Rule)branch.get(0).getRule();
        if (rule.isQuery()) return;
        if (branch.size() > 8) { capture.gaps.add("residual-subset-scope:"+rule.getId()); return; }
        int excluded = 0;
        for (int i=0;i<branch.size();++i) {
            Domain literal = branch.get(i);
            if (literal.isSystem(mind) || literal.isCalculated(mind)) return;
            if (literal.isExcluded(mind)) excluded |= 1 << i;
        }
        if (excluded == 0) return;
        List<Support> producers = capture.sources(mind,rule.getId());
        if (producers.isEmpty()) { capture.gaps.add("unlabelled-residual:"+rule.getId()); return; }
        for (int subset=excluded;subset!=0;subset=(subset-1)&excluded) {
            if (subset == (1 << branch.size())-1) continue;
            List<Domain> remaining = new ArrayList<>(); List<Fact> premises = new ArrayList<>();
            for (int i=0;i<branch.size();++i) {
                if ((subset & (1 << i)) == 0) remaining.add(branch.get(i));
                else {
                    Fact premise = Fact.of(branch.get(i),mind,true);
                    if (premise == null) { capture.gaps.add("residual-subset-premise:"+rule.getId()); return; }
                    premises.add(premise);
                }
            }
            Clause conclusion = Clause.of(remaining,mind,true);
            if (conclusion == null) { capture.gaps.add("residual-subset-conclusion:"+rule.getId()); return; }
            capture.take(); capture.residuals.add(new Residual(conclusion,premises,producers));
        }
    }
    static void stored(Mind mind, Domain producer, IRule result) throws Exception {
        ContextProductionCapture capture = ACTIVE.get();
        if (capture == null || !capture.visible(mind)
                || (mind.getQueryPass() != QueryPass.CHECK && mind.getQueryPass() != QueryPass.ACCEPT)) return;
        capture.check();
        if (capture.observeWitnesses) {
            ContextWitnessProjection.Materialization materialization = ContextWitnessProjection.materialized(
                    mind,producer,(Rule)result,capture.sources(mind,producer.getRuleId()),capture.witnessProjections);
            if (materialization != null) { capture.take(); capture.witnessMaterializations.add(materialization); }
        }
        capture.take();
        Fact fact = Fact.of(((Rule) result).getDomain(), mind, false);
        if (fact == null) capture.gaps.add("nonordinary-materialization:" + producer.getRuleId());
        else capture.stored.add(new Materialization(producer.getRuleId(), fact));
    }
    /** Detached applications observed during a single query on this journal's owning Mind. */
    static final class OperationApplications {
        final Boolean result;
        final List<Application> applications;

        private OperationApplications(Boolean result, List<Application> applications) {
            this.result = result;
            this.applications = Collections.unmodifiableList(new ArrayList<>(applications));
        }
    }

    OperationApplications observeApplications(Mind expectedBoundary, String statement) throws Exception {
        check();
        if (boundary != expectedBoundary || boundary.getUser().getCurrentMind() != boundary)
            throw new IllegalStateException("Current owning production boundary required");
        int start = applications.size();
        Boolean result = boundary.query(statement, null, false);
        check();
        if (boundary.getUser().getCurrentMind() != boundary)
            throw new IllegalStateException("Production operation changed its owning boundary");
        return new OperationApplications(result, applications.subList(start, applications.size()));
    }

    public Snapshot snapshot() { check(); return new Snapshot(this); }
    /** Local instance authentication must not confuse equal native IDs in fresh replays. */
    Snapshot snapshot(Mind expectedBoundary) {
        check();
        if (boundary != expectedBoundary) throw new IllegalStateException("Different native capture boundary");
        return new Snapshot(this);
    }
    @Override public void close() {
        if (closed) return;
        check(); closed = true; inputTarget = null; inputSource = null; inputSupports = null; inputClause = null; inputTypedOrigins=null; inputTypedClause=null; inputTypedWork=null; labels.clear();
        if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
    }
}
