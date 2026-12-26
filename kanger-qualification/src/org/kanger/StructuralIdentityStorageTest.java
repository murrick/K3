package org.kanger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kanger.interfaces.IRule;
import org.kanger.units.Rule;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class StructuralIdentityStorageTest {
    @Test
    void nativeLookupAndStructuralDedupSurviveCommitRollbackAndReopen(@TempDir Path home) throws Exception {
        User user = new User();
        user.setDatabaseDir(home.toString() + "/");
        new org.kanger.storage.dumb2.DB().init(user);
        Mind root = new Mind(user);
        user.setCurrentMind(root);
        Mind mind = (Mind) root.useStorage("structural");
        try {
            compile(mind, "!@x rel(x) -> alive(x); !rel(7); !$u $v some(v,n,q,u);");
            Rule original = byOrigin(mind, "!$u $v some(v,n,q,u);");
            long originalId = original.getId();
            int structure = original.getHash();
            int index = original.getIndexHash();
            assertNotEquals(index, structure);
            int count = mind.getRules().size();
            compile(mind, "!$a $b some(b,n,q,a);");
            assertEquals(count, mind.getRules().size());

            Mind rolledBack = Mind.ephemeralChild(mind);
            compile(rolledBack, "!@x @y (rel(x) && alive(y)) -> separate(x,y);");
            mind.discardEphemeral(rolledBack);

            Mind transaction = new Mind(mind);
            compile(transaction, "!@x (rel(x) && alive(x)) -> joined(x);");
            assertTrue(mind.commit(transaction));
            user.setCurrentMind(mind);
            assertEquals(Boolean.TRUE, mind.query("?joined(7);"));
            mind.pack();

            mind = (Mind) mind.closeStorage();
            user.setCurrentMind(mind);
            mind = (Mind) mind.useStorage("structural");
            user.setCurrentMind(mind);
            assertEquals(Boolean.TRUE, mind.query("?joined(7);"));
            assertNull(mind.query("?separate(7,7);"));
            Rule reopened = (Rule) mind.getRules().get(originalId);
            assertEquals(structure, reopened.getHash());
            assertEquals(index, reopened.getIndexHash());
            count = mind.getRules().size();
            compile(mind, "!$m $k some(k,n,q,m);");
            assertEquals(count, mind.getRules().size());
            CanonicalCVarInstance.validateStoredGraph(mind);
        } finally {
            if (mind.isStorageUsed()) mind.closeStorage();
        }
    }

    private static Rule byOrigin(Mind mind, String origin) throws Exception {
        for (IRule rule : mind.getRules()) {
            if (!rule.isDeleted(mind) && origin.equals(rule.getOrigin())) return (Rule) rule;
        }
        throw new AssertionError("Missing canonical rule " + origin);
    }

    private static void compile(Mind mind, String source) throws Exception {
        ((User) mind.getUser()).setCurrentMind(mind);
        assertTrue(mind.compile(source, null, false));
    }
}
