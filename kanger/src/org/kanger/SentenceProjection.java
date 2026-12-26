package org.kanger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.kanger.enums.ArgumentType;
import org.kanger.enums.QueryPass;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.internal.CompiledCVarScope;
import org.kanger.internal.RuleAssembly;
import org.kanger.primitives.Argument;
import org.kanger.primitives.ArgumentsList;
import org.kanger.units.Domain;
import org.kanger.units.Rule;
import org.kanger.units.TVariable;
import org.kanger.units.Term;

/**
 * Detached native projection of primary sentences and completed atoms.
 * All binders in a snapshot are local to its root; inference state and support
 * graphs are outside this contract.
 */
final class SentenceProjection {
    private SentenceProjection() {}

    private static final class Slot {
        private final boolean universal;
        private final SemanticTermSnapshot name;
        private final List<Integer> scope;
        private final boolean domini;

        private Slot(boolean universal, SemanticTermSnapshot name, List<Integer> scope, boolean domini) {
            this.universal = universal;
            this.name = name;
            this.scope = scope;
            this.domini = domini;
        }
    }

    private static final class Operand {
        private final Integer slot;
        private final SemanticTermSnapshot value;

        private Operand(Integer slot, SemanticTermSnapshot value) {
            this.slot = slot;
            this.value = value;
        }
    }

    private static final class Literal {
        private final SemanticTermSnapshot predicate;
        private final boolean positive;
        private final boolean substitutable;
        private final boolean abstractive;
        private final List<Operand> arguments;

        private Literal(SemanticTermSnapshot predicate, boolean positive, boolean substitutable, boolean abstractive, List<Operand> arguments) {
            this.predicate = predicate;
            this.positive = positive;
            this.substitutable = substitutable;
            this.abstractive = abstractive;
            this.arguments = arguments;
        }
    }

    static final class Assertion {
        private final String display;
        private final List<Slot> slots;
        private final List<List<Literal>> branches;
        private final boolean substitutable;
        private final boolean abstractive;

        private Assertion(String display, List<Slot> slots, List<List<Literal>> branches, boolean substitutable, boolean abstractive) {
            this.display = display;
            this.slots = slots;
            this.branches = branches;
            this.substitutable = substitutable;
            this.abstractive = abstractive;
        }

        /** Presentation label only; never used to reconstruct the sentence. */
        Assertion withDisplay(String label) {
            return new Assertion(label, slots, branches, substitutable, abstractive);
        }
    }

    private static final class Binder {
        private final int index;
        private final long id;
        private final boolean universal;
        private final ITerm name;
        private final List<TVariable> scope;
        private final boolean domini;

        private Binder(int index, long id, boolean universal, ITerm name, List<TVariable> scope, boolean domini) {
            this.index = index;
            this.id = id;
            this.universal = universal;
            this.name = name;
            this.scope = scope;
            this.domini = domini;
        }
    }

