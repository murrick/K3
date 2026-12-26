package org.kanger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kanger.interfaces.IRule;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TransactionalRuleStatusTest {
    private static final String ATOM = "!a(1);";
    private static final String COMPOUND = "!a(1)&&b(1);";

    @TempDir Path home;

    private Mind root(User user) throws Exception {
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private Mind child(Mind parent) throws Exception {
        Mind mind = new Mind(parent);
        ((User) parent.getUser()).setCurrentMind(mind);
        return mind;
    }

    private void rollback(Mind parent, Mind child) throws Exception {
        parent.release(child);
        ((User) parent.getUser()).setCurrentMind(parent);
    }

    private void commit(Mind parent, Mind child) throws Exception {
        assertTrue(parent.commit(child));
        ((User) parent.getUser()).setCurrentMind(parent);
    }

    private IRule rule(Mind mind, long id, boolean deleted, boolean generated) throws Exception {
        IRule rule = mind.getRules().get(id);
        assertNotNull(rule);
        assertEquals(id, rule.getId());
        assertEquals(deleted, rule.isDeleted(mind));
        assertEquals(generated, mind.getRules().isGenerated(rule));
        assertEquals(generated, rule.isGenerated());
        return rule;
    }

    private void remove(Mind mind, long id) throws Exception {
        assertEquals(Boolean.TRUE, mind.query("-rule(" + id + ");"));
    }

    private void rebuildAsProduction(Mind mind) throws Exception {
        remove(mind, 0);
        rule(mind, 0, true, false);
        assertEquals(Boolean.TRUE, mind.query("?"));
        rule(mind, 0, false, true);
        assertEquals(Boolean.TRUE, mind.query("?a(1);"));
    }

    @Test
    void structuralRegistrationPreservesActivePrimaryAndRevivesDeletedPrimaryAsGenerated() throws Exception {
        Mind root = root(new User());
        assertTrue(root.compile(ATOM));
        Mind child = child(root);
        org.kanger.units.Rule original = child.getRules().get(0);
        org.kanger.units.Rule candidate = original.copyInferenceView(child, true);
        child.getRules().register(candidate);
        assertEquals(0, child.getRules().add(candidate).getId());
        rule(child, 0, false, false);

        remove(child, 0);
        candidate = original.copyInferenceView(child, true);
        child.getRules().register(candidate);
        assertEquals(0, child.getRules().add(candidate).getId());
        rule(child, 0, false, true);
        rule(root, 0, false, false);
        rollback(root, child);
    }

    @Test
    void scopedStatusInheritsAndSettlesWithoutChangingSiblingOrId() throws Exception {
        Mind root = root(new User());
        assertTrue(root.compile(ATOM + COMPOUND));
        IRule original = rule(root, 0, false, false);
        Mind left = child(root);
        rebuildAsProduction(left);
        IRule derived = rule(left, 0, false, true);
        Mind right = child(root);
        rule(right, 0, false, false);
        assertFalse(right.getRules().isGenerated(derived));
        assertTrue(left.getRules().isGenerated(original));
        rollback(root, right);

        Mind nested = child(left);
        rule(nested, 0, false, true);
        assertTrue(nested.compile(ATOM));
        rule(nested, 0, false, false);
        rollback(left, nested);
        rule(left, 0, false, true);

        nested = child(left);
        assertTrue(nested.compile(ATOM));
        commit(left, nested);
        rule(left, 0, false, false);
        remove(left, 1);
        assertEquals(Boolean.TRUE, left.query("?a(1);"));
        rule(left, 0, false, false);
        rollback(root, left);
        rule(root, 0, false, false);
        rule(root, 1, false, false);
    }

    @Test
    void promotionThroughNestedCommitSurvivesPackAndLastSupportRemoval() throws Exception {
        Mind root = root(new User());
        assertTrue(root.compile(COMPOUND));
        IRule projection = rule(root, 1, false, true);
        Mind outer = child(root);
        Mind nested = child(outer);
        assertTrue(nested.compile(ATOM));
        commit(outer, nested);
        rule(outer, 1, false, false);
        assertTrue(root.getRules().isGenerated(projection));
        commit(root, outer);
        rule(root, 1, false, false);
        remove(root, 0);
        assertEquals(Boolean.TRUE, root.query("?"));
        assertEquals(Boolean.TRUE, root.query("?a(1);"));
        rule(root, 1, false, false);
    }

    @Test
    void demotionIsPublishedAndReopenedWithSameIdUntilSupportIsWithdrawn() throws Exception {
        User user = new User();
        user.setDatabaseDir(home.toString());
        org.kanger.storage.dumb2.DB data = new org.kanger.storage.dumb2.DB();
        data.init(user);
        Mind mind = root(user);
        try {
            mind = (Mind) mind.useStorage("query");
            user.setCurrentMind(mind);
            assertTrue(mind.compile(ATOM + COMPOUND));
            Mind outer = child(mind);
            Mind nested = child(outer);
            rebuildAsProduction(nested);
            commit(outer, nested);
            rule(outer, 0, false, true);
            rule(mind, 0, false, false);
            commit(mind, outer);

            mind = (Mind) mind.closeStorage();
            user.setCurrentMind(mind);
            mind = (Mind) mind.useStorage("query");
            user.setCurrentMind(mind);
            rule(mind, 0, false, true);
            for (int i = 0; i < 2; i++) {
                assertEquals(Boolean.TRUE, mind.query("?"));
                rule(mind, 0, false, true);
            }
            remove(mind, 1);
            assertNull(mind.query("?a(1);"));

            mind = (Mind) mind.closeStorage();
            user.setCurrentMind(mind);
            mind = (Mind) mind.useStorage("query");
            user.setCurrentMind(mind);
            assertNull(mind.query("?a(1);"));
        } finally {
            if (!data.isClosed()) user.setCurrentMind(mind.closeStorage());
        }
    }

    @Test
    void explicitPromotionClearsDerivedCauseAndPersistsAcrossReopen() throws Exception {
        User user = new User();
        user.setDatabaseDir(home.toString());
        org.kanger.storage.dumb2.DB data = new org.kanger.storage.dumb2.DB();
        data.init(user);
        Mind mind = root(user);
        try {
            mind = (Mind) mind.useStorage("promotion");
            user.setCurrentMind(mind);
            assertTrue(mind.compile("!@x s(x)->a(x); !s(1);"));
            long id = 2L;
            assertEquals(1, rule(mind, id, false, true).getCauses().size());
            Mind operation = child(mind);
            assertTrue(operation.compile(ATOM));
            assertTrue(rule(operation, id, false, false).getCauses().isEmpty());
            assertEquals(1, rule(mind, id, false, true).getCauses().size());
            commit(mind, operation);
            mind = (Mind) mind.closeStorage();
            user.setCurrentMind(mind);
            mind = (Mind) mind.useStorage("promotion");
            user.setCurrentMind(mind);
            assertTrue(rule(mind, id, false, false).getCauses().isEmpty());
            assertEquals(Boolean.TRUE, mind.query("-s(1);"));
            assertEquals(Boolean.TRUE, mind.query("?"));
            assertEquals(Boolean.TRUE, mind.query("?a(1);"));
            rule(mind, id, false, false);
        } finally {
            if (!data.isClosed()) user.setCurrentMind(mind.closeStorage());
        }
    }

    @Test
    void repeatedCheckRetainsLiveAlternativeSupports() throws Exception {
        Mind mind = root(new User());
        assertTrue(mind.compile("!@x a(x)->p(x); !@x b(x)->p(x); !a(1); !b(1);"));
        IRule production = null;
        for (IRule r : mind.getRules()) if (r.isGenerated() && r.getOrigin().startsWith("!p(")) production = r;
        assertNotNull(production);
        long id = production.getId();
        for (int i = 0; i < 3; i++) {
            assertEquals(2, rule(mind, id, false, true).getCauses().size());
            assertEquals(Boolean.TRUE, mind.query("?"));
        }
        assertEquals(Boolean.TRUE, mind.query("-a(1);"));
        assertEquals(1, rule(mind, id, false, true).getCauses().size());
        assertEquals(Boolean.TRUE, mind.query("-b(1);"));
        assertNull(mind.query("?p(1);"));
    }
}
