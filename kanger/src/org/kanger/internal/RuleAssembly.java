package org.kanger.internal;

import java.util.List;
import org.kanger.Mind;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.primitives.ArgumentsList;
import org.kanger.units.Domain;
import org.kanger.units.Rule;
import org.kanger.units.TVariable;
import org.kanger.units.Term;

/** Native construction operations shared by compilation and semantic injection. */
public final class RuleAssembly {
    private RuleAssembly() {}

    public static Rule start(Mind mind, String origin) throws Exception {
        Rule rule = new Rule(mind);
        mind.getRules().register(rule);
        rule.setOrigin(mind.getTerms().add(origin));
        return rule;
    }

    public static TVariable universal(Mind mind, Rule rule, ITerm name) throws Exception {
        TVariable variable = mind.getTVars().createTVar(rule, name);
        rule.setSubstitutable(true);
        return variable;
    }

    public static Term existential(Mind mind, Rule rule, ITerm name, List<TVariable> scope) throws Exception {
        Term declaration = (Term) mind.getTerms().createCVar(rule, name, null);
        if (CompiledCVarScope.supported(mind)) CompiledCVarScope.record(declaration, scope);
        rule.setAbstractive(true);
        return declaration;
    }

    public static Domain literal(Mind mind, Rule rule, ITerm name, boolean positive,
                                 ArgumentsList arguments) throws Exception {
        return mind.getDomains().add(mind.getPredicates().add(name, arguments.size()),
                positive, arguments, rule);
    }

    /** Applies the existing native registration and expansion rules. */
    public static Rule register(Mind mind, Rule candidate, boolean query, boolean compiler) throws Exception {
        Rule registered = (Rule) mind.getRules().add(candidate, !query);
        if (registered.getId() == candidate.getId()) {
            registered.setQuery(query);
            mind.getRules().expand(registered);
        } else if (compiler) {
            boolean restored = registered.isRestored(mind);
            if (restored) mind.getRules().expand(registered);
            registered.setSecond(candidate.isSecond() && !restored);
        }
        return registered;
    }
}
