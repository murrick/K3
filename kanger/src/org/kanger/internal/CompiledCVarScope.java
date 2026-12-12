package org.kanger.internal;

import java.util.List;
import org.kanger.units.Term;
import org.kanger.units.TVariable;

/** Internal bridge from the native compiler to the CVar declaration. */
public final class CompiledCVarScope {
    private CompiledCVarScope() {}

    private static final class Declaration extends Term {
        static void assign(Term declaration, List<TVariable> variables) {
            rememberCVarScope(declaration, variables);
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
}
