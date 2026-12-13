/*
 * MIT License
 *
 * Copyright (c) 2026 Dmitry G. Quznetsov
 */
package org.kanger;

import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.storage.DB;
import org.kanger.udf.UDF;
import org.kanger.units.Domain;
import org.kanger.units.Rule;
import org.kanger.units.Term;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Focused regression gate for rule-scoped C-variable child identity and
 * generated-rule materialization convergence.
 */
public final class KangerCVarRuleScopeSafetyRunner {

    private KangerCVarRuleScopeSafetyRunner() {
    }

    public static void main(String[] args) {
        int exitCode = 1;
        try {
            Path home = Files.createTempDirectory("kanger-cvar-rule-scope-");
            System.setProperty("user.home", home.toAbsolutePath().toString());

            User user = (User) UserFactory.createUser("cvar-rule-scope", "cvar-rule-scope");
            new UDF().init(user);
            new DB().init(user);
            Mind mind = new Mind(user);

            verifyRuleScopedChildren(mind);
            verifyGeneratedMaterializationConvergence();
            verifyQueryProjectionIsolation();

            System.out.println("CVAR_RULE_SCOPE_PASS per-rule identity");
            System.out.println("CVAR_RULE_SCOPE_PASS selective unlink");
            System.out.println("CVAR_RULE_SCOPE_PASS generated materialization convergence");
            System.out.println("CVAR_RULE_SCOPE_PASS transient witness exclusion from Values");
            System.out.println("CVAR_RULE_SCOPE_PASS query projection isolation");
            System.out.println("CVAR_RULE_SCOPE_OK");
            exitCode = 0;
        } catch (Throwable error) {
            error.printStackTrace(System.err);
        }
        System.exit(exitCode);
    }

    private static void verifyRuleScopedChildren(Mind mind) throws Exception {
        IRule sourceRule = rule(1001L);
        IRule targetRuleA = rule(2001L);
        IRule targetRuleB = rule(2002L);
        ITerm name = mind.getTerms().add("scope-variable");

        Term parent = (Term) mind.getTerms().createCVar(sourceRule, name, null);
        Term childA = (Term) mind.getTerms().createCVar(targetRuleA, name, parent);

        require(parent.getChild(mind, targetRuleA.getId()) == childA,
                "target Rule A must resolve its own child");
        require(parent.getChild(mind, targetRuleB.getId()) == null,
                "target Rule B must not alias Rule A before its child exists");

        Term childB = (Term) mind.getTerms().createCVar(targetRuleB, name, parent);

        require(parent.getChild(mind, targetRuleA.getId()) == childA,
                "Rule A child must survive creation of Rule B child");
        require(parent.getChild(mind, targetRuleB.getId()) == childB,
                "Rule B must resolve a distinct child");
        require(childA != childB && childA.getId() != childB.getId(),
                "different Rule scopes must have different child identities");
        require(childA.getParent(mind) == parent && childB.getParent(mind) == parent,
                "both children must retain the same source parent");
        require(childA.getRuleId() == targetRuleA.getId(),
                "Rule A id must be stored on child A");
        require(childB.getRuleId() == targetRuleB.getId(),
                "Rule B id must be stored on child B");

        mind.unlinkCVar(childA);
        require(parent.getChild(mind, targetRuleA.getId()) == null,
                "unlinking child A must remove only Rule A projection");
        require(parent.getChild(mind, targetRuleB.getId()) == childB,
                "unlinking child A must preserve Rule B projection");
        require(childB.getParent(mind) == parent,
                "surviving child must retain its reverse parent edge");

        mind.unlinkCVar(parent);
        require(parent.getChild(mind, targetRuleB.getId()) == null,
                "unlinking parent must remove all remaining projections");
        require(childB.getParent(mind) == null,
                "unlinking parent must remove reverse child edges");
    }

