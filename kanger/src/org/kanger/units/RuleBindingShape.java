/*
 * MIT License
 * Copyright (c) 2026 Dmitry G. Quznetsov
 */
package org.kanger.units;

import org.kanger.Mind;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.ITerm;
import org.kanger.enums.ArgumentType;
import org.kanger.primitives.ArgumentsList;

import java.util.*;

/**
 * Supplemental registration comparison of Rule-owned declarations.
 *
 * The 3.7 Domain comparator numbers variables independently in each literal.
 * Here the referenced declarations are numbered once for the entire Rule
 * in declaration order, independent of absolute allocation indexes and
 * the order of literals/branches. Keep legacy comparisons for all other
 * properties (including native values and external carriers).
 *
 * This is transient comparison state, never a storage or candidate-index key.
 */
final class RuleBindingShape {
    private final Map<Long, Slot> universals = new HashMap<>();
    private final Map<Long, Slot> existentials = new HashMap<>();
    private final Map<Domain, List<Object>> domains = new IdentityHashMap<>();
    private final Mind mind;
    private final long owner;

    RuleBindingShape(Rule rule) throws Exception {
        mind = rule.getMind();
        owner = rule.getId();
        for (List<Domain> branch : rule.getTree()) {
            for (Domain domain : branch) {
                if (!domains.containsKey(domain)) {
                    domains.put(domain, arguments(domain.getArguments(), domain.getRange()));
                }
            }
        }
        List<Slot> slots = new ArrayList<>(universals.values());
        slots.addAll(existentials.values());
        slots.sort(Comparator.comparingInt((Slot slot) -> slot.index)
                .thenComparing(slot -> slot.kind).thenComparingLong(slot -> slot.id));
        for (int i = 0; i < slots.size(); i++) slots.get(i).rank = i;
    }

    boolean matches(Domain domain, RuleBindingShape other, Domain candidate) {
        return domains.get(domain).equals(other.domains.get(candidate));
    }

    private List<Object> arguments(ArgumentsList arguments, int range) throws Exception {
        List<Object> result = new ArrayList<>(range);
        for (int i = 0; i < range; i++) {
            IArgument argument = arguments.get(i);
            Object slot = null;
            switch (argument.getType()) {
                case TVARIABLE:
                    TVariable variable = (TVariable) argument.getObject(mind);
                    if (variable.getRuleId() == owner) {
                        slot = universals.computeIfAbsent(variable.getId(), id ->
                                new Slot(ArgumentType.TVARIABLE, id, variable.getIndex()));
                    }
                    break;
                case TERM:
                    ITerm term = argument.getValue(mind);
                    if (term != null && term.isCVariable() && ((Term) term).getRuleId() == owner) {
                        slot = existentials.computeIfAbsent(term.getId(), id ->
                                new Slot(ArgumentType.TERM, id, ((Term) term).getIndex()));
                    }
                    break;
                case FUNCTION:
                    Function function = (Function) argument.getObject(mind);
                    slot = arguments(function.getArguments(), function.getRange());
                    break;
                default:
                    break;
            }
            result.add(slot);
        }
        return result;
    }

    private static final class Slot {
        final ArgumentType kind;
        final long id;
        final int index;
        int rank;

        Slot(ArgumentType kind, long id, int index) {
            this.kind = kind;
            this.id = id;
            this.index = index;
        }

        @Override public int hashCode() {
            return 31 * kind.ordinal() + rank;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Slot && kind == ((Slot) other).kind && rank == ((Slot) other).rank;
        }
    }
}
