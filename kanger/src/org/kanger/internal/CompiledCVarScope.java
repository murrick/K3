package org.kanger.internal;

import java.util.ArrayList;
import java.util.List;
import org.kanger.Mind;
import org.kanger.units.Term;
import org.kanger.units.TVariable;

/** Internal bridge from the native compiler to the CVar declaration. */
public final class CompiledCVarScope {
    private CompiledCVarScope() {}

    private static final class Declaration extends Term {
        static void assign(Term declaration, List<TVariable> variables) {
            rememberCVarScope(declaration, variables);
        }
        static List<Long> references(Term declaration) {
            return scopeReferences(declaration);
        }
        static List<TVariable> inspect(Term declaration) {
            return readCVarScope(declaration);
        }
    }

    public static void record(Term declaration, List<TVariable> variables) {
        Declaration.assign(declaration, variables);
    }

    /** Null denotes an origin without live compiler metadata. */
    public static List<TVariable> read(Term declaration) {
        return Declaration.inspect(declaration);
    }
    public static boolean supported(Mind mind) throws Exception {
        return !mind.isStorageUsed() || ((org.kanger.User) mind.getUser()).getData()
                instanceof org.kanger.interfaces.internal.ICVarInstanceStorage;
    }

    public static boolean hasDependencies(Term declaration) {
        List<Long> scope = Declaration.references(declaration);
        return scope != null && !scope.isEmpty();
    }

    public static List<TVariable> read(Term declaration, Mind mind) throws Exception {
        List<TVariable> live = read(declaration);
        if (live != null) return live;
        List<Long> references = Declaration.references(declaration);
        if (references == null) return null;
        List<TVariable> variables = new ArrayList<>();
        for (long id : references) {
            TVariable variable = mind.getTVars().get(id);
            if (variable == null) throw new IllegalStateException("Missing CVar scope reference " + id);
            variables.add(variable);
        }
        return variables;
    }

}
