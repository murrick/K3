package org.kanger.storage.dumb2;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kanger.Mind;
import org.kanger.User;
import org.kanger.CanonicalCommandProcessor;
import org.kanger.command.CommandParser;
import org.kanger.enums.StorageLifecycleErrorCode;
import org.kanger.exception.StorageLifecycleException;
import org.kanger.interfaces.ITerm;
import org.kanger.interfaces.internal.IBase;
import org.kanger.interfaces.internal.IStep;
import org.kanger.units.Term;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ContextWitnessPersistenceTest {
    private static final String SOURCE = "!@a $u @b rel(a,u,b); !@a $v @b outer(a,v,b);";
    private static final String HIT = "!@u rel(1,u,1) -> hit(u);";
    private static final String NESTED = "!@u @v hit(u)&&outer(u,v,1)->nested(v);";
    @TempDir Path directory;

    private User user;
    private DB data;

    private Mind open() throws Exception {
        user = new User();
        user.setDatabaseDir(directory.toString());
        data = new DB();
        data.init(user);
        Mind root = new Mind(user);
        user.setCurrentMind(root);
        Mind opened = (Mind) root.useStorage("X");
        user.setCurrentMind(opened);
        return opened;
    }

    private Mind current() {
        return (Mind) user.getCurrentMind();
    }

    private void close() throws Exception {
        if (data != null && !data.isClosed()) user.setCurrentMind(current().closeStorage());
    }

    private void command(String input) throws Exception {
        assertTrue(new CanonicalCommandProcessor().execute(new CommandParser().parse(input), user).isSuccess());
    }

    private static final class References extends Term {
        static boolean instance(ITerm term) { return hasInstanceKey(term); }
        static void set(Term term, long declaration, List<Long> inputs) {
            restoreInstanceReferences(term, declaration, inputs);
        }
    }

    private static Map<Long, List<?>> witnesses(Mind mind) {
        Map<Long, List<?>> result = new LinkedHashMap<>();
        for (ITerm value : mind.getTerms()) {
            if (References.instance(value)) result.put(value.getId(), new ArrayList<>((List<?>) value.getValue()));
        }
        return result;
    }

    @Test
    void repeatedCheckPreservesDependentProductionsAndGraph() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + HIT + NESTED + "!@v nested(v) -> after(v);"));
            long revision = data.getRevision();
            Map<Long, List<?>> before = witnesses(mind);
            assertEquals(2, before.size());

            for (int cycle = 0; cycle < 3; cycle++) {
                assertEquals(Boolean.TRUE, mind.query("?"));
                assertEquals(Boolean.TRUE, mind.query("?$u hit(u);"));
                assertEquals(Boolean.TRUE, mind.query("?$v nested(v) && after(v);"));
                assertTrue(mind.getValues().isEmpty());
                assertEquals(before, witnesses(mind));
                assertEquals(revision, data.getRevision());
            }

            close();
            mind = open();
            assertEquals(before, witnesses(mind));
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v) && after(v);"));
        } finally {
            close();
        }
    }

    @Test
    void nestedIdentityAndLogicalComparisonSurviveReopenReindexAndPack() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE));
            assertTrue(mind.compile(HIT));
            Map<Long, List<?>> first = witnesses(mind);
            assertEquals(1, first.size());
            long revision = data.getRevision();
            close();

            mind = open();
            assertEquals(revision, data.getRevision());
            assertEquals(first, witnesses(mind));
            assertTrue(mind.compile(NESTED));
            assertTrue(mind.compile("!@v nested(v)->after(v);"));
            Map<Long, List<?>> nested = witnesses(mind);
            assertEquals(2, nested.size());
            long firstId = first.keySet().iterator().next();
            assertTrue(nested.entrySet().stream().anyMatch(row -> row.getKey() != firstId
                    && row.getValue().get(1).equals(firstId)));
            revision = data.getRevision();
            close();

            mind = open();
            assertEquals(revision, data.getRevision());
            assertEquals(nested, witnesses(mind));
            assertTrue(mind.compile("!@u @v hit(u)&&outer(u,v,2)->right(v); !@u rel(2,u,1)->independent(u);"));
            assertTrue(mind.compile("!@u @v after(u)&&right(v)&&(u=v)->eqcase(1);"
                    + "!@u @v after(u)&&right(v)&&~(u!=v)->notequalneg(1);"
                    + "!@u @v after(u)&&right(v)&&(u!=v)->badne(1);"
                    + "!@u @v hit(u)&&independent(v)&&(u!=v)->unsupportedne(1);"
                    + "!@u @v hit(u)&&independent(v)&&~(u=v)->unsupportedneg(1);"
                    + "!@u hit(u)&&independent(u)->badjoin(1);"));
            assertEquals(Boolean.TRUE, mind.query("?eqcase(1);"));
            assertEquals(Boolean.TRUE, mind.query("?notequalneg(1);"));
            for (String p : Arrays.asList("badne", "unsupportedne", "unsupportedneg", "badjoin"))
                assertNull(mind.query("?" + p + "(1);"));
            Map<Long, List<?>> settled = witnesses(mind);
            assertEquals(3, settled.size());
            assertTrue(mind.compile(HIT));
            assertEquals(settled, witnesses(mind));
            mind.pack();
            assertEquals(settled, witnesses(mind));
            revision = data.getRevision();
            mind = (Mind) mind.reindexStorage("X");
            assertEquals(revision, data.getRevision());
            assertEquals(settled, witnesses(mind));
            assertEquals(Boolean.TRUE, mind.query("?eqcase(1);"));
        } finally {
            close();
        }
    }

    @Test
    void rollbackAndOrphanPublicationPreservePublishedGraph() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + HIT));
            Map<Long, List<?>> original = witnesses(mind);
            assertEquals(1, original.size());
            long revision = data.getRevision();
            command("transaction start");
            assertTrue(current().compile(NESTED));
            assertEquals(2, witnesses(current()).size());
            command("transaction start");
            assertTrue(current().compile("!@v nested(v) -> temporary(v);"));
            command("commit");
            assertEquals(revision, data.getRevision());
            command("transaction rollback");
            assertEquals(original, witnesses(current()));
            assertNull(current().query("?$v temporary(v);"));
            close();

            Path location = directory.resolve("X");
            Path orphan = ContextStore.generationPath(location, revision + 1);
            Files.createDirectories(orphan);
            Path poison = Files.write(orphan.resolve("poison"), new byte[]{1, 2, 3});
            mind = open();
            assertEquals(revision, data.getRevision());
            assertEquals(original, witnesses(mind));
            assertTrue(mind.compile(NESTED));
            assertFalse(Files.exists(poison));
            assertEquals(revision + 1, data.getRevision());
            close();
            mind = open();
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v);"));
            assertEquals(2, witnesses(mind).size());
        } finally {
            close();
        }
    }

    @Test
    void explicitPublicationRebuildsProductionsFromTheReplayedAssertions() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + HIT));
            Map<Long, List<?>> original = witnesses(mind);
            long revision = data.getRevision();
            command("transaction start");
            assertTrue(current().compile(NESTED));
            assertEquals(2, witnesses(current()).size());
            user.setCurrentMind(data.publishContext(current(), "Publish nested witness"));
            assertEquals(revision + 1, data.getRevision());
            assertEquals(Boolean.TRUE, current().query("?$v nested(v);"));
            assertEquals(2, witnesses(current()).size());
            assertTrue(witnesses(current()).entrySet().containsAll(original.entrySet()));
            close();
            mind = open();
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v);"));
            assertEquals(2, witnesses(mind).size());
        } finally {
            close();
        }
    }

    @Test
    void packCollectsAnUnreachableWitnessGraphAfterDeletingItsSupport() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + "!gate(1);"
                    + "!@u rel(1,u,1) && gate(1) -> hit(u);" + NESTED));
            assertEquals(2, witnesses(mind).size());
            assertEquals(Boolean.TRUE, mind.query("-gate(1);"));
            assertNull(mind.query("?$v nested(v);"));
            assertEquals(0, witnesses(mind).size());
            close();
            mind = open();
            assertEquals(0, witnesses(mind).size());
            assertTrue(mind.compile("!gate(1);"));
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v);"));
            assertEquals(2, witnesses(mind).size());
        } finally {
            close();
        }
    }

    @Test
    void publicationOfARetractionDoesNotPreserveUnsupportedWitnesses() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + "!gate(1);"
                    + "!@u rel(1,u,1) && gate(1) -> hit(u);" + NESTED));
            assertEquals(2, witnesses(mind).size());
            long revision = data.getRevision();
            command("transaction start");
            assertEquals(Boolean.TRUE, current().query("-gate(1);"));
            user.setCurrentMind(data.publishContext(current(), "Retract supporting fact"));
            assertEquals(revision + 1, data.getRevision());
            assertEquals(0, witnesses(current()).size());
            assertNull(current().query("?$v nested(v);"));
        } finally {
            close();
        }
    }

    @Test
    void seededAssertionRestoresProductionAfterReopenAndRejectsCollision() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE
                    + "!@u rel(1,u,1) && gate(1) -> hit(u);" + NESTED));
            assertEquals(Boolean.TRUE, mind.query("!gate(1);"));
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v);"));
            assertEquals(Boolean.TRUE, mind.query("-gate(1);"));
            close();

            mind = open();
            assertNull(mind.query("?$v nested(v);"));
            assertEquals(Boolean.TRUE, mind.query("!gate(2);"));
            assertNull(mind.query("?$v nested(v);"));
            assertEquals(Boolean.TRUE, mind.query("!gate(1);"));
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v);"));

            assertTrue(mind.compile("!@u rel(1,u,1) && guard(1) -> forbidden(1); !~forbidden(1);"));
            long revision = data.getRevision();
            assertNull(mind.query("!guard(1);"));
            assertEquals(revision, data.getRevision());
            assertNull(mind.query("?guard(1);"));
            assertEquals(Boolean.FALSE, mind.query("?forbidden(1);"));
            assertEquals(Boolean.TRUE, mind.query("?$v nested(v);"));
        } finally {
            close();
        }
    }

    @Test
    void unknownContextFormatIsRejectedWithoutReplacingThePublishedRevision() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + HIT));
            long revision = data.getRevision();
            close();

            Path location = directory.resolve("X");
            Path manifest = ContextStore.contextPath(location);
            byte[] good = Files.readAllBytes(manifest);
            byte[] unknown = good.clone();
            java.nio.ByteBuffer header = java.nio.ByteBuffer.wrap(unknown)
                    .order(java.nio.ByteOrder.LITTLE_ENDIAN);
            header.putInt(4, Integer.MAX_VALUE);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(unknown, 0, unknown.length - 4);
            header.putInt(unknown.length - 4, (int) crc.getValue());
            Files.write(manifest, unknown);
            try {
                StorageLifecycleException failure = assertThrows(StorageLifecycleException.class, this::open);
                assertEquals(StorageLifecycleErrorCode.STORAGE_FORMAT_INCOMPATIBLE, failure.getErrorCode());
                assertEquals(revision, RevisionStore.read(ContextStore.revisionPath(location)));
            } finally {
                Files.write(manifest, good);
            }
            mind = open();
            assertEquals(Boolean.TRUE, mind.query("?$u hit(u);"));
        } finally {
            close();
        }
    }

    @Test
    void openRejectsDanglingWitnessReferenceInASealedGeneration() throws Exception {
        try {
            Mind mind = open();
            assertTrue(mind.compile(SOURCE + HIT));
            long id = witnesses(mind).keySet().iterator().next();
            Mind decoding = new Mind(new User());
            close();
            try (ContextStore store = ContextStore.open(directory.resolve("X"))) {
                IBase dictionary = store.getBase("dictionary");
                IStep record = dictionary.get(id);
                Term term = (Term) record.getData(decoding);
                List<?> key = (List<?>) term.getValue();
                References.set(term, (Long) key.get(0), Arrays.asList(Long.MAX_VALUE));
                record.setData(term);
                record.setHash(term.getHash());
                dictionary.update(record);
                store.flush();
            }
            StorageLifecycleException failure = assertThrows(StorageLifecycleException.class, this::open);
            assertEquals(StorageLifecycleErrorCode.STORAGE_SEMANTIC_CORRUPTION, failure.getErrorCode());
            assertTrue(failure.toString().contains("Invalid environment reference"));
        } finally {
            close();
        }
    }
}