    private static void verifyGeneratedMaterializationConvergence() throws Exception {
        String suffix = Long.toString(System.nanoTime());
        User user = (User) UserFactory.createUser("cvar-materialization-" + suffix,
                "cvar-materialization-" + suffix);
        new UDF().init(user);
        new DB().init(user);
        Mind mind = (Mind) new Mind(user).clearWorkspace();

        require(mind.compile("!@x $y rel(x,y);"
                + "!@z rel(1,z) -> left(z);"
                + "!@z rel(1,z) -> right(z);"
                + "!@z rel(2,z) -> other(z);"), "scoped witness fixture rejected");

        ClosureSnapshot baseline = ClosureSnapshot.capture(mind);
        require(baseline.abstractRuleIds.size() == 3,
                "fixture must produce three abstract generated statements");
        require(baseline.abstractTermIds.size() == 2,
                "two resolved environments must produce two canonical witnesses");
        require(baseline.witnesses.get("left(1)") != null
                        && baseline.witnesses.get("left(1)").equals(baseline.witnesses.get("right(1)")),
                "left and right must preserve the same witness across accepting Rules");
        require(baseline.witnesses.get("other(1)") != null
                        && !baseline.witnesses.get("left(1)").equals(baseline.witnesses.get("other(1)")),
                "a different resolved environment must preserve a distinct technical identity");
        require(Boolean.TRUE.equals(mind.query("?$z left(z) && right(z);", null, false)),
                "shared witness must support a join");
        require(mind.getValues().isEmpty(), "canonical witness must not escape into Values");
        require(mind.query("?$z left(z) && other(z);", null, false) == null,
                "different environments must not establish a common witness");

        for (int cycle = 1; cycle <= 4; ++cycle) {
            require(Boolean.TRUE.equals(mind.query("?", null, false)),
                    "bare qualification must remain valid at cycle " + cycle);
            ClosureSnapshot current = ClosureSnapshot.capture(mind);
            require(current.generatedCount == baseline.generatedCount,
                    "generated closure grew at qualification cycle " + cycle);
            require(current.abstractRuleIds.equals(baseline.abstractRuleIds),
                    "abstract generated Rule identities changed at qualification cycle " + cycle);
            require(current.abstractTermIds.equals(baseline.abstractTermIds),
                    "durable existential witness identities changed at qualification cycle " + cycle);
            require(current.witnesses.equals(baseline.witnesses),
                    "witness association changed at qualification cycle " + cycle);
        }

        mind = (Mind) mind.clearWorkspace();
        require(mind.compile("!@x $y parent(y,x);"
                + "!@x ~parent(x,x);"
                + "!@x (male(x) || female(x)) && ~(male(x) && female(x));"
                + "!@x @y father(x,y) -> male(x), parent(x,y);"
                + "!@x @y mother(x,y) -> female(x), parent(x,y);"
                + "!mother(Mary,Sarah);"
                + "!mother(Alice,Bob);"), "historical Values fixture rejected");

        require(Boolean.TRUE.equals(mind.query("?$x parent(x,Sarah);", null, false)),
                "parent query must be true");
        List<ITerm> parentValues = mind.getValues().getValues("x");
        require(parentValues.size() == 1,
                "transient existential witness must not be exported as an additional Value");
        require(!parentValues.get(0).isCVariable()
                        && "Mary".equals(String.valueOf(parentValues.get(0).getValue())),
                "only the concrete parent Mary must be exported from the fixture");

    }

    private static void verifyQueryProjectionIsolation() throws Exception {
        String suffix = Long.toString(System.nanoTime());
        User user = (User) UserFactory.createUser("cvar-query-projection-" + suffix,
                "cvar-query-projection-" + suffix);
        new UDF().init(user);
        new DB().init(user);
        Mind mind = (Mind) new Mind(user).clearWorkspace();

        require(mind.compile("!@x ~a(x,x);"), "abstract prohibition fixture rejected");
        require(Boolean.FALSE.equals(mind.query("?$x a(x,x);", null, false)),
                "universal prohibition must refute an abstract witness");
        require(Boolean.TRUE.equals(mind.query("?@x ~a(x,x);", null, false)),
                "universal prohibition must prove its quantified query");
        mind = (Mind) mind.clearWorkspace();
        require(mind.compile("!$y witness(John,y);"), "existential fixture rejected");
        require(Boolean.TRUE.equals(mind.query("?$x witness(John,x);", null, false)),
                "stored existential witness must prove existential query");
        require(mind.getValues().isEmpty(), "abstract witness must not escape into Values");
        mind = (Mind) mind.clearWorkspace();
        mind.compile("!@x ~a(x,x); !@x @y b(x,y) -> a(x,y);");
        require(Boolean.FALSE.equals(mind.query("?$x b(x,x);", null, false)),
                "CHECKFALSE must preserve transient C-variable projections");

        mind = (Mind) mind.clearWorkspace();
        mind.compile("!@x $y a(y,x); !@x @y a(x,y) -> b(x,y);");
        require(Boolean.TRUE.equals(mind.query("?$x b(x,A);", null, false)),
                "CHECKTRUE must preserve transient C-variable projections");

        mind = (Mind) mind.clearWorkspace();
        mind.compile("!@x (a(x) || b(x)) && ~(a(x) && b(x)); !a(nnn);");
        require(Boolean.FALSE.equals(mind.query("?$x a(x) && b(x);", null, false)),
                "existential XOR query must remain false");
    }

