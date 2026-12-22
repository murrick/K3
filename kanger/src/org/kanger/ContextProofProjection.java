/*
 * MIT License
 * Copyright (c) 2026 Dmitry G. Quznetsov
 */
package org.kanger;

import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.internal.IContextFederation;
import org.kanger.primitives.Cause;
import org.kanger.primitives.Solve;
import org.kanger.units.Rule;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Projects the same native rule/donor provenance used by solution tree. */
public final class ContextProofProjection {
    private ContextProofProjection() { }
    public static IContextFederation.RuleRow solution(Mind mind, IRule rule) throws Exception {
        return solution(mind, rule, null, null);
    }
    public static IContextFederation.RuleRow solution(Mind mind, IRule rule,
            IContextFederation.Revision source, String query) throws Exception {
        Set<IRule> path = Collections.newSetFromMap(new IdentityHashMap<IRule,Boolean>());
        return new IContextFederation.RuleRow(rule.getId(), ((Rule) rule).toString(mind),
                rule.isGenerated(), rule.getComment(), Collections.<List<String>>emptyList(), causes(mind, rule, path, source, query));
    }
    /** Semantic fact address; includes type and value, never foreign factory ids. */
    public static String factKey(IRule rule, Mind mind) throws Exception {
        if (!rule.isStored()) return null;
        List<SemanticTermSnapshot> values = new ArrayList<>();
        for (org.kanger.interfaces.IArgument argument : rule.getArguments()) {
            org.kanger.interfaces.ITerm value = argument.getValue(mind);
            if (value == null || value.isCVariable()) return null;
            values.add(SemanticTermSnapshot.capture(value));
        }
        return factKey(rule.getPredicate().getName(mind), rule.isAntc(), values);
    }
    public static String factKey(String predicate, boolean positive, List<SemanticTermSnapshot> arguments) {
        StringBuilder key = new StringBuilder(positive ? "+" : "-").append(predicate.length()).append(':').append(predicate);
        for (SemanticTermSnapshot argument : arguments) {
            String value = argument.materialize().toString();
            key.append('|').append(argument.getType()).append(':').append(value.length()).append(':').append(value);
        }
        return key.toString();
    }
    public static java.util.Map<String,List<IContextFederation.ProofCause>> captureFacts(Mind mind,
            IContextFederation.Revision source) throws Exception {
        java.util.Map<String,List<IContextFederation.ProofCause>> result = new java.util.LinkedHashMap<>();
        for (IRule rule : mind.getSolutions()) {
            String key = factKey(rule, mind);
            if (key == null) continue;
            IContextFederation.RuleRow row = solution(mind, rule);
            IContextFederation.ProofCause proof = new IContextFederation.ProofCause(row.id, row.statement,
                    null, "", false, row.causes, false, null, null,
                    mind.getCommuneName() == null ? source : null, mind.isContextConnectionLayer(),
                    mind.getCommuneName(), mind.getCommuneMembers());
            List<IContextFederation.ProofCause> proofs = result.get(key);
            if (proofs == null) { proofs = new ArrayList<>(); result.put(key, proofs); }
            proofs.add(proof);
        }
        return result;
    }
    private static List<IContextFederation.ProofCause> causes(Mind mind, IRule rule, Set<IRule> path,
            IContextFederation.Revision source, String query) throws Exception {
        List<IContextFederation.ProofCause> result = new ArrayList<>();
        String fact = factKey(rule, mind);
        if (fact != null) result.addAll(mind.getContextProofs(fact));
        result.addAll(mind.getContextRuleOrigins(((Rule) rule).getOrigin()));
        path.add(rule);
        try {
            for (ICause cause : rule.getCauses()) {
                IRule reason = cause.getRule(mind);
                List<IRule> donors = cause.getDonors(mind);
                if (donors.size() > 1) {
                    List<IContextFederation.ProofCause> group = new ArrayList<>();
                    for (IRule member : donors) {
                        boolean cycle = member != null && path.contains(member);
                        group.add(new IContextFederation.ProofCause(-1, "",
                                member == null ? null : member.getId(),
                                member == null ? "" : ((Rule) member).toString(mind), cycle,
                                member == null || cycle ? Collections.emptyList()
                                        : causes(mind, member, path, source, query),
                                false, null, null));
                    }
                    result.add(new IContextFederation.ProofCause(reason == null ? -1 : reason.getId(),
                            reason == null ? "" : ((Rule) reason).toString(mind), null, "", false, group,
                            false, null, null));
                    continue;
                }
                IRule donor = donors.isEmpty() ? null : donors.get(0);
                boolean cycle = donor != null && path.contains(donor);
                Solve legacy = ((Cause) cause).getDonor();
                String donorSource = legacy == null ? "" : legacy.toString(mind);
                boolean hypothesis = false;
                if (donor == null || donor.getCauses().isEmpty()) {
                    for (org.kanger.interfaces.IHypothesis assumption : mind.getHypothesis())
                        if (donorSource.equals(((org.kanger.primitives.Hypothesis) assumption).toString(mind)))
                            hypothesis = true;
                }
                IContextFederation.ProofCause nativeCause = new IContextFederation.ProofCause(reason == null ? -1 : reason.getId(),
                        reason == null ? "" : ((Rule) reason).toString(mind), donor == null ? null : donor.getId(),
                        donor == null ? donorSource : ((Rule) donor).toString(mind),
                        cycle, donor == null || cycle ? Collections.<IContextFederation.ProofCause>emptyList()
                                : causes(mind, donor, path, source, query), hypothesis,
                        hypothesis ? source : null, hypothesis ? query : null);
                List<IContextFederation.ProofCause> origins = reason == null ? Collections.emptyList()
                        : mind.getContextRuleOrigins(((Rule) reason).getOrigin());
                if (origins.isEmpty()) result.add(nativeCause);
                else for (IContextFederation.ProofCause origin : origins) {
                    // The joint factory's rule/donor ids are not member-local ids.
                    IContextFederation.ProofCause sourcedCause = new IContextFederation.ProofCause(
                            origin.ruleId, nativeCause.ruleStatement, null, nativeCause.donorStatement,
                            nativeCause.cycle, nativeCause.causes, nativeCause.hypothesis,
                            nativeCause.hypothesisSource, nativeCause.requiredFor);
                    result.add(new IContextFederation.ProofCause(origin.ruleId, origin.ruleStatement,
                            null, "", false, Collections.singletonList(sourcedCause), false, null, null,
                            origin.contextSource, origin.configuredByX));
                }
            }
            return result;
        } finally { path.remove(rule); }
    }
}