    /** Resolves a local Rule address in the supplied source Mind. */
    static Assertion extract(Mind mind, long ruleId) throws Exception {
        Rule rule = mind.getRules().get(ruleId);
        require(rule != null && !rule.isQuery() && !rule.isDeleted(mind),
                "live source assertion required");
        if (mind.getRules().isGenerated(rule)) return completed(mind, rule);
        List<Binder> ordered = new ArrayList<>();
        for (TVariable variable : mind.getTVars()) {
            if (variable.getRuleId() == rule.getId() && !variable.isDeleted(mind)) {
                ordered.add(new Binder(variable.getIndex(), variable.getId(), true,
                        variable.getName(mind), Collections.emptyList(), false));
            }
        }
        for (ITerm value : mind.getTerms()) {
            Term term = (Term) value;
            if (term.getRuleId() == rule.getId() && term.isCVariable() && !term.isDeleted(mind)
                    && !CanonicalCVarInstance.isCarrier(term) && term.getParent(mind) == null) {
                List<TVariable> scope = CompiledCVarScope.read(term, mind);
                require(scope != null, "compiled declaration required");
                ordered.add(new Binder(term.getIndex(), term.getId(), false, term.getName(mind), scope, term.isDomini()));
            }
        }
        ordered.sort(Comparator.comparingInt(binder -> binder.index));
        Map<Long, Integer> universal = new HashMap<>();
        Map<Long, Integer> existential = new HashMap<>();
        List<Slot> slots = new ArrayList<>();
        for (Binder binder : ordered) {
            List<Integer> scope = new ArrayList<>();
            for (TVariable dependency : binder.scope) {
                Integer slot = universal.get(dependency.getId());
                require(slot != null, "scope must refer to an earlier local binder");
                scope.add(slot);
            }
            (binder.universal ? universal : existential).put(binder.id, slots.size());
            slots.add(new Slot(binder.universal, SemanticTermSnapshot.capture(binder.name), freeze(scope), binder.domini));
        }
        List<List<Literal>> branches = new ArrayList<>();
        for (List<Domain> branch : rule.getTree()) {
            List<Literal> domains = new ArrayList<>();
            for (Domain domain : branch) {
                require(!domain.isSystem(mind), "executable predicates are unsupported");
                List<Operand> args = new ArrayList<>();
                for (IArgument argument : domain.getArguments()) {
                    if (argument.getType() == ArgumentType.TVARIABLE) {
                        Integer slot = universal.get(((TVariable) argument.getObject(mind)).getId());
                        require(slot != null, "foreign universal unsupported");
                        args.add(new Operand(slot, null));
                    } else {
                        require(argument.getType() == ArgumentType.TERM, "only term or binder operands supported");
                        ITerm term = argument.getValue(mind);
                        if (term.isCVariable()) {
                            Integer slot = existential.get(term.getId());
                            require(slot != null, "foreign declaration or carrier unsupported");
                            args.add(new Operand(slot, null));
                        } else {
                            args.add(new Operand(null, SemanticTermSnapshot.captureStructure(term)));
                        }
                    }
                }
                domains.add(new Literal(SemanticTermSnapshot.capture(mind.getTerms().get(domain.getPredicate(mind).getNameId())),
                        domain.isAntc(), domain.isSubstitutable(), domain.isAbstractive(), freeze(args)));
            }
            branches.add(freeze(domains));
        }
        return new Assertion(rule.getOrigin(), freeze(slots), freeze(branches),
                rule.isSubstitutable(), rule.isAbstractive());
    }

    private static Assertion completed(Mind mind, Rule rule) throws Exception {
        require(mind.getRules().isGenerated(rule) && !rule.isDeleted(mind) && !rule.isQuery()
                && rule.isStored() && rule.getTree().size() == 1 && rule.getTree().get(0).size() == 1,
                "live completed production required");
        Domain domain = rule.getDomain();
        require(!domain.isSystem(mind), "executable predicates are unsupported");
        Map<Long, Integer> slotsByValue = new HashMap<>();
        List<Slot> slots = new ArrayList<>();
        List<Operand> operands = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (IArgument argument : domain.getArguments()) {
            require(argument.getType() == ArgumentType.TERM, "completed term required");
            ITerm value = argument.getValue(mind);
            if (!value.isCVariable()) {
                operands.add(new Operand(null, SemanticTermSnapshot.captureStructure(value)));
                labels.add(value.toString());
                continue;
            }
            Integer slot = slotsByValue.get(value.getId());
            if (slot == null) {
                require(CanonicalCVarInstance.isCarrier(value) || !CompiledCVarScope.hasDependencies((Term) value),
                        "unresolved dependent product argument");
                slot = slots.size();
                slotsByValue.put(value.getId(), slot);
                Term term = (Term) value;
                slots.add(new Slot(false, SemanticTermSnapshot.capture(term.getName(mind)), Collections.emptyList(), false));
            }
            operands.add(new Operand(slot, null));
            labels.add("v" + slot);
        }
        SemanticTermSnapshot predicate = SemanticTermSnapshot.capture(mind.getTerms().get(domain.getPredicate(mind).getNameId()));
        Literal literal = new Literal(predicate, domain.isAntc(), false, !slots.isEmpty(), freeze(operands));
        // Build display text from local slots. No operational identifiers enter the snapshot.
        StringBuilder label = new StringBuilder("!");
        for (int i = 0; i < slots.size(); i++) label.append("$v").append(i).append(' ');
        if (!domain.isAntc()) label.append('~');
        label.append(domain.getPredicate(mind).getName(mind));
        if (!labels.isEmpty()) label.append('(').append(String.join(",", labels)).append(')');
        label.append(';');
        return new Assertion(label.toString(), freeze(slots), Collections.singletonList(Collections.singletonList(literal)), false, !slots.isEmpty());
    }

    private static ITerm place(Mind mind, SemanticTermSnapshot snapshot) throws Exception {
        return mind.getTerms().projectSemantic(snapshot.materialize());
    }

