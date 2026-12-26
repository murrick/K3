package org.kanger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.internal.CompiledCVarScope;
import org.kanger.primitives.Argument;
import org.kanger.primitives.ArgumentsList;
import org.kanger.units.Rule;
import org.kanger.units.Term;
import static org.junit.jupiter.api.Assertions.*;

class SentenceProjectionTest {
    private static final String ORIGIN = "!$u $v origin(u,u,v);";
    private static final String CHAIN = ORIGIN + "!@x @y origin(x,x,y)->tuple(x,x,y);"
            + "!@x @y tuple(x,x,y)->next(x,y);";
    @TempDir Path temp;

    @Test
    void localDeclarationsAndRegularDeduplication() throws Exception {
        Mind target = root("!padding(1);");
        List<Long> ids = inject(target, primary(ORIGIN));
        Rule owner = target.getRules().get(ids.get(0));
        checkPattern(target, owner, 0, 0, 1);
        assertEquals(Boolean.TRUE, target.query("?$x $y origin(x,x,y);"));
        int terms = target.getTerms().size();
        assertEquals(ids, inject(target, primary("!$s $t origin(s,s,t);")));
        assertEquals(terms, target.getTerms().size());

        Mind nativeTarget = root(ORIGIN);
        long canonical = named(nativeTarget, "origin").getId();
        assertEquals(Collections.singletonList(canonical), inject(nativeTarget, primary(ORIGIN)));
        assertEquals(1, nativeTarget.getRules().size());
        CanonicalCVarInstance.validateStoredGraph(target);
    }

    @Test
    void bindingAcrossDomainsAndQuantifierOrderSurvivesCheck() throws Exception {
        for (boolean shared : new boolean[]{true, false}) {
            Mind target = root("");
            inject(target, primary(shared ? "!$u (hit(u)&&out(u));" : "!$u hit(u); !$v out(v);"));
            assertEquals(shared ? Boolean.TRUE : null, target.query("?$x hit(x)&&out(x);"));
        }
        for (boolean shared : new boolean[]{true, false}) {
            Mind target = root("");
            long id = inject(target, primary(shared ? "!$u @a rel(a,u);" : "!@a $u rel(a,u);")).get(0);
            for (int pass = 0; pass < 2; pass++) {
                Rule owner = target.getRules().get(id);
                Term witness = (Term) arg(target, owner, 1);
                assertEquals(shared ? 0 : 1, CompiledCVarScope.read(witness, target).size());
                assertEquals(shared ? Boolean.TRUE : null, target.query("?$x rel(1,x)&&rel(2,x);"));
                assertTrue(target.queryCheck(false));
            }
        }
        Mind both = root("");
        List<Long> ids = inject(both, primary("!$u @a rel(a,u); !@b $v rel(b,v);"));
        assertNotEquals(ids.get(0), ids.get(1));
    }

    @Test
    void freshInferenceUsesLocalSupportAndRollsBackAtomically() throws Exception {
        List<SentenceProjection.Assertion> graph = primary(CHAIN);
        Mind target = root("!padding(1);");
        int terms = target.getTerms().size();
        try (TechnicalMindTransaction transaction = TechnicalMindTransaction.begin(target)) {
            List<Long> ids = inject(transaction.mind(), graph);
            verifyChain(transaction.mind(), ids);
            transaction.rollback();
        }
        assertEquals(1, target.getRules().size());
        assertEquals(terms, target.getTerms().size());
        assertEquals(0, target.pendingTransactionCount());
        assertNull(target.query("?$x $y next(x,y);"));
        List<Long> ids = inject(target, graph);
        verifyChain(target, ids);
        assertTrue(target.queryCheck(false));
        verifyChain(target, ids);

        Mind clash = root("!~a(1);");
        assertThrows(IllegalArgumentException.class, () -> inject(clash, primary("!b(1); !a(1);")));
        assertNull(clash.query("?b(1);"));
        assertEquals(0, clash.pendingTransactionCount());
    }