    private static IRule rule(final long id) {
        InvocationHandler handler = new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                if ("getId".equals(method.getName())) {
                    return id;
                }
                if ("toString".equals(method.getName())) {
                    return "Rule(" + id + ")";
                }
                if ("hashCode".equals(method.getName())) {
                    return Long.valueOf(id).hashCode();
                }
                if ("equals".equals(method.getName())) {
                    return proxy == args[0];
                }
                throw new UnsupportedOperationException(method.getName());
            }
        };
        return (IRule) Proxy.newProxyInstance(
                IRule.class.getClassLoader(),
                new Class<?>[]{IRule.class},
                handler);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class ClosureSnapshot {
        private final int generatedCount;
        private final Set<Long> abstractRuleIds;
        private final Set<Long> abstractTermIds;
        private final Map<String, Long> witnesses;

        private ClosureSnapshot(int generatedCount,
                                Set<Long> abstractRuleIds,
                                Set<Long> abstractTermIds, Map<String, Long> witnesses) {
            this.generatedCount = generatedCount;
            this.abstractRuleIds = abstractRuleIds;
            this.abstractTermIds = abstractTermIds;
            this.witnesses = witnesses;
        }

        private static ClosureSnapshot capture(Mind mind) throws Exception {
            int generated = 0;
            Set<Long> abstractRules = new HashSet<>();
            Set<Long> abstractTerms = new HashSet<>();
            Map<String, Long> witnesses = new HashMap<>();

            for (IRule candidate : mind.getRules()) {
                Rule rule = (Rule) candidate;
                if (rule.isDeleted(mind) || !rule.isGenerated()) {
                    continue;
                }
                ++generated;
                for (java.util.List<Domain> branch : rule.getTree()) {
                    for (Domain domain : branch) {
                        for (IArgument argument : domain.getArguments()) {
                            if (argument.isEmpty(mind)) {
                                continue;
                            }
                            ITerm value = argument.getValue(mind);
                            if (value == null || !value.isCVariable()) {
                                continue;
                            }
                            Term term = (Term) value;
                            String raw = String.valueOf(term.getValue());
                            require(!raw.startsWith("*"),
                                    "generated Rule retains transient C-variable child: " + rule);
                            require(term.getParent(mind) == null,
                                    "durable generated C-variable must be a root: " + rule);
                            require(CanonicalCVarInstance.isCarrier(term),
                                    "generated dependency must use a canonical instance: " + rule);
                            List<?> key = (List<?>) term.getValue();
                            require(key.size() == 2, "one resolved environment slot is required");
                            Term declaration = mind.getTerms().get((Long) key.get(0));
                            require(declaration != null && declaration.isCVariable()
                                            && !CanonicalCVarInstance.isCarrier(declaration)
                                            && declaration.getRuleId() == term.getRuleId()
                                            && !mind.getRules().get(term.getRuleId()).isGenerated(),
                                    "canonical instance must name its primary declaration: " + rule);
                            Term input = mind.getTerms().get((Long) key.get(1));
                            String predicate = domain.getPredicate(mind).toString(mind);
                            int expected = predicate.equals("other(1)") ? 2 : 1;
                            require(input != null && !input.isCVariable()
                                            && input.getValue() instanceof Number
                                            && ((Number) input.getValue()).doubleValue() == expected,
                                    "canonical instance must preserve the resolved environment: " + rule);
                            witnesses.put(predicate, term.getId());
                            abstractRules.add(rule.getId());
                            abstractTerms.add(term.getId());
                        }
                    }
                }
            }
            return new ClosureSnapshot(generated, abstractRules, abstractTerms, witnesses);
        }
    }
}
