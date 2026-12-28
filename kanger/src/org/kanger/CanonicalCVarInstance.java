package org.kanger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kanger.enums.StorageLifecycleErrorCode;
import org.kanger.exception.StorageLifecycleException;
import org.kanger.internal.CompiledCVarScope;
import org.kanger.units.TVariable;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Term;

/** Dictionary carrier of a closed native witness instantiation. */
final class CanonicalCVarInstance {
    final long declaration;
    final List<Long> inputs;

    CanonicalCVarInstance(long declaration, List<Long> inputs) {
        this.declaration = declaration;
        this.inputs = Collections.unmodifiableList(new ArrayList<>(inputs));
    }

    static boolean isCarrier(ITerm term) {
        return Carrier.recognizes(term);
    }

    private static final class Carrier extends Term {
        static boolean recognizes(ITerm term) { return hasInstanceKey(term); }

        Carrier(Mind mind, long declaration, List<Long> inputs) {
            super(mind, declaration, inputs);
        }
    }

    static boolean hasScopedWitnesses(Mind mind) throws Exception {
        if (!CompiledCVarScope.supported(mind)) return false;
        for (ITerm value : mind.getTerms()) {
            if (value.isDeleted(mind) || !value.isCVariable()) continue;
            if (isCarrier(value) || CompiledCVarScope.hasDependencies((Term) value)) return true;
        }
        return false;
    }

    static void validateStoredGraph(Mind mind) throws Exception {
        Map<Long, List<?>> instances = new HashMap<>();
        Set<List<?>> keys = new HashSet<>();
        for (ITerm value : mind.getTerms()) {
            Term term = (Term) value;
            if (term.isDeleted(mind)) continue;
            if (isCarrier(term)) {
                List<?> key = (List<?>) term.getValue();
                if (!keys.add(key)) throw corruption("Duplicate witness key " + key);
                Term indexed = mind.getTerms().find(term);
                if (indexed == null || indexed.getId() != term.getId())
                    throw corruption("Invalid witness dictionary hash at " + term.getId());
                instances.put(term.getId(), key);
            } else if (term.isCVariable()) {
                validateScope(mind, term);
            }
        }
        Set<Long> visiting = new HashSet<>();
        Set<Long> validated = new HashSet<>();
        for (long id : instances.keySet()) {
            validateInstance(mind, id, instances, visiting, validated);
        }
    }

    private static List<TVariable> validateScope(Mind mind, Term declaration) throws Exception {
        List<TVariable> scope;
        try {
            scope = CompiledCVarScope.read(declaration, mind);
        } catch (IllegalStateException failure) {
            throw corruption(failure.getMessage());
        }
        if (scope == null) return null;
        if (mind.getRules().get(declaration.getRuleId()) == null)
            throw corruption("Missing witness declaration owner " + declaration.getRuleId());
        int previous = 0;
        for (TVariable variable : scope) {
            int index = variable.getIndex();
            if (index <= previous || index >= declaration.getIndex()
                    || variable.getRuleId() != declaration.getRuleId()) {
                throw corruption("Invalid witness scope order or owner at " + declaration.getId());
            }
            previous = index;
        }
        return scope;
    }

    private static void validateInstance(Mind mind, long id, Map<Long, List<?>> instances,
            Set<Long> visiting, Set<Long> validated) throws Exception {
        if (validated.contains(id)) return;
        if (!visiting.add(id)) throw corruption("Cyclic witness environment at " + id);
        List<?> key = instances.get(id);
        Term instance = mind.getTerms().get(id);
        Term declaration = mind.getTerms().get((Long) key.get(0));
        if (declaration == null || declaration.isDeleted(mind) || !declaration.isCVariable()
                || isCarrier(declaration) || declaration.getRuleId() != instance.getRuleId()
                || declaration.getNameId() != instance.getNameId()) {
            throw corruption("Invalid declaration reference in witness " + id);
        }
        List<TVariable> scope = validateScope(mind, declaration);
        if (scope == null || scope.isEmpty() || scope.size() != key.size() - 1)
            throw corruption("Invalid environment arity in witness " + id);
        for (int slot = 1; slot < key.size(); slot++) {
            long reference = (Long) key.get(slot);
            Term value = mind.getTerms().get(reference);
            if (value == null || value.isDeleted(mind) || value.isCVariable() && !instances.containsKey(reference))
                throw corruption("Invalid environment reference " + reference + " in witness " + id);
            if (instances.containsKey(reference))
                validateInstance(mind, reference, instances, visiting, validated);
        }
        visiting.remove(id);
        validated.add(id);
    }

    private static StorageLifecycleException corruption(String message) {
        return new StorageLifecycleException(StorageLifecycleErrorCode.STORAGE_SEMANTIC_CORRUPTION, message);
    }

    Term intern(Mind mind) throws Exception {
        if (!org.kanger.internal.CompiledCVarScope.supported(mind))
            throw new IllegalStateException("Storage does not support witness references");
        Term root = mind.getTerms().get(declaration);
        Term candidate = new Carrier(mind, declaration, inputs);
        candidate.setRule(root.getRule(mind));
        // Permit dictionary key lookup before consuming a new variable index.
        candidate.setIndex(root.getIndex());
        candidate.setName(root.getName(mind));
        candidate.setDomini(true);
        Term existing = mind.getTerms().find(candidate);
        if (existing != null && !existing.isDeleted(mind)) return existing;
        candidate.setIndex(mind.getTerms().nextVarIndex());
        Term registered = (Term) mind.getTerms().add(candidate);
        if (registered == candidate) mind.recordProvisionalCVar(registered);
        return registered;
    }
}