    @Test
    void completedAtomsAreIndependentPrimarySentences() throws Exception {
        List<SentenceProjection.Assertion> products = detach(CHAIN, "tuple", "next");
        Mind target = root("");
        List<Long> ids = checkCompleted(target, products);
        checkPattern(target, target.getRules().get(ids.get(0)), 0, 0, 1);
        checkPattern(target, target.getRules().get(ids.get(1)), 0, 1);
        assertNull(target.query("?$x origin(x,x,x);"));

        String source = "!@a $u rel(a,u); !@x rel(1,x)->hit(x); !@x rel(1,x)->out(x);"
                + "!@x rel(2,x)->other(x); !@x rel(1,x)->same(x,x);"
                + "!@x @y hit(x)&&other(y)->different(x,y); !@x rel(1,x)->mixed(7,x,x,red);";
        products = detach(source, "same", "different", "hit", "out", "mixed");
        Mind scoped = root("");
        ids = checkCompleted(scoped, products);
        checkPattern(scoped, scoped.getRules().get(ids.get(0)), 0, 0);
        checkPattern(scoped, scoped.getRules().get(ids.get(1)), 0, 1);
        assertNotEquals(arg(scoped, scoped.getRules().get(ids.get(2)), 0).getId(),
                arg(scoped, scoped.getRules().get(ids.get(3)), 0).getId());
        assertEquals(Boolean.TRUE, scoped.query("?$x hit(x);"));
        assertEquals(Boolean.TRUE, scoped.query("?$x out(x);"));
        assertNull(scoped.query("?$x hit(x)&&out(x);"));
        assertEquals(Boolean.TRUE, scoped.query("?$x mixed(7,x,x,red);"));
        assertNull(scoped.query("?$x mixed(8,x,x,red);"));
        assertNull(scoped.query("?mixed(7,7,7,red);"));
    }

    @Test
    void failedInjectionPreservesSiblingAndParentPresentation() throws Exception {
        Mind parent = root("!anchor(1); !~contradiction(1);");
        Rule anchor = named(parent, "anchor");
        assertEquals(Boolean.TRUE, parent.query("?$x anchor(x);"));
        int values = parent.getValues().size();
        int solutions = parent.getSolutions().size();
        List<SentenceProjection.Assertion> graph = detach(CHAIN, "tuple");
        Mind sibling = Mind.ephemeralChild(parent);
        try {
            long id = inject(sibling, graph).get(0);
            Mind failing = Mind.ephemeralChild(parent);
            try {
                assertThrows(IllegalArgumentException.class, () -> inject(failing,
                        primary("!stray(2); !contradiction(1);")));
                assertNull(failing.query("?stray(2);"));
            } finally {
                parent.discardEphemeral(failing);
            }
            checkPattern(sibling, sibling.getRules().get(id), 0, 0, 1);
            CanonicalCVarInstance.validateStoredGraph(sibling);
            assertThrows(IllegalArgumentException.class, () -> inject(parent,
                    primary("!stray(2); !contradiction(1);")));
        } finally {
            parent.discardEphemeral(sibling);
        }
        assertFalse(anchor.isSecond());
        assertEquals(2, parent.getRules().size());
        assertEquals(0, parent.pendingTransactionCount());
        assertEquals(values, parent.getValues().size());
        assertEquals(solutions, parent.getSolutions().size());
        assertEquals(Boolean.TRUE, parent.getQueryResult());
    }

