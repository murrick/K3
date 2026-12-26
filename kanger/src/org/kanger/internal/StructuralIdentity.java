package org.kanger.internal;

import org.kanger.Mind;
import org.kanger.SemanticTermSnapshot;

import org.kanger.enums.ArgumentType;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Domain;
import org.kanger.units.FValue;
import org.kanger.units.Function;
import org.kanger.units.Rule;
import org.kanger.units.TValue;
import org.kanger.units.TVariable;
import org.kanger.units.Term;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Dictionary-independent construction keys. This class never evaluates an argument. */
public final class StructuralIdentity {
    private final Mind mind;
    private final long owner;
    private final boolean nativeReferences;
    private final Map<Long, Slot> universals = new HashMap<>();
    private final Map<Long, Slot> existentials = new HashMap<>();

    private StructuralIdentity(Mind mind, long owner, boolean nativeReferences) {
        this.mind = mind;
        this.owner = owner;
        this.nativeReferences = nativeReferences;
    }

    public static Object rule(Rule rule) throws Exception {
        return rule(rule, false);
    }

    /** Registration must also preserve native identity of already instantiated arguments. */
    public static Object registration(Rule rule) throws Exception {
        return rule(rule, true);
    }

    private static Object rule(Rule rule, boolean nativeReferences) throws Exception {
        StructuralIdentity identity = new StructuralIdentity(rule.getMind(), rule.getId(), nativeReferences);
        List<Object> branches = new ArrayList<>();
        for (List<Domain> branch : rule.getTree()) {
            List<Object> domains = new ArrayList<>();
            for (Domain domain : branch) domains.add(identity.literal(domain));
            branches.add(new Bag(domains));
        }
        identity.numberSlots();
        return new Bag(branches);
    }

    public static Object domain(Domain domain) throws Exception {
        StructuralIdentity identity = new StructuralIdentity(domain.getMind(), domain.getRuleId(), false);
        Object result = identity.literal(domain);
        identity.numberSlots();
        return result;
    }

    public static Object function(Function function, IRule owner) throws Exception {
        StructuralIdentity identity = new StructuralIdentity(function.getMind(), owner.getId(), false);
        Object result = identity.call(function);
        identity.numberSlots();
        return result;
    }

    private Object literal(Domain domain) throws Exception {
        return Arrays.asList(value(mind.getTerms().get(domain.getPredicate(mind).getNameId())),
                domain.isAntc(), domain.getRange(), arguments(domain.getArguments(), domain.getRange()));
    }

    private Object call(Function function) throws Exception {
        return Arrays.asList(value(function.getName(mind)), function.getBinding().ordinal(),
                function.getRange(), arguments(function.getArguments(), function.getRange()));
    }

    private List<Object> arguments(List<? extends IArgument> arguments, int arity) throws Exception {
        List<Object> result = new ArrayList<>(arity);
        for (int i = 0; i < arity; i++) {
            IArgument argument = arguments.get(i);
            Object item;
            switch (argument.getType()) {
                case TERM: item = value(argument.getValue(mind)); break;
                case TVARIABLE: item = universal((TVariable) argument.getObject(mind)); break;
                case FUNCTION: item = call((Function) argument.getObject(mind)); break;
                case TVALUE:
                    item = nativeReferences ? nativeValue(argument)
                            : universal(((TValue) argument.getObject(mind)).getTVar(mind));
                    break;
                case FVALUE:
                    item = nativeReferences ? nativeValue(argument)
                            : call(((FValue) argument.getObject(mind)).getFunction());
                    break;
                default: item = null;
            }
            result.add(Arrays.asList(argument.getType().ordinal(), item));
        }
        return result;
    }

    /** A registration key for an inference record distinguishes stored results. */
    private Long nativeValue(IArgument argument) throws Exception {
        ITerm term = argument.getValue(mind);
        return term == null ? null : term.getId();
    }

    private Slot universal(TVariable variable) {
        return universals.computeIfAbsent(variable.getId(), id -> new Slot(
                ArgumentType.TVARIABLE, id, variable.getIndex(), variable.getRuleId() == owner));
    }

