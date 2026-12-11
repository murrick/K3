package org.kanger.storage.dumb2;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kanger.*;
import org.kanger.command.*;
import org.kanger.interfaces.internal.IContextFederation;
import static org.junit.jupiter.api.Assertions.*;

class CommuneQuantifiedAnswerTest {
    @TempDir Path directory;
    User user; DB data; Mind mind;
    void open(String name) throws Exception {
        user = new User(); user.setDatabaseDir(directory + File.separator);
        data = new DB(); data.init(user); mind = new Mind(user); user.setCurrentMind(mind);
        mind = (Mind) mind.useStorage(name); user.setCurrentMind(mind);
    }
    void close() throws Exception { user.setCurrentMind(mind.closeStorage()); }

    private void create(String name, String source) throws Exception {
        open(name);
        try { assertTrue(mind.compile(source)); } finally { close(); }
    }
    private void connect(String name) throws Exception {
        new CanonicalCommandProcessor().execute(new CommandParser().parse(
                "ctx connect " + name + " trust own"), user);
    }
    @Test void ephemeralLocalReadsPreserveFederatedAnswersAndPublishedRevision() throws Exception {
        create("Remote", "!source([Marker],Fresh);");
        open("Source");
        try {
            assertTrue(mind.compile("!source(Other,Local);"));
            data.connectContext("Remote");
            assertEquals(Boolean.TRUE, mind.query("?$x $y source(x,y);", null, false));
            assertEquals(2, mind.getValues().size());
            long revision = data.getRevision();
            ContextConnection pin = data.dmzTopology().get(0);
            Mind child = Mind.ephemeralChild(mind);
            try {
                assertEquals(Boolean.TRUE, child.queryCanonical("?$x $y source(x,y);", null, false));
                assertEquals(1, child.getValues().size());
                Map<String, org.kanger.interfaces.ITerm> row = child.getValues().iterator().next();
                assertEquals("Other", row.get("x").toString());
                assertEquals("Local", row.get("y").toString());
            } finally {
                mind.discardEphemeral(child);
            }
            assertEquals(revision, data.getRevision());
            Mind missing = Mind.ephemeralChild(mind);
            try {
                assertNotEquals(Boolean.TRUE, missing.queryCanonical("?unseenDiagnostic(NewValue);", null, false));
            } finally {
                mind.discardEphemeral(missing);
            }
            assertEquals(revision, data.getRevision());
            try (ContextSnapshot published = ContextSnapshot.open(directory.resolve("Source"))) {
                assertEquals(revision, published.getRevision());
            }
            assertSame(pin, data.dmzTopology().get(0));
            assertSame(mind, user.getCurrentMind());
            assertEquals(2, mind.getValues().size());
            Set<String> sources = new HashSet<>();
            for (Map<String, org.kanger.interfaces.ITerm> row : mind.getValues()) {
                sources.add(row.get("x").toString() + ":" + row.get("y").toString());
            }
            assertEquals(new HashSet<>(Arrays.asList("Other:Local", "[Marker]:Fresh")), sources);
        } finally {
            close();
        }
    }

    @Test void isolatedReadOfPinnedRowsDoesNotFollowRemoteHead() throws Exception {
        create("Remote", "!source([Marker],Fresh);");
        open("Source");
        try {
            data.connectContext("Remote");
            ContextConnection pin = data.dmzTopology().get(0);
            long sourceRevision = data.getRevision();
            assertEquals(1, pin.getTarget().getRevision());

            User writer = new User();
            writer.setDatabaseDir(directory + File.separator);
            DB remote = new DB();
            remote.init(writer);
            Mind remoteMind = new Mind(writer);
            writer.setCurrentMind(remoteMind);
            Mind writable = (Mind) remoteMind.useStorage("Remote");
            writer.setCurrentMind(writable);
            long updated;
            try {
                assertTrue(writable.compile("!source(Marker,Fresh);"));
                updated = remote.getRevision();
                assertTrue(updated > pin.getTarget().getRevision());
            } finally {
                writer.setCurrentMind(writable.closeStorage());
            }

            try (SnapshotMindRuntime snapshot = SnapshotMindRuntime.open(pin.getTargetLocation(), pin.getTarget(), "Remote")) {
                Mind pinned = snapshot.getMind();
                Mind child = Mind.ephemeralChild(pinned);
                try {
                    assertEquals(Boolean.TRUE, child.queryCanonical("?$x $y source(x,y);", null, false));
                    assertEquals(1, child.getValues().size());
                    assertEquals("[Marker]", child.getValues().iterator().next().get("x").toString());
                } finally {
                    pinned.discardEphemeral(child);
                }
            }
            try (SnapshotMindRuntime snapshot = SnapshotMindRuntime.open(pin.getTargetLocation(),
                    new RevisionRef(pin.getTarget().getContextId(), updated), "Remote")) {
                Mind current = snapshot.getMind();
                assertEquals(Boolean.TRUE, current.queryCanonical("?$x $y source(x,y);", null, false));
                assertEquals(2, current.getValues().size());
            }
            assertEquals(Boolean.TRUE, mind.query("?$x $y source(x,y);", null, false));
            assertEquals(1, mind.getValues().size());
            assertEquals("[Marker]", mind.getValues().iterator().next().get("x").toString());
            assertSame(pin, data.dmzTopology().get(0));
            assertEquals(sourceRevision, data.getRevision());
        } finally {
            close();
        }
    }

    @Test void initializedPinRowsDifferFromTheSamePhysicalRevision() throws Exception {
        create("Remote", "!source([Marker],Fresh);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x pendingOnly(x)->pendingFlat([x,x]);"));
            org.kanger.units.Rule producer = (org.kanger.units.Rule) mind.getRules().iterator().next();
            org.kanger.units.Domain premise = producer.getTree().get(0).stream()
                    .filter(literal -> literal.getArguments().get(0).getType() == org.kanger.enums.ArgumentType.TVARIABLE).findFirst().orElseThrow(AssertionError::new);
            org.kanger.units.TVariable variable = (org.kanger.units.TVariable) premise.getArguments().get(0).getObject(mind);
            int position = variable.getIndex() - producer.getVarIndex();
            data.connectContext("Remote");
            ContextConnection original = data.dmzTopology().get(0);
            long sourceRevision = data.getRevision();
            Map<String, Integer> positions = new HashMap<>();
            positions.put("x", 0);
            positions.put("y", 1);
            String query = "?$x $y source(x,y);";
            ContextProductionSnapshotSession.MemberAnswers earlier;
            try (ContextProductionSnapshotSession before = ContextProductionSnapshotSession.open(data, mind, 100)) {
                earlier = before.observeMemberAnswers(original, query, positions, () -> {});
                assertEquals(1, before.requireMemberAnswers(earlier, original, query, positions).rows.size());
                assertThrows(IllegalStateException.class, () -> before.requireMemberAnswers(
                        earlier, original, "?$x $y missingSource(x,y);", positions));
                Map<String, Integer> swapped = new HashMap<>(positions);
                swapped.put("x", 1);
                swapped.put("y", 0);
                assertThrows(IllegalStateException.class, () -> before.requireMemberAnswers(earlier, original, query, swapped));
                new CanonicalCommandProcessor().execute(
                        new CommandParser().parse("ctx ask Remote !source(Marker,Fresh);"), user);
                assertThrows(IllegalStateException.class,
                        () -> before.observeMemberAnswers(original, query, positions, () -> {}));
                assertThrows(IllegalStateException.class, () -> before.requireMemberAnswers(earlier, original, query, positions));
            }
            ContextConnection initialized = data.dmzTopology().get(0);
            assertEquals(original.getTarget(), initialized.getTarget());
            assertEquals(Collections.singletonList("!source(Marker,Fresh);"), initialized.getInitialization());