    @Test
    void typedOrdinaryGraphSurvivesPackAndDumb2Reopen() throws Exception {
        List<SentenceProjection.Assertion> graph = new ArrayList<>();
        Mind source = root("");
        try (TechnicalMindTransaction transaction = TechnicalMindTransaction.begin(source)) {
            Mind active = transaction.mind();
            ITerm number = active.getTerms().add(7);
            ITerm string = active.getTerms().add("\"7\"");
            ITerm date = active.getTerms().add(new Date(1700000000000L));
            ITerm blob = active.getTerms().add(new byte[]{1, -3, 0});
            ITerm interval = active.getTerms().add(new ITerm[]{number, active.getTerms().add(8)});
            ArgumentsList members = new ArgumentsList();
            members.add(new Argument(interval));
            members.add(new Argument(string));
            ITerm set = active.getTerms().add(members);
            Object[] args = {number, string, date, blob, interval, set};
            assertEquals(Boolean.TRUE, active.query("!typed(?,?,?,?,?,?);", args, false));
            assertEquals(Boolean.TRUE, active.query("!~negative(?,?,?,?,?,?);", args, false));
            assertTrue(active.compile("!flag; !~negative_flag;", null, false));
            for (String p : Arrays.asList("typed", "negative", "flag", "negative_flag")) {
                graph.add(SentenceProjection.extract(active, named(active, p).getId()));
            }
            transaction.rollback();
        }
        graph.addAll(primary("!@a $u rel(a,u);"));
        graph.addAll(detach(CHAIN, "tuple"));

        User user = new User();
        user.setDatabaseDir(temp.toString());
        new org.kanger.storage.dumb2.DB().init(user);
        Mind root = new Mind(user);
        user.setCurrentMind(root);
        Mind target = (Mind) root.useStorage("X");
        user.setCurrentMind(target);
        List<Long> ids = inject(target, graph);
        target.pack();
        verifyStored(target, ids);
        root = (Mind) target.closeStorage();
        user.setCurrentMind(root);
        target = (Mind) root.useStorage("X");
        user.setCurrentMind(target);
        try {
            verifyStored(target, ids);
            assertEquals(ids, inject(target, graph));
            List<SentenceProjection.Assertion> reopened = new ArrayList<>();
            for (IRule r : target.getRules()) {
                if (ids.contains(r.getId())) reopened.add(SentenceProjection.extract(target, r.getId()));
            }
            assertEquals(ids.size(), reopened.size());
            Mind next = root("");
            inject(next, reopened);
            assertEquals(Boolean.TRUE, next.query("?$x $y tuple(x,x,y);"));
            assertNull(next.query("?$x rel(1,x)&&rel(2,x);"));
            CanonicalCVarInstance.validateStoredGraph(next);
            assertTrue(target.queryCheck(false));
            verifyStored(target, ids);
        } finally {
            target.closeStorage();
        }
    }

    @Test
    void rejectsExecutableArgumentsAndExternalWitnessDescriptors() throws Exception {
        Mind source = root("!@x f(x)->p(x+1);");
        Rule rule = (Rule) source.getRules().iterator().next();
        assertThrows(IllegalArgumentException.class, () -> SentenceProjection.extract(source, rule.getId()));
        Mind scoped = root("!@a $u rel(a,u); !@x rel(1,x)->hit(x);");
        ITerm witness = arg(scoped, named(scoped, "hit"), 0);
        ArgumentsList members = new ArgumentsList();
        members.add(new Argument(witness));
        members.add(new Argument(scoped.getTerms().add(5)));
        ITerm compound = scoped.getTerms().add(members);
        assertEquals(Boolean.TRUE, scoped.query("!packed(?);", new Object[]{compound}, false));
        assertThrows(IllegalArgumentException.class, () -> SentenceProjection.extract(scoped, named(scoped, "packed").getId()));
    }

    private static void verifyStored(Mind target, List<Long> ids) throws Exception {
        Rule ground = target.getRules().get(ids.get(0));
        String[] types = {"NUMERIC", "STRING", "DATE", "BLOB", "INTERVAL", "SET"};
        for (int i = 0; i < types.length; i++) {
            ITerm term = arg(target, ground, i);
            assertEquals(types[i], term.getType().name());
            assertMembers(target, term);
            assertTrue(SemanticTermSnapshot.capture(arg(target, target.getRules().get(ids.get(1)), i))
                    .semanticallyEquals(SemanticTermSnapshot.capture(term)));
        }
        assertFalse(target.getRules().get(ids.get(1)).getDomain().isAntc());
        assertEquals(0, target.getRules().get(ids.get(2)).getDomain().getRange());
        assertFalse(target.getRules().get(ids.get(3)).getDomain().isAntc());
        assertNull(target.query("?$x rel(1,x)&&rel(2,x);"));
        assertEquals(Boolean.TRUE, target.query("?$x $y tuple(x,x,y);"));
        checkPattern(target, target.getRules().get(ids.get(5)), 0, 0, 1);
        CanonicalCVarInstance.validateStoredGraph(target);
    }