    private static long register(Mind parent, Assertion snapshot) throws Exception {
        try (TechnicalMindTransaction transaction = TechnicalMindTransaction.beginWithoutRollbackResult(parent)) {
            Mind mind = transaction.mind();
            Rule rule = RuleAssembly.start(mind, snapshot.display);
            rule.setAbstractive(snapshot.abstractive);
            rule.setSubstitutable(snapshot.substitutable);
            List<Object> bindings = new ArrayList<>();
            for (Slot slot : snapshot.slots) {
                ITerm name = place(mind, slot.name);
                if (slot.universal) {
                    bindings.add(RuleAssembly.universal(mind, rule, name));
                } else {
                    List<TVariable> scope = new ArrayList<>();
                    for (int dependency : slot.scope) scope.add((TVariable) bindings.get(dependency));
                    Term declaration = RuleAssembly.existential(mind, rule, name, scope);
                    declaration.setDomini(slot.domini);
                    bindings.add(declaration);
                }
            }
            rule.getTree().clear();
            for (List<Literal> branch : snapshot.branches) {
                List<Domain> domains = new ArrayList<>();
                for (Literal literal : branch) {
                    ArgumentsList arguments = new ArgumentsList();
                    for (Operand operand : literal.arguments) {
                        Object value = operand.slot == null ? place(mind, operand.value) : bindings.get(operand.slot);
                        arguments.add(value instanceof TVariable ? new Argument((TVariable) value) : new Argument((ITerm) value));
                    }
                    Domain domain = RuleAssembly.literal(mind, rule, place(mind, literal.predicate),
                            literal.positive, arguments);
                    require(!domain.isSystem(mind), "executable target predicates are unsupported");
                    domain.setSubstitutable(literal.substitutable);
                    domain.setAbstractive(literal.abstractive);
                    domains.add(domain);
                }
                rule.getTree().add(domains);
            }

            IRule existing = mind.getRules().find(rule);
            if (existing != null) {
                require(!existing.isDeleted(mind) && !mind.getRules().isGenerated(existing) && !existing.isQuery(),
                        "only active primary duplicates are supported");
                // Discard the speculative lexical declarations of a live duplicate.
                transaction.rollback();
                return existing.getId();
            }
            require(RuleAssembly.register(mind, rule, false, false).getId() == rule.getId(),
                    "registration mismatch");
            require(transaction.commit(), "registration commit");
            return rule.getId();
        }
    }

    static List<Long> inject(Mind parent, List<Assertion> snapshots) throws Exception {
        return install(parent, snapshots, true);
    }

    /**
     * Assemble primary assertions on a caller-owned disposable input overlay.
     * Unlike inject, this leaves qualification to a subsequent CHECK on a
     * child of the overlay. It must not be used to publish unqualified input
     * into a durable or user-visible Mind. The caller owns overlay discard.
     */
    static List<Long> stage(Mind target, List<Assertion> snapshots) throws Exception {
        require(!target.isStorageUsed(), "in-memory input overlay required");
        require(target.getNext() != null && target.getTerms() != target.getNext().getTerms()
                && target.getPredicates() != target.getNext().getPredicates(),
                "private input overlay required");
        require(target.pendingTransactionCount() == 0, "quiescent input overlay required");
        return install(target, snapshots, false);
    }

    private static List<Long> install(Mind parent, List<Assertion> snapshots, boolean qualify) throws Exception {
        if (snapshots.isEmpty()) return Collections.emptyList();
        require(CompiledCVarScope.supported(parent), "target storage does not support compiled scopes");
        try (TechnicalMindTransaction operation = TechnicalMindTransaction.beginWithoutRollbackResult(parent)) {
            Mind work = operation.mind();
            int size = work.getRules().size();
            List<Long> ids = new ArrayList<>();
            for (Assertion snapshot : snapshots) ids.add(register(work, snapshot));
            if (work.getRules().size() == size) {
                operation.rollback();
            } else {
                if (qualify) {
                    work.setQueryPass(QueryPass.ACCEPT);
                    work.link(null, false);
                    require(!work.analyze(null, false), "native qualification collision");
                }
                CanonicalCVarInstance.validateStoredGraph(work);
                require(operation.commit(), "operation commit");
            }
            return Collections.unmodifiableList(ids);
        }
    }

    private static <T> List<T> freeze(List<T> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