    private Object declaration(Term term) throws Exception {
        Slot slot = existentials.computeIfAbsent(term.getId(), id -> new Slot(
                ArgumentType.TERM, id, term.getIndex(), term.getRuleId() == owner));
        List<TVariable> scope = CompiledCVarScope.read(term, mind);
        List<Slot> bindings = null;
        if (scope != null) {
            bindings = new ArrayList<>(scope.size());
            for (TVariable variable : scope) bindings.add(universal(variable));
        }
        return Arrays.asList(slot, term.isDomini(), bindings,
                nativeReferences && !slot.owned ? term.getId() : null);
    }

    private static final class InstanceTerm extends Term {
        static boolean recognizes(ITerm term) {
            return hasInstanceKey(term);
        }
    }

    private Object value(ITerm item) throws Exception {
        if (item == null) return null;
        Term term = (Term) item;
        if (InstanceTerm.recognizes(term)) {
            if (nativeReferences) return Arrays.asList("instance", term.getId());
            List<?> key = (List<?>) term.getValue();
            List<Object> environment = new ArrayList<>();
            for (int i = 1; i < key.size(); i++) {
                environment.add(value(mind.getTerms().get((Long) key.get(i))));
            }
            return Arrays.asList("instance", declaration(mind.getTerms().get((Long) key.get(0))), environment);
        }
        if (term.isCVariable()) return declaration(term);
        if (term.getValue() == null) return term.getType().ordinal();
        switch (term.getType()) {
            // The semantic set API expands intervals via Calculator. A shape
            // key must preserve those nodes without allocating their values.
            case SET: return Arrays.asList(term.getType().ordinal(),
                    new Bag(members((Collection<?>) term.getValue())));
            case INTERVAL: return Arrays.asList(term.getType().ordinal(), members((Collection<?>) term.getValue()));
            case TERM: return Arrays.asList(term.getType().ordinal(), value((ITerm) term.getValue()));
            default: return new Scalar(SemanticTermSnapshot.capture(term));
        }
    }

    private List<Object> members(Collection<?> values) throws Exception {
        List<Object> result = new ArrayList<>(values.size());
        for (Object value : values) result.add(value((ITerm) value));
        return result;
    }

    private void numberSlots() {
        List<Slot> slots = new ArrayList<>(universals.values());
        slots.addAll(existentials.values());
        slots.sort(Comparator.comparingInt((Slot slot) -> slot.index)
                .thenComparing(slot -> slot.kind).thenComparingLong(slot -> slot.id));
        int owned = 0;
        int external = 0;
        for (Slot slot : slots) slot.rank = slot.owned ? owned++ : external++;
    }

    /** Canonical rank replaces the allocation index after the entire graph is visited. */
    private static final class Slot {
        private final ArgumentType kind;
        private final long id;
        private final int index;
        private final boolean owned;
        private int rank;

        Slot(ArgumentType kind, long id, int index, boolean owned) {
            this.kind = kind;
            this.id = id;
            this.index = index;
            this.owned = owned;
        }

        @Override public int hashCode() {
            return 31 * (31 * kind.ordinal() + rank) + (owned ? 1 : 0);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Slot)) return false;
            Slot slot = (Slot) other;
            return kind == slot.kind && owned == slot.owned && rank == slot.rank;
        }
    }

    private static final class Scalar {
        private final SemanticTermSnapshot value;

        Scalar(SemanticTermSnapshot value) { this.value = value; }

        @Override public int hashCode() {
            return 31 * value.getType().ordinal() + value.getHash();
        }

        @Override public boolean equals(Object other) {
            return this == other || other instanceof Scalar
                    && value.semanticallyEquals(((Scalar) other).value);
        }
    }

    /** Existing structural permutations are multisets, with multiplicity retained. */
    private static final class Bag {
        private final List<Object> values;

        Bag(List<Object> values) { this.values = values; }

        @Override public int hashCode() {
            int hash = values.size();
            for (Object item : values) hash += item.hashCode();
            return hash;
        }

        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Bag)) return false;
            List<Object> right = ((Bag) other).values;
            if (values.size() != right.size()) return false;
            Map<Object, Integer> counts = new HashMap<>();
            for (Object value : values) counts.merge(value, 1, Integer::sum);
            for (Object value : right) {
                Integer count = counts.get(value);
                if (count == null) return false;
                if (count == 1) counts.remove(value);
                else counts.put(value, count - 1);
            }
            return counts.isEmpty();
        }
    }
}