    private static void assertMembers(Mind mind, ITerm term) throws Exception {
        assertNotNull(mind.getTerms().get(term.getId()));
        Object value = term.getValue();
        if (value instanceof ITerm) assertMembers(mind, (ITerm) value);
        if (value instanceof java.util.Collection) {
            for (Object member : (java.util.Collection<?>) value) assertMembers(mind, (ITerm) member);
        }
    }

    private static List<Long> checkCompleted(Mind target, List<SentenceProjection.Assertion> products) throws Exception {
        List<Long> ids = inject(target, products);
        for (int i = 0; i < 2; i++) assertTrue(target.queryCheck(false));
        assertEquals(ids, inject(target, products));
        for (IRule r : target.getRules()) {
            assertFalse(target.getRules().isGenerated(r));
            assertTrue(r.getCauses().isEmpty());
        }
        CanonicalCVarInstance.validateStoredGraph(target);
        return ids;
    }

    private static void verifyChain(Mind mind, List<Long> ids) throws Exception {
        assertEquals(Boolean.TRUE, mind.query("?$x $y next(x,y);"));
        Rule tuple = named(mind, "tuple");
        Rule next = named(mind, "next");
        verifyCause(mind, tuple, ids.get(1), ids.get(0));
        verifyCause(mind, next, ids.get(2), tuple.getId());
    }

    private static void verifyCause(Mind mind, Rule product, long owner, long donor) throws Exception {
        assertTrue(mind.getRules().isGenerated(product));
        assertEquals(1, product.getCauses().size());
        ICause cause = product.getCauses().iterator().next();
        assertEquals(owner, cause.getRule(mind).getId());
        assertEquals(donor, cause.getDonors(mind).get(0).getId());
    }

    private static void checkPattern(Mind mind, Rule owner, int... slots) throws Exception {
        List<Long> bindings = new ArrayList<>();
        for (int i = 0; i < slots.length; i++) {
            Term term = (Term) arg(mind, owner, i);
            assertTrue(term.isCVariable());
            assertNull(term.getParent(mind));
            assertEquals(owner.getId(), term.getRuleId());
            if (slots[i] == bindings.size()) {
                assertFalse(bindings.contains(term.getId()));
                bindings.add(term.getId());
            } else assertEquals(bindings.get(slots[i]).longValue(), term.getId());
        }
    }

    private static ITerm arg(Mind mind, Rule rule, int position) throws Exception {
        return rule.getDomain().getArguments().get(position).getValue(mind);
    }

    private static List<SentenceProjection.Assertion> primary(String code) throws Exception {
        return detach(code);
    }

    private static List<SentenceProjection.Assertion> detach(String code, String... products) throws Exception {
        Mind source = root("");
        List<SentenceProjection.Assertion> result = new ArrayList<>();
        try (TechnicalMindTransaction transaction = TechnicalMindTransaction.begin(source)) {
            Mind active = transaction.mind();
            assertTrue(active.compile(code, null, false));
            if (products.length == 0) {
                List<Rule> primaries = new ArrayList<>();
                for (IRule r : active.getRules()) if (!active.getRules().isGenerated(r)) primaries.add((Rule) r);
                primaries.sort(java.util.Comparator.comparingLong(Rule::getId));
                for (Rule rule : primaries) result.add(SentenceProjection.extract(active, rule.getId()));
            } else {
                for (String predicate : products) {
                    Rule generated = named(active, predicate);
                    assertTrue(active.getRules().isGenerated(generated));
                    assertFalse(generated.getCauses().isEmpty());
                    result.add(SentenceProjection.extract(active, generated.getId()));
                }
            }
            transaction.rollback();
        }
        assertEquals(0, source.getRules().size());
        return result;
    }

    private static List<Long> inject(Mind target, List<SentenceProjection.Assertion> graph) throws Exception {
        return SentenceProjection.inject(target, graph);
    }

    private static Rule named(Mind mind, String predicate) throws Exception {
        for (IRule r : mind.getRules()) {
            if (r.isStored() && !r.isDeleted(mind)
                    && ((Rule) r).getDomain().getPredicate(mind).getName(mind).equals(predicate)) return (Rule) r;
        }
        throw new AssertionError("Missing " + predicate);
    }

    private static Mind root(String source) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        if (!source.isEmpty()) assertTrue(mind.compile(source, null, false));
        return mind;
    }
}