            try (ContextProductionSnapshotSession after = ContextProductionSnapshotSession.open(data, mind, 100)) {
                ContextProductionCapture.ExactAnswerObservation answers = after.requireMemberAnswers(
                        after.observeMemberAnswers(initialized, query, positions, () -> {}), initialized, query, positions);
                assertThrows(IllegalStateException.class, () -> after.requireMemberAnswers(earlier, initialized, query, positions));
                assertEquals(Boolean.TRUE, answers.result);
                assertEquals(2, answers.rows.size());
                assertNotEquals(answers.rows.get(0).get(0).getType(), answers.rows.get(1).get(0).getType());
                assertThrows(IllegalStateException.class,
                        () -> after.observeMemberAnswers(original, query, positions, () -> {}));
            }
            try (SnapshotMindRuntime snapshot = SnapshotMindRuntime.open(
                    initialized.getTargetLocation(), initialized.getTarget(), "Remote")) {
                Mind raw = snapshot.getMind();
                assertEquals(Boolean.TRUE, raw.queryCanonical("?$x $y source(x,y);", null, false));
                assertEquals(1, raw.getValues().size());
                assertEquals("[Marker]", raw.getValues().iterator().next().get("x").toString());
            }
            assertEquals(sourceRevision, data.getRevision());
            assertSame(initialized, data.dmzTopology().get(0));
            Mind proposed = Mind.ephemeralChild(mind);
            try {
                assertTrue(proposed.compile("!pendingOnly([Marker]);", null, false));
                try (ContextPendingProductionSnapshotSession pending =
                             ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                    String proposedQuery = "?$x pendingOnly(x);";
                    Map<String, Integer> proposedPositions = Collections.singletonMap("x", position);
                    ContextProductionCapture.ExactAnswerObservation staged =
                            pending.observeProposedAnswers(proposedQuery, proposedPositions, () -> {});
                    assertEquals(Boolean.TRUE, staged.result);
                    assertEquals(1, staged.rows.size());
                    assertEquals(org.kanger.enums.DataType.SET, staged.rows.get(0).get(position).getType());
                    SemanticTermSnapshot target = SemanticTermSnapshot.capture(
                            proposed.getTerms().add(new Object[]{"Marker", "Marker"}));
                    List<ContextProductionCapture.Clause> grounded = pending.groundProposedSetArgument(
                            producer.getId(), 0, "pendingFlat", 0, target, () -> {});
                    assertEquals(1, grounded.size());
                    assertTrue(grounded.get(0).literals.stream().anyMatch(atom ->
                            "pendingOnly".equals(atom.predicate) && atom.arguments.get(0).value.getType()
                                    == org.kanger.enums.DataType.SET));
                    assertTrue(grounded.get(0).literals.stream().anyMatch(atom ->
                            "pendingFlat".equals(atom.predicate) && atom.arguments.get(0).value.semanticallyEquals(target)));
                    try (ContextSnapshot published = ContextSnapshot.open(directory.resolve("Source"))) {
                        assertEquals(sourceRevision, published.getRevision());
                    }
                    ContextProductionCapture.ExactAnswerObservation answers =
                            pending.observeDirectMemberAnswers(initialized, query, positions, () -> {});
                    assertEquals(Boolean.TRUE, answers.result);
                    assertEquals(2, answers.rows.size());
                    assertThrows(IllegalStateException.class,
                            () -> pending.observeDirectMemberAnswers(original, query, positions, () -> {}));
                    assertEquals(sourceRevision, data.getRevision());
                    data.disconnectContext("Remote");
                    assertEquals(sourceRevision, data.getRevision());
                    assertThrows(IllegalStateException.class,
                            () -> pending.observeDirectMemberAnswers(initialized, query, positions, () -> {}));
                    assertThrows(IllegalStateException.class,
                            () -> pending.observeProposedAnswers(proposedQuery, proposedPositions, () -> {}));
                }
            } finally {
                mind.discardEphemeral(proposed);
            }
            assertNotEquals(Boolean.TRUE, mind.query("?pendingOnly([Marker]);", null, false));
        } finally {
            close();
        }
    }

    @Test void optInRepinPreservesTheLastAuditedRevisionOnConflict() throws Exception {
        create("Mothers", "!mother(Mary,Tom);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!@x @y @z father(x,z), mother(y,z)->family([x,y,z]); !father(John,Tom);"));
            data.connectContext("Mothers");
            long sourceRevision = data.getRevision();
            long compatible = appendRemote("Mothers", "!mother(Ivy,Ana);");
            long opposed = appendRemote("Mothers", "!~family([John,Mary,Tom]);");
            data.switchContextRevision("Mothers", compatible);
            ContextConnection retained = data.dmzTopology().get(0);
            assertEquals(compatible, retained.getTarget().getRevision());
            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class,
                    () -> data.switchContextRevision("Mothers", opposed));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertSame(retained, data.dmzTopology().get(0));
            assertEquals(sourceRevision, data.getRevision());
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void optInTerminalWriteAuditsTheLiveProposalAndPreservesRejectedRevision() throws Exception {
        create("Mothers", "!mother(Mary,Tom); !~family([John,Mary,Tom]);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!@x @y @z father(x,z), mother(y,z)->family([x,y,z]);"));
            data.connectContext("Mothers");
            long original = data.getRevision();
            assertTrue(mind.query("!father(Leo,Ana);", null, false));
            long accepted = data.getRevision();
            assertTrue(accepted > original);
            ContextConnection retained = data.dmzTopology().get(0);
            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class,
                    () -> mind.query("!father(John,Tom);", null, false));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertEquals(accepted, data.getRevision());
            assertSame(retained, data.dmzTopology().get(0));
            assertEquals(Boolean.TRUE, mind.query("?father(Leo,Ana);"));
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void optInPrivateTerminalEditAuditsAndReplaysTheExactLayer() throws Exception {
        create("Mothers", "!~family([John,Mary,Tom]);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!@x @y @z father(x,z), mother(y,z)->family([x,y,z]); !father(John,Tom);"));
            data.connectContext("Mothers");
            long original = data.getRevision();
            String safe = "!mother(Mary,Ana);";
            CanonicalCommandProcessor processor = new CanonicalCommandProcessor();
            CommandParser parser = new CommandParser();
            processor.execute(parser.parse("ctx ask Mothers " + safe), user);
            String second = "!mother(Ivy,Bea);";
            processor.execute(parser.parse("ctx ask Mothers " + second), user);
            ContextConnection retained = data.dmzTopology().get(0);
            assertEquals(Arrays.asList(safe, second), retained.getInitialization());
            org.kanger.exception.ContextPairConflictException rejected = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> processor.execute(parser.parse("ctx ask Mothers !mother(Mary,Tom);"), user));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertTrue(rejected.toString().contains("Mothers@1"));
            assertFalse(rejected.getCollisions().isEmpty());
            assertSame(retained, data.dmzTopology().get(0));
            assertEquals(original, data.getRevision());
            long saved = data.saveConnections(mind);
            close();
            open("Source");
            assertEquals(saved, data.getRevision());
            ContextConnection reopened = data.dmzTopology().get(0);
            assertEquals(retained.getTarget(), reopened.getTarget());
            assertEquals(Arrays.asList(safe, second), reopened.getInitialization());
            assertEquals(Boolean.TRUE, reopened.layer().query("?mother(Mary,Ana);"));
            assertEquals(Boolean.TRUE, reopened.layer().query("?mother(Ivy,Bea);"));
            try (SnapshotMindRuntime physical = SnapshotMindRuntime.open(
                    reopened.getTargetLocation(), reopened.getTarget(), "Mothers")) {
                assertNotEquals(Boolean.TRUE, physical.getMind().query("?mother(Mary,Ana);"));
                assertNotEquals(Boolean.TRUE, physical.getMind().query("?mother(Ivy,Bea);"));
            }
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void optInRepinReplaysPrivateFactsBeforeQualifyingTheNewRevision() throws Exception {
        create("Mothers", "!note(Initial);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!@x @y @z father(x,z), mother(y,z)->family([x,y,z]); !father(John,Tom);"));
            data.connectContext("Mothers");
            String privateFact = "!mother(Mary,Tom);";
            new CanonicalCommandProcessor().execute(new CommandParser().parse("ctx ask Mothers " + privateFact), user);
            long sourceRevision = data.getRevision();
            long compatible = appendRemote("Mothers", "!note(New);");
            long opposed = appendRemote("Mothers", "!~family([John,Mary,Tom]);");

            data.switchContextRevision("Mothers", compatible);
            ContextConnection retained = data.dmzTopology().get(0);
            assertEquals(compatible, retained.getTarget().getRevision());
            assertEquals(Collections.singletonList(privateFact), retained.getInitialization());

            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class,
                    () -> data.switchContextCurrent("Mothers"));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertTrue(rejected.toString().contains("Mothers@R" + opposed));
            assertSame(retained, data.dmzTopology().get(0));
            assertEquals(sourceRevision, data.getRevision());

            long saved = data.saveConnections(mind);
            close();
            open("Source");
            assertEquals(saved, data.getRevision());
            ContextConnection reopened = data.dmzTopology().get(0);
            assertEquals(retained.getTarget(), reopened.getTarget());
            assertEquals(Collections.singletonList(privateFact), reopened.getInitialization());
            assertEquals(Boolean.TRUE, reopened.layer().query("?mother(Mary,Tom);"));
            assertEquals(Boolean.TRUE, reopened.layer().query("?note(New);"));
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void optInPrivateReplayPreservesSetAndScalarFactsAfterReopen() throws Exception {
        create("Remote", "!source([Marker],Fresh); !source(Marker,Other);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!@x pendingOnly(x)->pendingFlat([x,x]);"));
            data.connectContext("Remote");
            ContextConnection original = data.dmzTopology().get(0);
            data.applyConnectionCommand(mind, "Remote", "!source(Marker,Fresh);");
            data.applyConnectionCommand(mind, "Remote", "!~source([Marker],Other);");
            long saved = data.saveConnections(mind);
            close();
            open("Source");
            ContextConnection reopened = data.dmzTopology().get(0);
            assertEquals(original.getTarget(), reopened.getTarget());
            assertEquals(saved, data.getRevision());
            Mind layer = reopened.layer();
            assertEquals(Boolean.TRUE, layer.queryCanonical("?$x source(x,Fresh);", null, false));
            assertEquals(2, layer.getValues().size());
            List<String> values = new java.util.ArrayList<>();
            for (Map<String, org.kanger.interfaces.ITerm> row : layer.getValues())
                values.add(row.get("x").toString());
            assertTrue(values.containsAll(Arrays.asList("[Marker]", "Marker")));
            assertEquals(Boolean.TRUE, layer.queryCanonical("?~source([Marker],Other);", null, false));
            assertEquals(Boolean.FALSE, layer.queryCanonical("?source([Marker],Other);", null, false));
            assertEquals(Boolean.TRUE, layer.queryCanonical("?source(Marker,Other);", null, false));
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void incompleteTerminalSetSavePreservesTheWorkingAndPublishedTopologies() throws Exception {
        create("Existing", "!note(Existing);");
        create("New", "!note(New);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "false");
        try {
            assertTrue(mind.compile("!@x trigger(x)->~signed([x,x]);"));
            data.connectContext("Existing");
            long published = data.saveConnections(mind);
            RevisionRef savedPin = data.dmzTopology().get(0).getTarget();
            data.connectContext("New");
            List<ContextConnection> working = data.dmzTopology();
            System.setProperty(flag, "true");
            org.kanger.exception.ContextProductionCommitException rejected = assertThrows(
                    org.kanger.exception.ContextProductionCommitException.class, () -> data.saveConnections(mind));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_INCOMPLETE, rejected.getErrorCode());
            assertEquals(published, data.getRevision());
            assertTrue(data.federationSnapshot().hasWorkingChanges());
            assertEquals(working, data.dmzTopology());

            close();
            open("Source");
            assertEquals(published, data.getRevision());
            assertEquals(1, data.dmzTopology().size());
            assertEquals(savedPin, data.dmzTopology().get(0).getTarget());
            data.disconnectContext("Existing");
            long repaired = data.saveConnections(mind);
            assertTrue(repaired > published);
            close();
            open("Source");
            assertEquals(repaired, data.getRevision());
            assertTrue(data.dmzTopology().isEmpty());
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    private long appendRemote(String name, String assertion) throws Exception {
        User writer = new User();
        writer.setDatabaseDir(directory + File.separator);
        DB remote = new DB();
        remote.init(writer);
        Mind root = new Mind(writer);
        writer.setCurrentMind(root);
        Mind writable = (Mind) root.useStorage(name);
        writer.setCurrentMind(writable);
        try {
            assertTrue(writable.compile(assertion));
            return remote.getRevision();
        } finally {
            writer.setCurrentMind(writable.closeStorage());
        }
    }

    @Test void optInConnectAdmitsAuditedTerminalFactsAndRefusesAConsumer() throws Exception {
        create("Mothers", "!mother(Mary,Tom);");
        create("Consumer", "!@x family(x)->extended([x,x]);");
        create("Opposed", "!~family([John,Mary,Tom]);");
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!@x @y @z father(x,z), mother(y,z)->family([x,y,z]); !father(John,Tom);"));
            long revision = data.getRevision();
            data.connectContext("Mothers");
            assertEquals(1, data.dmzTopology().size());
            ContextConnection mothers = data.dmzTopology().get(0);
            assertEquals(revision, data.getRevision());
            org.kanger.exception.ContextProductionCommitException unsupported = assertThrows(
                    org.kanger.exception.ContextProductionCommitException.class, () -> data.connectContext("Consumer"));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_INCOMPLETE, unsupported.getErrorCode());
            org.kanger.exception.StorageLifecycleException opposed = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class, () -> data.connectContext("Opposed"));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, opposed.getErrorCode());
            assertTrue(opposed.toString().contains("X-anchored composition conflict: Opposed@1"));
            assertFalse(opposed.getCollisions().isEmpty());
            assertEquals(1, data.dmzTopology().size());
            assertSame(mothers, data.dmzTopology().get(0));
            assertEquals(revision, data.getRevision());
            long saved = data.saveConnections(mind);
            assertTrue(saved > revision);
            close();
            open("Source");
            assertEquals(saved, data.getRevision());
            assertEquals(1, data.dmzTopology().size());
            assertEquals(mothers.getTarget(), data.dmzTopology().get(0).getTarget());
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void terminalTopologyDistinguishesSiblingDisagreementFromSourceOpposition() throws Exception {
        create("Positive", "!p(Marker);");
        create("Negative", "!~p(Marker); !~p([Marker]);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x local(x)->memo([x]); !local(Fresh);"));
            data.connectContext("Positive");
            data.connectContext("Negative");
            long revision = data.getRevision();
            List<ContextConnection> pins = data.dmzTopology();
            try (ContextProductionSnapshotSession lease = ContextProductionSnapshotSession.open(data, mind, 100)) {
                ContextProductionSnapshotSession.TerminalSetTopology inspection = lease.inspectTerminalSetTopology(1000, () -> {});
                assertEquals(2, inspection.pairs.size());
                assertTrue(inspection.pairs.values().stream().allMatch(List::isEmpty));
                assertTrue(inspection.sourceAnchored.isEmpty());

            }
            Mind proposed = Mind.ephemeralChild(mind);
            try {
                assertTrue(proposed.compile("!p([Marker]);", null, false));
                try (ContextPendingProductionSnapshotSession pending =
                             ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                    List<ContextProductionCapture.Clause> delta = pending.inspectTerminalSetComposition(() -> {});
                    assertEquals(1, delta.size());
                    assertEquals(org.kanger.enums.DataType.SET, delta.get(0).literals.get(0).arguments.get(0).value.getType());
                }
            } finally {
                mind.discardEphemeral(proposed);
            }
            org.kanger.exception.ContextPairConflictException rejected = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> mind.query("!p([Marker]);", null, false));
            assertTrue(rejected.toString().contains("Negative@1"));
            assertEquals(revision, data.getRevision());
            assertEquals(pins, data.dmzTopology());
        } finally {
            close();
        }
    }

    @Test void terminalSetPairDiagnosisDistinguishesNativeCompositionRefusal() throws Exception {
        create("Fathers", "!father(John,Tom);");
        create("Mothers", "!mother(Mary,Tom); !~family([John,Mary,Tom]);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x @y @z father(x,z), mother(y,z)->family([x,y,z]);"));
            assertTrue(mind.compile("!@x local(x)->memo([x]); !local(Fresh);"));
            data.connectContext("Fathers");
            long revision = data.getRevision();
            ContextConnection fathers = data.dmzTopology().get(0);
            try (ContextProductionSnapshotSession lease = ContextProductionSnapshotSession.open(data, mind, 100)) {
                assertFalse(lease.inventory().x.generated.isEmpty());
                IllegalStateException exhausted = assertThrows(IllegalStateException.class,
                        () -> lease.inspectTerminalSetTopology(1, () -> {}));
                assertTrue(exhausted.getMessage().contains("instance limit"));
                ContextProductionSnapshotSession.TerminalSetTopology inspection = lease.inspectTerminalSetTopology(1000, () -> {});
                assertEquals(1, inspection.pairs.size());
                assertTrue(inspection.pairs.get(fathers).isEmpty());
                assertTrue(inspection.sourceAnchored.isEmpty());

                Path location = directory.resolve("Mothers");
                try (ContextSnapshot physical = ContextSnapshot.open(location);
                     SnapshotMindRuntime runtime = SnapshotMindRuntime.open(location,
                             new RevisionRef(physical.getContextId(), physical.getRevision()), "Mothers")) {
                    Mind mothers = runtime.getMind();
                    ContextProductionInventory motherRows = ContextProductionInventory.inspect(mothers, physical.getContextId(),
                            physical.getRevision(), false, Collections.emptyList(), 100);
                    ContextProductionSnapshotSession.Inventory inventory = lease.inventory();
                    assertTrue(ContextTerminalSetFragment.findOpposedApplications(Arrays.asList(mind, mothers),
                            Arrays.asList(inventory.x, motherRows), () -> {}).isEmpty());
                    assertEquals(1, ContextTerminalSetFragment.findAuditedSourceAnchoredOppositions(mind, inventory.x,
                            Arrays.asList(fathers.layer(), mothers), Arrays.asList(inventory.foreign.get(0), motherRows),
                            1000, () -> {}).size());
                }
            }
            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class, () -> data.connectContext("Mothers"));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertTrue(rejected.toString().contains("X-anchored composition conflict: Mothers@1"));
            assertFalse(rejected.getCollisions().isEmpty());
            assertEquals(revision, data.getRevision());
            assertEquals(1, data.dmzTopology().size());
            assertSame(fathers, data.dmzTopology().get(0));
        } finally {
            close();
        }
    }

    @Test void pendingSetGroundingChecksAnAnchoredConstructorPremise() throws Exception {
        open("Source");
        try {
            assertTrue(mind.compile("!@x source(x), allowed([x,Fresh])->indexed([x,x]);"));
            long producer = ((org.kanger.interfaces.IRule) mind.getRules().iterator().next()).getId();
            assertTrue(mind.compile("!source([Marker]); !allowed([Marker,Other]);"));
            Mind values = new Mind(new User());
            SemanticTermSnapshot target = SemanticTermSnapshot.capture(values.getTerms().add(new Object[]{"Marker", "Marker"}));
            SemanticTermSnapshot marker = SemanticTermSnapshot.capture(values.getTerms().add(new Object[]{"Marker", "Fresh"}));
            for (boolean allow : new boolean[]{false, true}) {
                long revision = data.getRevision();
                Mind proposed = Mind.ephemeralChild(mind);
                try {
                    if (allow) assertTrue(proposed.compile("!allowed([Marker,Fresh]);", null, false));
                    try (ContextPendingProductionSnapshotSession pending =
                                 ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                        List<ContextProductionCapture.Clause> clauses = pending.groundProposedSetArgument(
                                producer, 0, "indexed", 0, target, () -> {});
                        assertEquals(allow ? 1 : 0, clauses.size());
                        assertEquals(revision, data.getRevision());
                        if (allow) assertTrue(clauses.get(0).literals.stream().anyMatch(atom ->
                                "allowed".equals(atom.predicate) && atom.arguments.get(0).value.semanticallyEquals(
                                        marker)));
                    }
                } finally {
                    mind.discardEphemeral(proposed);
                }
                assertOnlyDictionaryMayChange(directory.resolve("Source"), revision, data.getRevision());
            }
            assertNotEquals(Boolean.TRUE, mind.query("?allowed([Marker,Fresh]);", null, false));
        } finally {
            close();
        }
    }

    @Test void compareStructuredProposalSettlementWithAndWithoutObservation() throws Exception {
        Mind values = new Mind(new User());
        SemanticTermSnapshot target = SemanticTermSnapshot.capture(values.getTerms().add(new Object[]{"Marker", "Marker"}));
        Long controlAdvance = null;
        for (boolean observe : new boolean[]{false, true}) {
            String storage = observe ? "Observed" : "Control";
            open(storage);
            try {
                assertTrue(mind.compile("!@x source(x), allowed([x,Fresh])->indexed([x,x]);"));
                long producer = ((org.kanger.interfaces.IRule) mind.getRules().iterator().next()).getId();
                assertTrue(mind.compile("!source([Marker]); !allowed([Marker,Other]);"));
                long revision = data.getRevision();
                Mind proposed = Mind.ephemeralChild(mind);
                try {
                    assertTrue(proposed.compile("!allowed([Marker,Fresh]);", null, false));
                    if (observe) {
                        try (ContextPendingProductionSnapshotSession pending =
                                     ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                            assertEquals(1, pending.groundProposedSetArgument(
                                    producer, 0, "indexed", 0, target, () -> {}).size());
                        }
                    }
                    assertEquals(revision, data.getRevision());
                } finally {
                    mind.discardEphemeral(proposed);
                }
                long settled = data.getRevision();
                assertOnlyDictionaryMayChange(directory.resolve(storage), revision, settled);
                long advance = settled - revision;
                if (observe) assertEquals(controlAdvance.longValue(), advance);
                else controlAdvance = advance;
                assertNotEquals(Boolean.TRUE, mind.query("?allowed([Marker,Fresh]);", null, false));
            } finally {
                close();
            }
        }
    }

    @Test void pendingSetGroundingJoinsAllOriginalPremisesOnExactValues() throws Exception {
        open("Source");
        try {
            assertTrue(mind.compile("!@x source(x), enabled(x,Fresh)->indexed([x,x]);"));
            long producer = ((org.kanger.interfaces.IRule) mind.getRules().iterator().next()).getId();
            assertTrue(mind.compile("!source([Marker]); !enabled(Marker,Fresh); !enabled([Marker],Other);"));
            long revision = data.getRevision();
            SemanticTermSnapshot target = SemanticTermSnapshot.capture(mind.getTerms().add(new Object[]{"Marker", "Marker"}));
            for (boolean enable : new boolean[]{false, true}) {
                Mind proposed = Mind.ephemeralChild(mind);
                try {
                    if (enable) assertTrue(proposed.compile("!enabled([Marker],Fresh);", null, false));
                    try (ContextPendingProductionSnapshotSession pending =
                                 ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                        List<ContextProductionCapture.Clause> clauses = pending.groundProposedSetArgument(
                                producer, 0, "indexed", 0, target, () -> {});
                        assertEquals(enable ? 1 : 0, clauses.size());
                        if (enable) {
                            assertEquals(2, clauses.get(0).literals.stream()
                                    .filter(atom -> "source".equals(atom.predicate) || "enabled".equals(atom.predicate))
                                    .filter(atom -> atom.arguments.get(0).value.getType() == org.kanger.enums.DataType.SET)
                                    .count());
                        }
                    }
                } finally {
                    mind.discardEphemeral(proposed);
                }
                assertEquals(revision, data.getRevision());
            }
            assertNotEquals(Boolean.TRUE, mind.query("?enabled([Marker],Fresh);", null, false));
        } finally {
            close();
        }
    }

    @Test void federatedSetConflictRequiresBothTargetsOnTheSameSourceRow() throws Exception {
        create("Negative", "!~indexed([Marker],[Marker]);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x @y source(x,y)->indexed([x],[y]);"));
            org.kanger.units.Rule producer = (org.kanger.units.Rule) mind.getRules().iterator().next();
            data.connectContext("Negative");
            assertTrue(mind.query("!source(Marker,Other);", null, false));
            assertTrue(mind.query("!source(Other,Marker);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?indexed([Marker],[Other]);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?indexed([Other],[Marker]);", null, false));

            long revision = data.getRevision();
            ContextConnection pin = data.dmzTopology().get(0);
            checkGroundedIndexedOpposition(pin, producer, revision);
            org.kanger.exception.ContextPairConflictException conflict = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> mind.query("!source([Marker],Marker);", null, false));
            assertTrue(conflict.toString().contains("Source@" + revision + " / Negative@1"));
            assertTrue(conflict.getCollisions().stream().anyMatch(collision ->
                    collision.getLeft().contains("indexed([Marker],[Marker])")
                    && collision.getRight().contains("indexed([Marker],[Marker])")));
            assertEquals(revision, data.getRevision());
            assertEquals(pin.getTarget(), data.dmzTopology().get(0).getTarget());
            assertNotEquals(Boolean.TRUE, mind.query("?source([Marker],Marker);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?source(Marker,Other);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?source(Other,Marker);", null, false));
        } finally {
            close();
        }
    }

    private void checkGroundedIndexedOpposition(ContextConnection pin, org.kanger.units.Rule producer,
            long revision) throws Exception {
        org.kanger.units.Domain premise = producer.getTree().get(0).stream()
                .filter(literal -> literal.getArguments().get(0).getType() == org.kanger.enums.ArgumentType.TVARIABLE)
                .findFirst().orElseThrow(AssertionError::new);
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < 2; i++) {
            org.kanger.units.TVariable variable = (org.kanger.units.TVariable) premise.getArguments().get(i).getObject(mind);
            positions.put(i == 0 ? "x" : "y", variable.getIndex() - producer.getVarIndex());
        }
        SemanticTermSnapshot marker = SemanticTermSnapshot.capture(mind.getTerms().add(new Object[]{"Marker"}));
        SemanticTermSnapshot scalar = SemanticTermSnapshot.capture(mind.getTerms().add("Marker"));
        for (boolean append : new boolean[]{false, true}) {
            Mind proposed = Mind.ephemeralChild(mind);
            try {
                assertTrue(proposed.compile(append ? "!source([Marker],Marker);" : "!decoy([Marker],Marker);",
                        null, false));
                try (ContextPendingProductionSnapshotSession pending =
                             ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                    if (!append) {
                        assertEquals(1, pending.observeProposedAnswers(
                                "?$x $y decoy(x,y);", positions, () -> {}).rows.size());
                    }
                    List<ContextProductionCapture.Clause> candidates = pending.groundProposedSetArgument(
                            producer.getId(), 0, "indexed", 0, marker, () -> {});
                    assertEquals(append ? 2 : 1, candidates.size());
                    ContextProductionCapture.ExactAnswerObservation negative = pending.observeDirectMemberAnswers(
                            pin, "?$x $y ~indexed(x,y);", positions, () -> {});
                    assertEquals(Boolean.TRUE, negative.result);
                    assertEquals(1, negative.rows.size());
                    Map<Integer, SemanticTermSnapshot> opposed = negative.rows.get(0);
                    List<ContextProductionCapture.Clause> witnesses = new ArrayList<>();
                    for (ContextProductionCapture.Clause clause : candidates) {
                        if (clause.literals.stream().anyMatch(atom -> atom.positive && "indexed".equals(atom.predicate)
                                && atom.arguments.get(0).value.semanticallyEquals(opposed.get(positions.get("x")))
                                && atom.arguments.get(1).value.semanticallyEquals(opposed.get(positions.get("y"))))) {
                            witnesses.add(clause);
                        }
                    }
                    assertEquals(append ? 1 : 0, witnesses.size());
                    if (append) {
                        assertTrue(witnesses.get(0).literals.stream().anyMatch(atom -> "source".equals(atom.predicate)
                                && atom.arguments.get(0).value.semanticallyEquals(marker)
                                && atom.arguments.get(1).value.semanticallyEquals(scalar)));
                    }
                }
            } finally {
                mind.discardEphemeral(proposed);
            }
            assertEquals(revision, data.getRevision());
            assertSame(pin, data.dmzTopology().get(0));
        }
    }

    @Test void sameConstructorContributionDoesNotCollapseFederatedWriteDecisions() throws Exception {
        create("Negative", "!~exact(Marker);");
        create("ScalarConsumer", "!@x exact(x)->tracked([x,x]);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x source(x)->flat([x]), exact(x);"));
            data.connectContext("Negative");
            assertTrue(mind.query("!source([Marker]);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?flat([Marker]);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?exact([Marker]);", null, false));
            long revision = data.getRevision();
            ContextConnection pin = data.dmzTopology().get(0);

            if (Boolean.getBoolean("kanger.dumb2.experimental.ordinaryFamilyQualification")) {
                org.kanger.exception.ContextProductionCommitException incomplete = assertThrows(
                        org.kanger.exception.ContextProductionCommitException.class,
                        () -> data.connectContext("ScalarConsumer"));
                assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_INCOMPLETE, incomplete.getErrorCode());
                assertEquals(revision, data.getRevision());
                assertSame(pin, data.dmzTopology().get(0));
            }

            org.kanger.exception.ContextPairConflictException conflict = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> mind.query("!source(Marker);", null, false));
            assertEquals(revision, conflict.getSourceBase().getRevision());
            assertEquals(pin.getTarget().getRevision(), conflict.getTargetPin().getRevision());
            assertTrue(conflict.toString().contains("Source@" + revision + " / Negative@1"));
            assertTrue(conflict.getCollisions().stream().anyMatch(collision ->
                    collision.getLeft().contains("exact(Marker)") && collision.getRight().contains("exact(Marker)")));
            assertEquals(revision, data.getRevision());
            assertEquals(pin.getTarget(), data.dmzTopology().get(0).getTarget());
            assertNotEquals(Boolean.TRUE, mind.query("?source(Marker);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?source([Marker]);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?flat([Marker]);", null, false));
        } finally {
            close();
        }
    }

    @Test void negativeSetConclusionAlsoConstrainsItsPremise() throws Exception {
        create("Opposed", "!~blocked(Marker);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x trigger(x)->~signed([x,x]); !signed([Marker,Marker]);"));
            assertTrue(mind.compile("!@x ~trigger(x)->blocked(x);"));
            assertEquals(Boolean.FALSE, mind.query("?trigger(Marker);", null, false));
            assertEquals(Boolean.TRUE, mind.query("?blocked(Marker);", null, false));
            assertNotEquals(Boolean.FALSE, mind.query("?trigger(Other);", null, false));
            long revision = data.getRevision();
            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class, () -> data.connectContext("Opposed"));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertEquals(revision, data.getRevision());
            assertTrue(data.dmzTopology().isEmpty());
        } finally {
            close();
        }
    }

    @Test void reverseSetConsequenceConflictsAcrossIndependentPinsInEitherOrder() throws Exception {
        create("Evidence", "!signed([Marker,Marker]);");
        create("Opposed", "!~blocked(Marker);");
        create("OtherBinding", "!~blocked(Other);");
        for (String first : Arrays.asList("Evidence", "Opposed")) {
            open("Source" + first);
            try {
                assertTrue(mind.compile("!@x trigger(x)->~signed([x,x]); !@x ~trigger(x)->blocked(x);"));
                String second = first.equals("Evidence") ? "Opposed" : "Evidence";
                if (Boolean.getBoolean("kanger.dumb2.experimental.ordinaryFamilyQualification")) {
                    long revision = data.getRevision();
                    org.kanger.exception.StorageLifecycleException incomplete = assertThrows(
                            org.kanger.exception.StorageLifecycleException.class, () -> data.connectContext(first));
                    assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_INCOMPLETE, incomplete.getErrorCode());
                    assertEquals(revision, data.getRevision());
                    assertTrue(data.dmzTopology().isEmpty());
                    continue;
                }
                data.connectContext(first);
                long revision = data.getRevision();
                ContextConnection retained = data.dmzTopology().get(0);
                org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                        org.kanger.exception.StorageLifecycleException.class, () -> data.connectContext(second));
                assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
                assertTrue(rejected.toString().contains("X-anchored composition conflict: " + second + "@1"));
                assertFalse(rejected.getCollisions().isEmpty());
                assertEquals(revision, data.getRevision());
                assertEquals(Collections.singletonList(retained), data.dmzTopology());
                if (first.equals("Evidence")) {
                    data.connectContext("OtherBinding");
                    assertEquals(2, data.dmzTopology().size());
                }
            } finally {
                close();
            }
        }
    }

    @Test void reverseSetConsequenceRefusesAConflictingSourceWrite() throws Exception {
        create("Evidence", "!signed([Marker,Marker]);");
        create("Opposed", "!~blocked(Marker);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x ~trigger(x)->blocked(x);"));
            data.connectContext("Evidence");
            data.connectContext("Opposed");
            long revision = data.getRevision();
            List<ContextConnection> retained = data.dmzTopology();
            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class,
                    () -> mind.query("!@x trigger(x)->~signed([x,x]);", null, false));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertTrue(rejected.toString().contains("X-anchored composition conflict"));
            assertFalse(rejected.getCollisions().isEmpty());
            assertEquals(revision, data.getRevision());
            assertEquals(retained, data.dmzTopology());
        } finally {
            close();
        }
    }

    @Test void splitSetConclusionsCollideOnlyAtMatchingBinding() throws Exception {
        create("Negative", "!@x trigger(x)->~signed([x,x]);");
        open("Source");
        try {
            assertTrue(mind.compile("!@x trigger(x)->signed([x,Marker]);"));
            data.connectContext("Negative");
            assertTrue(mind.query("!trigger(Fresh);", null, false));
            long revision = data.getRevision();
            org.kanger.exception.ContextPairConflictException failure = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> mind.query("!trigger(Marker);", null, false));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT,
                    failure.getErrorCode());
            assertTrue(failure.getCollisions().stream().anyMatch(collision ->
                    "!signed([Marker,Marker]);".equals(collision.getLeft())
                    && "?signed([Marker,Marker]);".equals(collision.getRight())));
            assertEquals(1, data.federationSnapshot().getConnections().size());
            assertEquals(1, data.federationSnapshot().getConnections().get(0).getPinnedRevision());
            assertEquals(revision, data.getRevision());
            assertTrue(mind.query("?trigger(Fresh);", null, false));
            assertNotEquals(Boolean.TRUE, mind.query("?trigger(Marker);", null, false));
            ContextConnection pin = data.dmzTopology().get(0);
            assertEquals(directory.resolve("Negative"), pin.getTargetLocation());
            assertEquals(data.getContextId(), failure.getSourceBase().getContextId());
            assertEquals(revision, failure.getSourceBase().getRevision());
            assertEquals(pin.getTarget().getContextId(), failure.getTargetPin().getContextId());
            assertEquals(pin.getTarget().getRevision(), failure.getTargetPin().getRevision());
            assertTrue(failure.toString().contains("Source@" + revision + " / Negative@1"));
            assertFalse(failure.toString().contains(pin.getTarget().getContextId().toString()));
            replaySetConclusion(directory.resolve("Source"), new RevisionRef(data.getContextId(), revision),
                    "!@x trigger(x)->signed([x,Marker]);", Boolean.TRUE);
            replaySetConclusion(pin.getTargetLocation(), pin.getTarget(),
                    "!@x trigger(x)->~signed([x,x]);", Boolean.FALSE);
            assertEquals(revision, data.getRevision());
            assertNotEquals(Boolean.TRUE, mind.query("?trigger(Marker);", null, false));
            checkOptInSetRefusals(revision);
            checkPendingSetReplay(pin, revision);
        } finally {
            close();
        }
    }

    private void checkOptInSetRefusals(long revision) throws Exception {
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String previous = System.setProperty(flag, "true");
        try {
            org.kanger.exception.ContextPairConflictException conflict = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> mind.query("!trigger(Marker);", null, false));
            assertEquals(revision, conflict.getSourceBase().getRevision());
            assertTrue(conflict.toString().contains("Source@" + revision + " / Negative@1"));
            org.kanger.exception.ContextProductionCommitException incomplete = assertThrows(
                    org.kanger.exception.ContextProductionCommitException.class,
                    () -> mind.query("!trigger(Other);", null, false));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_INCOMPLETE,
                    incomplete.getErrorCode());
            assertEquals(revision, data.getRevision());
            assertNotEquals(Boolean.TRUE, mind.query("?trigger(Marker);", null, false));
            assertNotEquals(Boolean.TRUE, mind.query("?trigger(Other);", null, false));
        } finally {
            if (previous == null) System.clearProperty(flag);
            else System.setProperty(flag, previous);
        }
    }

    private void checkPendingSetReplay(ContextConnection pin, long revision) throws Exception {
        ContextProductionInventory base = ContextProductionInventory.inspect(
                mind, data.getContextId(), revision, true, Collections.emptyList(), 100);
        ContextProductionInventory target = ContextProductionInventory.inspect(
                pin.layer(), pin.getTarget().getContextId(), pin.getTarget().getRevision(),
                false, pin.getInitialization(), 100);
        Mind different = new Mind(mind);
        try {
            assertTrue(different.compile("!trigger(Other);", null, false));
            try (ContextPendingProductionSnapshotSession lease =
                    ContextPendingProductionSnapshotSession.open(data, different, 100)) {
                lease.requireNativeBaseline(base, Collections.singletonList(target), Collections.singletonList(pin));
                assertThrows(IllegalStateException.class,
                        () -> lease.requireSinglePrimaryAppend("!trigger(Marker);"));
                lease.requireSinglePrimaryAppend("!trigger(Other);");
            }
        } finally {
            mind.release(different);
        }
        assertEquals(revision, data.getRevision());
        Mind proposed = new Mind(mind);
        try {
            assertTrue(proposed.compile("!trigger(Marker);", null, false));
            assertTrue(proposed.query("?trigger(Marker);", null, false));
            try (ContextPendingProductionSnapshotSession lease =
                    ContextPendingProductionSnapshotSession.open(data, proposed, 100)) {
                lease.requireNativeBaseline(base, Collections.singletonList(target), Collections.singletonList(pin));
                lease.requireSinglePrimaryAppend("!trigger(Marker);");
                RevisionRef source = new RevisionRef(base.context, base.revision);
                String positive = "!@x trigger(x)->signed([x,Marker]);";
                String negative = "!@x trigger(x)->~signed([x,x]);";
                long positiveRule = originalRule(base, positive);
                long negativeRule = originalRule(target, negative);
                assertThrows(IllegalStateException.class,
                        () -> lease.requireOriginalProducer(pin.getTarget(), positiveRule, positive));
                assertThrows(IllegalStateException.class, () -> lease.requireOriginalProducer(
                        new RevisionRef(source.getContextId(), revision - 1), positiveRule, positive));
                assertThrows(IllegalStateException.class,
                        () -> lease.requireOriginalProducer(source, Long.MAX_VALUE, positive));
                lease.requireOriginalProducer(source, positiveRule, positive);
                lease.requireOriginalProducer(pin.getTarget(), negativeRule, negative);
                replaySetConclusion(directory.resolve("Source"), source, positiveRule, positive, Boolean.TRUE);
                replaySetConclusion(pin.getTargetLocation(), pin.getTarget(), negativeRule, negative, Boolean.FALSE);
                lease.requireCurrent();
                assertEquals(revision, data.getRevision());
                data.disconnectContext("Negative");
                assertThrows(IllegalStateException.class, lease::requireCurrent);
                assertEquals(revision, data.getRevision());
            }
        } finally {
            mind.release(proposed);
        }
        assertOnlyDictionaryMayChange(directory.resolve("Source"), revision, data.getRevision());
        assertTrue(data.dmzTopology().isEmpty());
        assertNotEquals(Boolean.TRUE, mind.query("?trigger(Marker);", null, false));
    }

    private void assertOnlyDictionaryMayChange(Path source, long before, long after) throws Exception {
        Path previous = ContextStore.generationPath(source, before);
        Path current = ContextStore.generationPath(source, after);
        assertArrayEquals(RevisionManifestStore.read(previous).getDependencyDigest(),
                RevisionManifestStore.read(current).getDependencyDigest());
        Set<String> unchangedBases = new HashSet<>();
        try (java.nio.file.DirectoryStream<Path> bases = Files.newDirectoryStream(previous, "*.base")) {
            for (Path base : bases) {
                String name = base.getFileName().toString();
                if ("dictionary.base".equals(name)) continue;
                unchangedBases.add(name);
                assertArrayEquals(Files.readAllBytes(base), Files.readAllBytes(current.resolve(name)), name);
            }
        }
        try (java.nio.file.DirectoryStream<Path> bases = Files.newDirectoryStream(current, "*.base")) {
            for (Path base : bases) {
                String name = base.getFileName().toString();
                assertTrue("dictionary.base".equals(name) || unchangedBases.contains(name), name);
            }
        }
    }

    private static long originalRule(ContextProductionInventory inventory, String origin) {
        return inventory.primary.stream().filter(row -> origin.equals(row.origin))
                .findFirst().orElseThrow(AssertionError::new).nativeRule;
    }

    private static void replaySetConclusion(Path path, RevisionRef ref, String origin, Boolean truth)
            throws Exception {
        replaySetConclusion(path, ref, null, origin, truth);
    }

    private static void replaySetConclusion(Path path, RevisionRef ref, Long nativeRule, String origin, Boolean truth)
            throws Exception {
        try (SnapshotMindRuntime snapshot = SnapshotMindRuntime.open(path, ref, path.getFileName().toString())) {
            Mind parent = snapshot.getMind();
            boolean found = false;
            for (org.kanger.interfaces.IRule rule : parent.getRules()) {
                if ((nativeRule == null || rule.getId() == nativeRule)
                        && !rule.isGenerated() && origin.equals(((org.kanger.units.Rule) rule).getOrigin())) {
                    found = true;
                    break;
                }
            }
            assertTrue(found, "Expected original declaration in " + path.getFileName());
            User isolated = new User();
            Mind replay = new Mind(isolated);
            isolated.setCurrentMind(replay);
            assertTrue(replay.compile(origin));
            assertTrue(replay.compile("!trigger(Marker);", null, false));
            assertEquals(truth, replay.query("?signed([Marker,Marker]);", null, false));
        }
    }

    @Test void structuredAbstractSetStaysLocalAndDoesNotPoisonTheTransaction() throws Exception {
        create("facts", "!father(John,Tom); !mother(Mary,Tom);");
        open("family");
        try {
            connect("facts");
            new CanonicalCommandProcessor().execute(new CommandParser().parse("start"), user);
            mind = (Mind) user.getCurrentMind();
            assertEquals(Boolean.TRUE, mind.query("!@x @y @z father(x,z), mother(y,z) -> family([x,y,z]);"));
            // Unbound structured arguments must remain local, including during the false pass.
            assertDoesNotThrow(() -> mind.query("?$x $y $z family([x,y,z]);"));
            assertEquals(Boolean.TRUE, mind.query("?$x $y $z father(x,z), mother(y,z), family([x,y,z]);"));
            assertEquals(1, mind.getValues().size());
            Map<String,org.kanger.interfaces.ITerm> row = mind.getValues().iterator().next();
            assertEquals("John", row.get("x").toString());
            assertEquals("Mary", row.get("y").toString());
            assertEquals("Tom", row.get("z").toString());
        } finally { close(); }
    }
    @Test void nativeBindingPreservesClosedSetEqualityAndRefusesVariableSetPatterns() throws Exception {
        ContextProductionNativeBinding.Result first = bindSource("closedA", "!family([John,Mary,Tom]);");
        ContextProductionNativeBinding.Result reordered = bindSource("closedB", "!family([Tom,John,Mary]);");
        assertTrue(first.bound, first.reason);
        assertTrue(reordered.bound, reordered.reason);
        assertTrue(first.snapshot.primary.get(0).clauses.get(0).equivalent(
                reordered.snapshot.primary.get(0).clauses.get(0)));

        ContextProductionNativeBinding.Result pattern = bindSource("pattern",
                "!@x @y @z father(x,z), mother(y,z) -> family([x,y,z]);");
        assertFalse(pattern.bound);
        assertNull(pattern.snapshot);
        assertEquals("Native unordered-set patterns require structured term qualification", pattern.reason);
    }

    private ContextProductionNativeBinding.Result bindSource(String name, String source) throws Exception {
        open(name);
        try {
            assertTrue(mind.compile(source));
            ContextProductionInventory inventory = ContextProductionInventory.inspect(
                    mind, data.getContextId(), data.getRevision(), true, Collections.emptyList(), 100);
            return ContextProductionNativeBinding.bind(mind, inventory, 100000, 10000);
        } finally {
            close();
        }
    }

    @Test void communeEnumeratesUnorderedSetPatternBindings() throws Exception {
        create("natives", "!@x @y @z father(x,z), mother(y,z) -> family([x,y,z]);");
        create("facts", "!father(John,Tom); !mother(Mary,Tom); !father(John,Sarah); !mother(Mary,Sarah);");
        open("family");
        try {
            connect("natives"); connect("facts");
            assertEquals(Boolean.TRUE, mind.query("?$x $y $z family([x,y,z]);"));
            assertEquals(12, mind.getValues().size());
            for (Map<String,org.kanger.interfaces.ITerm> row : mind.getValues()) {
                Set<String> members = new HashSet<>();
                for (org.kanger.interfaces.ITerm value : row.values()) members.add(value.toString());
                assertTrue(members.equals(new HashSet<>(Arrays.asList("John", "Mary", "Tom")))
                        || members.equals(new HashSet<>(Arrays.asList("John", "Mary", "Sarah"))));
            }
            // The same set can be reached by permutations. A conjunction
            // still has to join each member against its original variable.
            assertEquals(Boolean.TRUE, mind.query(
                    "?$x $y $z father(x,z), mother(y,z), family([x,y,z]);"));
            Set<List<String>> joined = new HashSet<>();
            for (Map<String,org.kanger.interfaces.ITerm> row : mind.getValues()) {
                joined.add(Arrays.asList(row.get("x").toString(), row.get("y").toString(),
                        row.get("z").toString()));
            }
            assertEquals(new HashSet<>(Arrays.asList(
                    Arrays.asList("John", "Mary", "Tom"),
                    Arrays.asList("John", "Mary", "Sarah"))), joined);
            assertEquals(2, mind.getValues().size());

            assertEquals(Boolean.TRUE, mind.query("?$x family([John,Mary,x]);"));
            assertEquals(new HashSet<>(Arrays.asList("Tom", "Sarah")),
                    mind.getValues().getValues("x").stream().map(Object::toString)
                            .collect(java.util.stream.Collectors.toSet()));
        } finally { close(); }
    }
    @Test void dependentModelCombinesPhysicalMembersInOneTrustCut() throws Exception {
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "false");
        List<ContextConnection> pins = new java.util.ArrayList<>();
        try {
            create("Parents", "!@x $y parent(y,x);");
            create("NoSelf", "!@x ~parent(x,x);");
            open("Source");
            assertTrue(mind.compile("!anchor(John);"));
            Path source = directory.resolve("Source");
            for (String name : Arrays.asList("Parents", "NoSelf"))
                pins.add(ConnectionManager.qualifyConnect(source, directory.resolve(name)).withTrustGroup("own"));
            long revision = data.getRevision();
            org.kanger.ContextDependentSymbolicCacheSnapshot.Result local =
                    org.kanger.ContextDependentSymbolicCacheSnapshot.capture(mind, ContextProductionInventory.inspect(
                            mind, data.getContextId(), revision, true, Collections.emptyList(), 100));
            assertEquals(org.kanger.ContextDependentSymbolicCacheSnapshot.Status.BOUND, local.status, local.reason);
            List<org.kanger.ContextDependentSymbolicFamilyInspection.Member> members = new java.util.ArrayList<>();
            for (ContextConnection pin : pins) {
                Mind view = pin.layer();
                org.kanger.ContextDependentSymbolicCacheSnapshot.Result captured =
                        org.kanger.ContextDependentSymbolicCacheSnapshot.capture(view, ContextProductionInventory.inspect(
                                view, pin.getTarget().getContextId(), pin.getTarget().getRevision(),
                                false, pin.getInitialization(), 100));
                assertEquals(org.kanger.ContextDependentSymbolicCacheSnapshot.Status.BOUND, captured.status, captured.reason);
                members.add(new org.kanger.ContextDependentSymbolicFamilyInspection.Member(
                        view, captured.snapshot, pin.getTrustGroup()));
            }
            org.kanger.ContextDependentModelSearchInspection.Result model =
                    org.kanger.ContextDependentSymbolicFamilyInspection.inspect(mind, local.snapshot, members);
            assertEquals(org.kanger.ContextDependentModelSearchInspection.Status.MODELLED_PENDING,
                    model.status, () -> model.phase + ": " + model.reason);
            assertTrue(model.models.containsKey(org.kanger.ContextDependentCutInspection.trusted("own")));
            for (ContextConnection pin : pins)
                assertFalse(model.models.containsKey(org.kanger.ContextDependentCutInspection.independent(
                        pin.getTarget().getContextId())));
            assertEquals(revision, data.getRevision());
            assertTrue(data.dmzTopology().isEmpty());
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            for (ContextConnection pin : pins) pin.closeLayer();
            close();
        }
    }

    @Test void dependentModelInspectsMinimalMixedPrefixOnAnIndependentPin() throws Exception {
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "false");
        try {
            create("Parents", "!@x $y parent(y,x); !@x ~parent(x,x);");
            open("Source");
            assertTrue(mind.compile("!anchor(John);"));
            data.connectContext("Parents");
            long revision = data.getRevision();
            ContextConnection retained = data.dmzTopology().get(0);
            SymbolicCacheFamilyInspection checked = data.inspectSymbolicCacheFamily(mind);
            assertEquals(org.kanger.ContextDependentModelSearchInspection.Status.MODELLED_PENDING,
                    checked.model.status, () -> checked.model.phase + ": " + checked.model.reason);
            checked.requireCurrentModelled(data, mind);
            assertEquals(revision, data.getRevision());
            assertSame(retained, data.dmzTopology().get(0));

            data.disconnectContext("Parents");
            assertThrows(IllegalStateException.class, () -> checked.requireCurrent(data, mind));
            data.connectContext("Parents", "own");
            org.kanger.exception.CommandErrorException grouped = assertThrows(
                    org.kanger.exception.CommandErrorException.class, () -> data.inspectSymbolicCacheFamily(mind));
            assertTrue(grouped.toString().contains("direct ungrouped physical connection"));
            assertEquals(revision, data.getRevision());
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void mixedPrefixConnectionKeepsTheWitnessDependentOnItsUniversal() throws Exception {
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "false");
        try {
            create("Parents", "!@x $y parent(y,x); !@x ~parent(x,x);");
            open("Source");
            assertTrue(mind.compile("!anchor(John); !~note(Forbidden);"));
            data.connectContext("Parents", "own");
            assertEquals(Boolean.TRUE, mind.query("?$y parent(y,John);", null, false));
            assertEquals(Boolean.FALSE, mind.query("?$y @x parent(y,x);", null, false));
            long revision = data.getRevision();
            data.disconnectContext("Parents");
            System.setProperty(flag, "true");
            data.connectContext("Parents", "own");
            assertEquals(Boolean.TRUE, mind.query("?$y parent(y,John);", null, false));
            assertEquals(Boolean.FALSE, mind.query("?$y @x parent(y,x);", null, false));
            assertEquals(revision, data.getRevision());
            assertEquals(1, data.dmzTopology().size());

            long newer = appendRemote("Parents", "!anchor(John);");
            data.switchContextRevision("Parents", newer);
            ContextConnection retained = data.dmzTopology().get(0);
            assertEquals(newer, retained.getTarget().getRevision());
            assertEquals("own", retained.getTrustGroup());
            assertEquals(revision, data.getRevision());
            long opposed = appendRemote("Parents", "!note(Forbidden);");
            org.kanger.exception.StorageLifecycleException rejected = assertThrows(
                    org.kanger.exception.StorageLifecycleException.class,
                    () -> data.switchContextRevision("Parents", opposed));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, rejected.getErrorCode());
            assertSame(retained, data.dmzTopology().get(0));
            assertEquals(revision, data.getRevision());
            long saved = data.saveConnections(mind);
            assertTrue(saved > revision);
            close();
            open("Source");
            assertEquals(saved, data.getRevision());
            ContextConnection reopened = data.dmzTopology().get(0);
            assertEquals(retained.getTarget(), reopened.getTarget());
            assertEquals("own", reopened.getTrustGroup());
            assertEquals(Boolean.TRUE, mind.query("?$y parent(y,John);", null, false));
            assertEquals(Boolean.FALSE, mind.query("?$y @x parent(y,x);", null, false));
            assertTrue(mind.query("!note(John);", null, false));
            long written = data.getRevision();
            assertTrue(written > saved);
            assertEquals(Boolean.TRUE, mind.query("?note(John);", null, false));
            org.kanger.exception.ContextPairConflictException refused = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> mind.query("!parent(John,John);", null, false));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, refused.getErrorCode());
            assertEquals(written, data.getRevision());
            assertEquals(reopened.getTarget(), data.dmzTopology().get(0).getTarget());
            assertEquals(Boolean.FALSE, mind.query("?$y @x parent(y,x);", null, false));
            String privateFact = "!~note(Forbidden);";
            data.applyConnectionCommand(mind, "Parents", privateFact);
            ContextConnection initialized = data.dmzTopology().get(0);
            assertEquals(Collections.singletonList(privateFact), initialized.getInitialization());
            assertEquals(written, data.getRevision());
            org.kanger.exception.ContextPairConflictException privateConflict = assertThrows(
                    org.kanger.exception.ContextPairConflictException.class,
                    () -> data.applyConnectionCommand(mind, "Parents", "!~note(John);"));
            assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_CONFLICT, privateConflict.getErrorCode());
            assertSame(initialized, data.dmzTopology().get(0));
            long initializedRevision = data.saveConnections(mind);
            close();
            open("Source");
            assertEquals(initializedRevision, data.getRevision());
            ContextConnection restored = data.dmzTopology().get(0);
            assertEquals(initialized.getTarget(), restored.getTarget());
            assertEquals(Collections.singletonList(privateFact), restored.getInitialization());
            assertEquals(Boolean.FALSE, restored.layer().query("?note(Forbidden);"));
            assertEquals(Boolean.FALSE, mind.query("?$y @x parent(y,x);", null, false));
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void dependentCacheProofReplaysBothClausesOfAMultiClauseProducer() throws Exception {
        open("Source");
        try {
            String declaration = "!@x enabled(x)->allowed(x), tracked(x);";
            assertTrue(mind.compile(declaration + " !enabled(John);"));
            ContextProductionInventory inventory = ContextProductionInventory.inspect(
                    mind, data.getContextId(), data.getRevision(), true, Collections.emptyList(), 100);
            long producer = originalRule(inventory, declaration);
            long donor = originalRule(inventory, "!enabled(John);");
            Map<String, Integer> outputs = new HashMap<>();
            for (ContextProductionInventory.Row row : inventory.generated) {
                org.kanger.units.Rule result = (org.kanger.units.Rule) mind.getRules().get(row.nativeRule);
                for (org.kanger.interfaces.ICause cause : result.getCauses()) {
                    if (cause.getRule(mind).getId() == producer && cause.getDonor(mind) != null
                            && cause.getDonor(mind).getId() == donor)
                        outputs.put(result.getDomain().getPredicate(mind).getName(mind),
                                org.kanger.ContextDependentCacheAncestryInspection.inspectGroundProjectionBranch(
                                        mind, inventory, row.nativeRule));
                }
            }
            assertEquals(new HashSet<>(Arrays.asList("allowed", "tracked")), outputs.keySet());
            assertEquals(new HashSet<>(Arrays.asList(0, 1)), new HashSet<>(outputs.values()));
            org.kanger.units.Rule original = (org.kanger.units.Rule) mind.getRules().get(producer);
            for (Map.Entry<String, Integer> entry : outputs.entrySet()) {
                String head = null;
                for (org.kanger.units.Domain atom : original.getTree().get(entry.getValue()))
                    if (atom.isAntc()) head = atom.getPredicate(mind).getName(mind);
                assertEquals(entry.getKey(), head);
            }
            org.kanger.ContextDependentCacheProofInspection.Result checked =
                    org.kanger.ContextDependentCacheProofInspection.inspect(mind, inventory);
            assertEquals(org.kanger.ContextDependentCacheProofInspection.Status.INSPECTED, checked.status, checked.reason);
            assertEquals(2, checked.ledger.productRows);
            assertEquals(2, java.nio.ByteBuffer.wrap(checked.proof.bytes()).getInt(4));
            assertEquals(new HashSet<>(outputs.values()), checked.recipe.steps.stream()
                    .map(step -> step.clauseIndex).collect(java.util.stream.Collectors.toSet()));
            assertEquals(inventory.fingerprint, ContextProductionInventory.inspect(
                    mind, data.getContextId(), data.getRevision(), true, Collections.emptyList(), 100).fingerprint);
            User detached = new User();
            Mind primary = new Mind(detached);
            detached.setCurrentMind(primary);
            org.kanger.interfaces.IRule rule = (org.kanger.interfaces.IRule) primary.compileLine(declaration, false, new java.util.LinkedList<>());
            org.kanger.interfaces.IRule seed = (org.kanger.interfaces.IRule) primary.compileLine("!enabled(John);", false, new java.util.LinkedList<>());
            ContextProductionInventory originals = ContextProductionInventory.inspect(
                    primary, data.getContextId(), data.getRevision(), true, Collections.emptyList(), 100);
            org.kanger.ContextDependentReplayInspection.Policy policy =
                    new org.kanger.ContextDependentReplayInspection.Policy(2000000,100,16,1000000,10000);
            List<org.kanger.ContextDependentProductionInspection.Donor> donors = Collections.singletonList(
                    org.kanger.ContextDependentProductionInspection.Donor.original(seed.getId()));
            List<org.kanger.ContextDependentProductionInspection.Step> steps = new java.util.ArrayList<>();
            for (String predicate : Arrays.asList("allowed", "tracked"))
                steps.add(new org.kanger.ContextDependentProductionInspection.Step(
                        rule.getId(), outputs.get(predicate), -1, donors));
            org.kanger.ContextDependentProductionInspection.Request recipe =
                    new org.kanger.ContextDependentProductionInspection.Request(policy,100,steps);
            org.kanger.ContextDependentProductionInspection.Result replay =
                    org.kanger.ContextDependentProductionInspection.inspect(primary, originals, recipe);
            assertEquals("allowed", replay.products.get(0).predicate);
            assertEquals("tracked", replay.products.get(1).predicate);
            assertEquals(rule.getId(), replay.products.get(0).rule.rule);
            assertEquals(rule.getId(), replay.products.get(1).rule.rule);
            org.kanger.ContextDependentProductionReplay.Saved packet =
                    org.kanger.ContextDependentProductionReplay.capture(primary, originals, recipe);
            assertEquals(2, java.nio.ByteBuffer.wrap(packet.bytes()).getInt(4));
            org.kanger.ContextDependentProductionInspection.Result reopened =
                    org.kanger.ContextDependentProductionReplay.reopen(packet.bytes(), packet.pin, policy, 100);
            assertEquals(replay.auditDigest, reopened.auditDigest);
            assertEquals("allowed", reopened.products.get(0).predicate);
            assertEquals("tracked", reopened.products.get(1).predicate);
        } finally {
            close();
        }
    }

    @Test void signedClauseReplayChecksTheOtherClauseForConflicts() throws Exception {
        User detached = new User();
        Mind primary = new Mind(detached);
        detached.setCurrentMind(primary);
        org.kanger.units.Rule rule = (org.kanger.units.Rule) primary.compileLine(
                "!@x enabled(x)->allowed(x), tracked(x);", false, new java.util.LinkedList<>());
        org.kanger.interfaces.IRule donor = (org.kanger.interfaces.IRule) primary.compileLine(
                "!enabled(John);", false, new java.util.LinkedList<>());
        primary.compileLine("!~tracked(John);", false, new java.util.LinkedList<>());
        ContextProductionInventory originals = ContextProductionInventory.inspect(
                primary, new java.util.UUID(0, 1), 1, true, Collections.emptyList(), 100);
        int branch = -1, retained = -1;
        for (int i = 0; i < rule.getTree().size(); i++) {
            List<org.kanger.units.Domain> clause = rule.getTree().get(i);
            for (int j = 0; j < clause.size(); j++) {
                org.kanger.units.Domain atom = clause.get(j);
                if (atom.isAntc() && "allowed".equals(atom.getPredicate(primary).getName(primary))) {
                    branch = i;
                    retained = j;
                }
            }
        }
        assertTrue(branch >= 0);
        org.kanger.ContextDependentReplayInspection.Policy policy =
                new org.kanger.ContextDependentReplayInspection.Policy(2000000,100,16,1000000,10000);
        org.kanger.ContextDependentProductionInspection.Step step =
                new org.kanger.ContextDependentProductionInspection.Step(rule.getId(), branch, retained,
                        Collections.singletonList(org.kanger.ContextDependentProductionInspection.Donor.original(donor.getId())));
        org.kanger.ContextDependentProductionInspection.Request request =
                new org.kanger.ContextDependentProductionInspection.Request(policy, 100, Collections.singletonList(step));
        org.kanger.ContextDependentProductionInspection.Result result =
                org.kanger.ContextDependentProductionInspection.inspect(primary, originals, request);
        assertEquals(1, result.products.size());
        assertEquals("allowed", result.products.get(0).predicate);
        assertEquals(1, result.originalUnitRefutations.size());
        assertEquals(rule.getId(), result.originalUnitRefutations.get(0).constraint.rule);
        assertThrows(IllegalArgumentException.class,
                () -> org.kanger.ContextDependentProductionReplay.capture(primary, originals, request));
    }

    @Test void ordinaryDependentReplayStillUsesAndReadsV1() throws Exception {
        User detached = new User();
        Mind primary = new Mind(detached);
        detached.setCurrentMind(primary);
        org.kanger.interfaces.IRule donor = (org.kanger.interfaces.IRule)
                primary.compileLine("!enabled(John);", false, new java.util.LinkedList<>());
        org.kanger.interfaces.IRule producer = (org.kanger.interfaces.IRule)
                primary.compileLine("!@x enabled(x)->allowed(x);", false, new java.util.LinkedList<>());
        ContextProductionInventory originals = ContextProductionInventory.inspect(
                primary, new java.util.UUID(0, 1), 1, true, Collections.emptyList(), 100);
        org.kanger.ContextDependentReplayInspection.Policy policy =
                new org.kanger.ContextDependentReplayInspection.Policy(2000000,100,16,1000000,10000);
        org.kanger.ContextDependentProductionInspection.Step step =
                new org.kanger.ContextDependentProductionInspection.Step(producer.getId(), Collections.singletonList(
                        org.kanger.ContextDependentProductionInspection.Donor.original(donor.getId())));
        org.kanger.ContextDependentProductionReplay.Saved saved = org.kanger.ContextDependentProductionReplay.capture(
                primary, originals, new org.kanger.ContextDependentProductionInspection.Request(
                        policy, 100, Collections.singletonList(step)));
        assertEquals(1, java.nio.ByteBuffer.wrap(saved.bytes()).getInt(4));
        assertEquals(saved.evidence.auditDigest, org.kanger.ContextDependentProductionReplay.reopen(
                saved.bytes(), saved.pin, policy, 100).auditDigest);
    }

    @Test void dependentConnectDistinguishesConjunctiveHeadsDisjunctionAndConstraints() throws Exception {
        String parents = "!@x $y parent(y,x); !@x ~parent(x,x); ";
        create("Exclusive", parents + "!@x (male(x) || female(x)) && ~(male(x) && female(x));");
        create("Conjunctive", parents + "!@x enabled(x)->allowed(x), tracked(x);");
        create("Split", parents + "!@x enabled(x)->allowed(x); !@x enabled(x)->tracked(x);");
        create("Disjunctive", parents + "!@x male(x) || female(x);");
        create("Constraint", parents + "!@x ~(male(x) && female(x));");
        Path conjunctive = directory.resolve("Conjunctive");
        try (ContextSnapshot pin = ContextSnapshot.open(conjunctive);
             SnapshotMindRuntime runtime = SnapshotMindRuntime.open(conjunctive,
                     new RevisionRef(pin.getContextId(), pin.getRevision()), "Conjunctive")) {
            Mind view = runtime.getMind();
            ContextProductionInventory inventory = ContextProductionInventory.inspect(
                    view, pin.getContextId(), pin.getRevision(), false, Collections.emptyList(), 100);
            org.kanger.ContextDependentRootCacheInspection.Result replay =
                    org.kanger.ContextDependentRootCacheInspection.inspect(view, inventory);
            assertEquals(org.kanger.ContextDependentRootCacheInspection.Status.INSPECTED, replay.status, replay.reason);
        }
        open("Source");
        String flag = "kanger.dumb2.experimental.ordinaryFamilyQualification";
        String prior = System.setProperty(flag, "true");
        try {
            assertTrue(mind.compile("!anchor(John); !enabled(John);"));
            long revision = data.getRevision();
            Map<String, String> refusals = new java.util.LinkedHashMap<>();
            refusals.put("Exclusive", "Single positive Horn head required");
            refusals.put("Disjunctive", "Single positive Horn head required");
            for (Map.Entry<String, String> refusal : refusals.entrySet()) {
                org.kanger.exception.ContextProductionCommitException incomplete = assertThrows(
                        org.kanger.exception.ContextProductionCommitException.class,
                        () -> data.connectContext(refusal.getKey(), "own"));
                assertEquals(org.kanger.enums.StorageLifecycleErrorCode.STORAGE_CONTEXT_INCOMPLETE, incomplete.getErrorCode());
                assertTrue(Arrays.stream(incomplete.getSuppressed()).anyMatch(failure ->
                        failure.getMessage().contains(refusal.getValue())), () -> refusal.getKey() + ": "
                        + Arrays.toString(incomplete.getSuppressed()));
                assertEquals(revision, data.getRevision());
                assertTrue(data.dmzTopology().isEmpty());
            }
            for (String compatible : Arrays.asList("Constraint", "Split", "Conjunctive")) {
                data.connectContext(compatible, "own");
                assertEquals(1, data.dmzTopology().size());
                assertEquals(revision, data.getRevision());
                assertEquals(Boolean.FALSE, mind.query("?$y @x parent(y,x);", null, false));
                if ("Conjunctive".equals(compatible)) {
                    assertEquals(Boolean.TRUE, mind.query("?allowed(John);", null, false));
                    assertEquals(Boolean.TRUE, mind.query("?tracked(John);", null, false));
                }
                if (!"Conjunctive".equals(compatible)) data.disconnectContext(compatible);
            }
            String edit = "!enabled(John);";
            RevisionRef target = data.dmzTopology().get(0).getTarget();
            data.applyConnectionCommand(mind, "Conjunctive", edit);
            assertEquals(revision, data.getRevision());
            long saved = data.saveConnections(mind);
            close();
            open("Source");
            assertEquals(saved, data.getRevision());
            ContextConnection restored = data.dmzTopology().get(0);
            assertEquals(target, restored.getTarget());
            assertEquals(Collections.singletonList(edit), restored.getInitialization());
            assertEquals(Boolean.TRUE, restored.layer().query("?allowed(John);"));
            assertEquals(Boolean.TRUE, restored.layer().query("?tracked(John);"));
            try (SnapshotMindRuntime physical = SnapshotMindRuntime.open(
                    restored.getTargetLocation(), target, "Conjunctive")) {
                assertNotEquals(Boolean.TRUE, physical.getMind().query("?enabled(John);"));
            }
        } finally {
            if (prior == null) System.clearProperty(flag);
            else System.setProperty(flag, prior);
            close();
        }
    }

    @Test void abstractTruthAndMixedQuantifierCounterexampleMatchCommuneOpinion() throws Exception {
        create("natives", "!@x $y parent(y,x); !@x ~parent(x,x); !@x (male(x) || female(x)) && ~(male(x) && female(x)); !@x @y daughter(x,y) -> female(x), child(x,y); !@x @y son(x,y) -> male(x), child(x,y); !@x @y father(x,y) -> male(x), parent(x,y); !@x @y mother(x,y) -> female(x), parent(x,y); !@x @y child(x,y) -> parent(y,x), (male(x) -> son(x,y)), (female(x) -> daughter(x,y)); !@x @y parent(x,y) -> child(y,x), (male(x) -> father(x,y)), (female(x) -> mother(x,y)); !@x @y ~(parent(x,y), parent(y,x)); !@x @y ($z parent(z,x) && parent(z,y)) && x != y -> sibling(x,y); !@x @y ~(sibling(x,y), parent(x,y)); !@x @y sibling(x,y) -> sibling(y,x); !@x @y ($z parent(x,z), parent(y,z)), x != y -> spouse(x,y) || divorced(x,y);");
        create("facts", "!father(John, Tom); !daughter(Sarah, John); !mother(Mary,Sarah); !child(Tom,Mary); !age(John, 37); !age(Tom, 12); !age(Sarah, 4);");
        int index = 0;
        for (String[] order : Arrays.asList(new String[]{"natives", "facts"},
                new String[]{"facts", "natives"})) {
            open("X" + index++);
            try {
                for (String name : order) connect(name);
                long revision = data.getRevision();
                assertEquals(Boolean.TRUE, mind.query("?$x parent(x,John);", null, false));
                assertTrue(mind.getValues().isEmpty());
                assertTrue(mind.getSolutions().isEmpty());
                assertEquals(IContextFederation.FrontierTruth.TRUE,
                        mind.collectContextOpinions(null).get("trust own").getResult().getResultTruth());
                assertEquals(Boolean.FALSE, mind.query("?$x @y parent(x,y);", null, false));
                assertTrue(mind.getValues().isEmpty());
                IContextFederation.QueryResult opinion = mind.collectContextOpinions(null)
                        .get("trust own").getResult();
                assertEquals(IContextFederation.FrontierTruth.FALSE, opinion.getResultTruth());
                assertTrue(opinion.getValues().isEmpty());
                assertEquals(Boolean.FALSE, mind.query("?@x male(x);", null, false));
                assertEquals(new HashSet<>(Arrays.asList("Mary", "Sarah")),
                        mind.getValues().getValues("x").stream().map(Object::toString)
                                .collect(java.util.stream.Collectors.toSet()));
                assertNull(mind.query("?$x missingRelation(x,John);", null, false));
                assertEquals(revision, data.getRevision());
            } finally { close(); }
        }
    }
}
