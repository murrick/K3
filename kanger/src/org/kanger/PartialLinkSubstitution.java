package org.kanger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.kanger.enums.ArgumentType;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Domain;
import org.kanger.units.Rule;
import org.kanger.units.TVariable;
import org.kanger.units.Term;

/** Equations carried by one native literal match, independent of stored Domain stamps. */
final class PartialLinkSubstitution {
    static final class Variable {
        final long id;
        final long occurrence;

        Variable(TVariable variable, long occurrence) {
            this.id = variable.getId();
            this.occurrence = occurrence;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Variable)) return false;
            Variable variable = (Variable) other;
            return id == variable.id && occurrence == variable.occurrence;
        }

        @Override public int hashCode() {
            return Objects.hash(id, occurrence);
        }
    }

    static final class Witness {
        final long declaration;
        final List<Object> inputs;

        Witness(long declaration, List<Object> inputs) {
            this.declaration = declaration;
            this.inputs = inputs;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Witness)) return false;
            Witness witness = (Witness) other;
            return declaration == witness.declaration && inputs.equals(witness.inputs);
        }

        @Override public int hashCode() {
            return Objects.hash(declaration, inputs);
        }
    }

    static final class Match {
        final Rule donor;
        final List<Object> receiverArguments;
        final List<Object> donorArguments;
        final boolean typedDonor;

        Match(Rule donor, List<Object> receiverArguments, List<Object> donorArguments, boolean typedDonor) {
            this.donor = donor;
            this.receiverArguments = receiverArguments;
            this.donorArguments = donorArguments;
            this.typedDonor = typedDonor;
        }

        boolean usesScopedWitness() {
            return typedDonor || carriesDependency();
        }

        boolean carriesDependency() {
            for (Object value : donorArguments)
                if (value instanceof Witness && !((Witness) value).inputs.isEmpty()) return true;
            return false;
        }

        boolean apply(PartialLinkSubstitution substitution) throws Exception {
            for (int i = 0; i < receiverArguments.size(); i++) {
                if (!(donorArguments.get(i) instanceof Witness)
                        && !substitution.bind(receiverArguments.get(i), donorArguments.get(i))) return false;
            }
            for (int i = 0; i < receiverArguments.size(); i++) {
                if (donorArguments.get(i) instanceof Witness
                        && !substitution.bind(receiverArguments.get(i), donorArguments.get(i))) return false;
            }
            return true;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Match)) return false;
            Match match = (Match) other;
            return donor.getId() == match.donor.getId()
                    && receiverArguments.equals(match.receiverArguments)
                    && donorArguments.equals(match.donorArguments);
        }

        @Override public int hashCode() {
            return Objects.hash(donor.getId(), receiverArguments, donorArguments);
        }
    }

    private final Mind mind;
    private final Map<Variable, Object> bindings;
    private final List<Witness[]> witnessEquations = new ArrayList<>();


    PartialLinkSubstitution(Mind mind) {
        this.mind = mind;
        bindings = new HashMap<>();
    }

    PartialLinkSubstitution(PartialLinkSubstitution source) {
        this.mind = source.mind;
        bindings = new HashMap<>(source.bindings);
        witnessEquations.addAll(source.witnessEquations);
    }

    private Object resolve(Object operand) {
        while (operand instanceof Variable && bindings.containsKey(operand)) {
            operand = bindings.get(operand);
        }
        return operand;
    }

    private boolean bind(Object left, Object right) throws Exception {
        Object a = resolve(left);
        Object b = resolve(right);
        if (a.equals(b)) return true;
        if (a instanceof Variable) {
            if (occurs((Variable) a, b)) return false;
            bindings.put((Variable) a, b);
            return true;
        }
        if (b instanceof Variable) {
            if (occurs((Variable) b, a)) return false;
            bindings.put((Variable) b, a);
            return true;
        }
        if (!(a instanceof Witness) && !(b instanceof Witness)) return false;
        Witness first = witnessKey(a);
        Witness second = witnessKey(b);
        if (first == null || second == null || first.declaration != second.declaration) return false;
        witnessEquations.add(new Witness[]{first, second});
        return true;
    }

    private boolean occurs(Variable variable, Object value) {
        java.util.ArrayDeque<Object> pending = new java.util.ArrayDeque<>();
        java.util.Set<Object> seen = new java.util.HashSet<>();
        pending.add(value);
        while (!pending.isEmpty()) {
            Object term = resolve(pending.removeLast());
            if (!seen.add(term)) continue;
            if (variable.equals(term)) return true;
            if (term instanceof Witness) pending.addAll(((Witness) term).inputs);
        }
        return false;
    }

    private Witness witnessKey(Object value) throws Exception {
        if (value instanceof Witness) return (Witness) value;
        if (!(value instanceof Long)) return null;
        ITerm term = mind.getTerms().get((Long) value);
        if (!CanonicalCVarInstance.isCarrier(term))
            return isIndependentDeclaration(term) ? new Witness(term.getId(), java.util.Collections.emptyList()) : null;
        List<?> key = (List<?>) term.getValue();
        return new Witness((Long) key.get(0), new ArrayList<>(key.subList(1, key.size())));
    }

    private boolean sameBinding(Object left, Object right) throws Exception {
        Object a = resolve(left);
        Object b = resolve(right);
        if (a instanceof Witness || b instanceof Witness) {
            Witness first = witnessKey(a);
            Witness second = witnessKey(b);
            if (first == null || second == null || first.declaration != second.declaration
                    || first.inputs.size() != second.inputs.size()) return false;
            for (int i = 0; i < first.inputs.size(); ++i) {
                if (!sameBinding(first.inputs.get(i), second.inputs.get(i))) return false;
            }
            return true;
        }
        return a.equals(b);
    }

    boolean confirmsWitnesses() throws Exception {
        for (Witness[] equality : witnessEquations) {
            if (!sameBinding(equality[0], equality[1])) return false;
        }
        return true;
    }

    private static Witness witness(Mind mind, Domain donor, IArgument argument,
            long occurrence) throws Exception {
        if (argument.getType() != ArgumentType.TERM) return null;
        ITerm term = argument.getValue(mind);
        if (!(term instanceof Term) || !term.isCVariable()) return null;
        Term declaration = (Term) term;
        if (declaration.getRuleId() != donor.getRuleId() || declaration.getParent(mind) != null) return null;
        List<TVariable> preceding = org.kanger.internal.CompiledCVarScope.read(declaration, mind);
        if (preceding == null) return null;
        List<Object> inputs = new ArrayList<>();
        for (TVariable variable : preceding) inputs.add(new Variable(variable, occurrence));
        return new Witness(declaration.getId(), inputs);
    }

    static boolean isAssertedUnit(Rule source, Domain donor) throws Exception {
        for (List<Domain> clause : source.getTree()) {
            if (clause.size() == 1 && clause.get(0).getId() == donor.getId()) return true;
        }
        return false;
    }

    static Match match(Mind mind, Domain receiver, Domain donor) throws Exception {
        Rule source = (Rule) donor.getRule();
        if (!org.kanger.internal.CompiledCVarScope.supported(mind) || source.isQuery() || source.isDeleted(mind)
                || !isAssertedUnit(source, donor)
                || receiver.isSystem(mind) || donor.isSystem(mind)
                || receiver.isCalculated(mind) || donor.isCalculated(mind)) return null;
        List<Object> left = new ArrayList<>();
        List<Object> right = new ArrayList<>();
        boolean typedDonor = false;
        for (int i = 0; i < receiver.getRange(); ++i) {
            Object a = operand(mind, receiver.get(i), -1);
            // Every use of the donor gets a distinct scope; receiver binders are shared.
            Object b = operand(mind, donor.get(i), receiver.getId());
            typedDonor |= donor.get(i).getType() == ArgumentType.TERM
                    && CanonicalCVarInstance.isCarrier(donor.get(i).getValue(mind));
            if (b == null) b = witness(mind, donor, donor.get(i), receiver.getId());
            if (a == null || b == null) return null;
            left.add(a);
            right.add(b);
        }
        return mind.getRules().isGenerated(source) && !typedDonor ? null : new Match(source, left, right, typedDonor);
    }

    static Object operand(Mind mind, IArgument argument, long occurrence) throws Exception {
        if (argument.getType() == ArgumentType.TVARIABLE) {
            return new Variable((TVariable) argument.getObject(mind), occurrence);
        }
        if (argument.getType() != ArgumentType.TERM) return null;
        ITerm term = argument.getValue(mind);
        if (term == null || term.isCVariable() && !CanonicalCVarInstance.isCarrier(term)) return null;
        return term.getId();
    }

    Object materializable(Mind mind, TVariable variable) throws Exception {
        Object value = resolve(new Variable(variable, -1));
        if (value instanceof Long) return mind.getTerms().get((Long) value);
        if (!(value instanceof Witness)) return null;
        Witness witness = (Witness) value;
        if (witness.inputs.isEmpty()) return mind.getTerms().get(witness.declaration);
        if (!org.kanger.internal.CompiledCVarScope.supported(mind)) return null;
        List<Long> inputs = new ArrayList<>();
        for (Object input : witness.inputs) {
            Object bound = resolve(input);
            if (!(bound instanceof Long)) return null;
            ITerm term = mind.getTerms().get((Long) bound);
            if (term == null || term.isCVariable() && !CanonicalCVarInstance.isCarrier(term)) return null;
            inputs.add((Long) bound);
        }
        return new CanonicalCVarInstance(witness.declaration, inputs);
    }

    private boolean isIndependentDeclaration(ITerm term) throws Exception {
        if (!(term instanceof Term) || !term.isCVariable()) return false;
        Term declaration = (Term) term;
        if (declaration.getParent(mind) != null) return false;
        List<TVariable> scope = org.kanger.internal.CompiledCVarScope.read(declaration, mind);
        return scope != null && scope.isEmpty();
    }

    boolean useRotation(Mind mind, Domain literal) throws Exception {
        for (IArgument argument : literal.getArguments()) {
            if (argument.getType() != ArgumentType.TVARIABLE) continue;
            ITerm value = argument.getValue(mind);
            if (value == null) continue;
            if (value.isCVariable() && !CanonicalCVarInstance.isCarrier(value)
                    && !isIndependentDeclaration(value)) return false;
            if (!bind(operand(mind, argument, -1), value.getId())) return false;
        }
        return true;
    }
}
