package org.kanger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Term;

/** In-memory-only dictionary carrier of a closed native witness instantiation. */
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

    Term intern(Mind mind) throws Exception {
        if (mind.isStorageUsed()) throw new IllegalStateException("Witness carrier requires an in-memory Mind");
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
        return (Term) mind.getTerms().add(candidate);
    }
}
