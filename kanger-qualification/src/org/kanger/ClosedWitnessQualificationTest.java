package org.kanger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kanger.command.CommandParser;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Rule;
import org.kanger.units.Term;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClosedWitnessQualificationTest {
    private static final String ORIGIN = "!$u $v origin(u,u,v);";
    private static final String TUPLE = "!@x @y origin(x,x,y)->tuple(x,x,y);";
    private static final String NEXT = "!@x @y tuple(x,x,y)->next(x,y);";
    private static final String QUERY = "?$x $y next(x,y);";

    @TempDir Path directory;

    private Mind newMind(User user) throws Exception {
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private Mind current(User user) {
        return (Mind) user.getCurrentMind();
    }

    private void command(User user, String command) throws Exception {
        assertTrue(new CanonicalCommandProcessor().execute(new CommandParser().parse(command), user).isSuccess());
    }

    @Test
    void closedProductionsHaveNativeCausesBeforeCheck() throws Exception {
        Mind mind = newMind(new User());
        assertTrue(mind.compile(ORIGIN + TUPLE + NEXT));
        assertChain(mind);
    }

    @Test
    void repeatedCheckDoesNotDependOnUnrelatedScopedDeclaration() throws Exception {
        for (String unrelated : Arrays.asList("", "!@a $u unrelated(a,u);")) {
            for (boolean queryFirst : new boolean[]{false, true}) {
                Mind mind = newMind(new User());
                assertTrue(mind.compile(ORIGIN + TUPLE + NEXT + unrelated));
                Map<Long, List<Long>> before = assertChain(mind);
                if (queryFirst) assertEquals(Boolean.TRUE, mind.query(QUERY));
                assertEquals(Boolean.TRUE, mind.query("?"));
                assertEquals(before, assertChain(mind));
                assertEquals(Boolean.TRUE, mind.query("?"));
                assertEquals(before, assertChain(mind));
                assertEquals(Boolean.TRUE, mind.query(QUERY));
                assertTrue(mind.getValues().isEmpty());
            }
        }
    }

    @Test
    void mixedConcreteAndAbstractHeadKeepsItsPrimaryRoots() throws Exception {
        Mind mind = newMind(new User());
        String basis = "!@x @y origin(x,x,y)->mixed(1,x,y);";
        assertTrue(mind.compile(ORIGIN + basis));
        IRule origin = primary(mind, ORIGIN);
        IRule initial = only(productions(mind, "!mixed("));
        assertEquals(Boolean.TRUE, mind.query("?"));
        IRule rebuilt = only(productions(mind, "!mixed("));
        assertEquals(initial.getId(), rebuilt.getId());
        assertEquals(arguments(mind, origin).get(0), arguments(mind, rebuilt).get(1));
        assertEquals(arguments(mind, origin).get(2), arguments(mind, rebuilt).get(2));
        assertCause(mind, rebuilt, basis, origin);
    }

    @Test
    void committedAndRolledBackRetractionsSurviveReopen() throws Exception {
        User user = new User();
        user.setDatabaseDir(directory.toString());
        org.kanger.storage.dumb2.DB storage = new org.kanger.storage.dumb2.DB();
        storage.init(user);
        try {
            user.setCurrentMind(newMind(user).useStorage("closed-witness"));
            assertTrue(current(user).compile(ORIGIN + TUPLE + NEXT));
            Map<Long, List<Long>> first = assertChain(current(user));

            command(user, "transaction start");
            retractOrigin(current(user));
            command(user, "transaction rollback");
            assertEquals(first, assertChain(current(user)));

            user.setCurrentMind(current(user).closeStorage());
            user.setCurrentMind(current(user).useStorage("closed-witness"));
            assertEquals(first, assertChain(current(user)));
            assertEquals(Boolean.TRUE, current(user).query("?"));
            assertEquals(first, assertChain(current(user)));

            command(user, "transaction start");
            retractOrigin(current(user));
            command(user, "commit");
            assertNull(current(user).query(QUERY));
            user.setCurrentMind(current(user).closeStorage());
            user.setCurrentMind(current(user).useStorage("closed-witness"));
            assertNull(current(user).query(QUERY));
            assertTrue(productions(current(user), "!next(").isEmpty());

            assertTrue(current(user).compile(ORIGIN));
            Map<Long, List<Long>> restored = assertChain(current(user));
            assertEquals(Boolean.TRUE, current(user).query("?"));
            assertEquals(restored, assertChain(current(user)));
            user.setCurrentMind(current(user).closeStorage());
            user.setCurrentMind(current(user).useStorage("closed-witness"));
            assertEquals(restored, assertChain(current(user)));
            assertEquals(Boolean.TRUE, current(user).query(QUERY));
        } finally {
            if (!storage.isClosed()) user.setCurrentMind(current(user).closeStorage());
        }
    }

    @Test
    void jointAndAlternativeCausesRetainTheActualPrimaryDonor() throws Exception {
        Mind mind = newMind(new User());
        String basis = "!@x @y @z (origin(x,x,y,z) && (gate(1)||gate(2)))->tuple(x,x,y);";
        String origins = "!$u $v origin(u,u,v,1); !$u $v origin(u,u,v,2);";
        assertTrue(mind.compile(origins + basis + "!gate(1); !gate(2);"));
        assertIndependentGroups(mind, basis, 2);
        assertEquals(Boolean.TRUE, mind.query("?"));
        assertIndependentGroups(mind, basis, 2);
        assertEquals(Boolean.TRUE, mind.query("-gate(1);"));
        assertIndependentGroups(mind, basis, 1);
    }

    @Test
    void revivalDoesNotRetainReferencesToDiscardedConjunctionProjections() throws Exception {
        Mind mind = newMind(new User());
        String origin = "!$u $v (origin(u,u,v)&&tag(v));";
        assertTrue(mind.compile(origin + TUPLE));
        IRule initial = only(productions(mind, "!tuple("));
        assertEquals(2, initial.getCauses().size());
        assertEquals(Boolean.TRUE, mind.query("?"));
        IRule rebuilt = only(productions(mind, "!tuple("));
        assertEquals(initial.getId(), rebuilt.getId());
        IRule source = primary(mind, origin);
        IRule projection = only(productions(mind, "!origin("));
        assertEquals(arguments(mind, source), arguments(mind, projection));
        assertEquals(2, rebuilt.getCauses().size());
        List<Long> expectedDonors = new ArrayList<>(Arrays.asList(source.getId(), projection.getId()));
        for (ICause cause : rebuilt.getCauses()) {
            IRule basis = cause.getRule(mind);
            assertNotNull(basis);
            assertFalse(basis.isDeleted(mind));
            assertEquals(TUPLE, basis.getOrigin());
            IRule donor = only(cause.getDonors(mind));
            assertNotNull(donor);
            assertFalse(donor.isDeleted(mind));
            assertTrue(expectedDonors.remove(Long.valueOf(donor.getId())));
        }
        assertTrue(expectedDonors.isEmpty());

        assertEquals(Boolean.TRUE, mind.query("-rule(" + source.getId() + ");"));
        assertTrue(productions(mind, "!origin(").isEmpty());
        assertTrue(productions(mind, "!tuple(").isEmpty());
        assertEquals(Boolean.TRUE, mind.query("?"));
        assertNull(mind.query("?$x $y tuple(x,x,y);"));
    }

    private static void assertIndependentGroups(Mind mind, String basis, int alternatives) throws Exception {
        List<IRule> tuples = productions(mind, "!tuple(");
        assertEquals(2, tuples.size());
        List<Long> origins = new ArrayList<>();
        for (IRule tuple : tuples) {
            assertEquals(alternatives, tuple.getCauses().size());
            long owner = ((Term) arguments(mind, tuple).get(0)).getRuleId();
            origins.add(owner);
            List<String> gates = new ArrayList<>();
            for (ICause cause : tuple.getCauses()) {
                assertEquals(basis, cause.getRule(mind).getOrigin());
                List<IRule> donors = cause.getDonors(mind);
                assertEquals(2, donors.size());
                assertTrue(donors.stream().anyMatch(donor -> donor.getId() == owner));
                for (IRule donor : donors) if (donor.getId() != owner) gates.add(donor.getOrigin());
            }
            assertTrue(gates.contains("!gate(2);"));
            assertEquals(alternatives == 2, gates.contains("!gate(1);"));
        }
        assertNotEquals(origins.get(0), origins.get(1));
    }

    private static void retractOrigin(Mind mind) throws Exception {
        IRule origin = primary(mind, ORIGIN);
        assertEquals(Boolean.TRUE, mind.query("-rule(" + origin.getId() + ");"));
        assertNull(mind.query(QUERY));
        assertTrue(productions(mind, "!tuple(").isEmpty());
        assertTrue(productions(mind, "!next(").isEmpty());
    }

    private static Map<Long, List<Long>> assertChain(Mind mind) throws Exception {
        IRule origin = primary(mind, ORIGIN);
        IRule tuple = only(productions(mind, "!tuple("));
        IRule next = only(productions(mind, "!next("));
        List<ITerm> source = arguments(mind, origin);
        assertEquals(source, arguments(mind, tuple));
        assertEquals(Arrays.asList(source.get(0), source.get(2)), arguments(mind, next));
        assertEquals(source.get(0).getId(), source.get(1).getId());
        assertNotEquals(source.get(0).getId(), source.get(2).getId());
        assertCause(mind, tuple, TUPLE, origin);
        assertCause(mind, next, NEXT, tuple);
        Map<Long, List<Long>> snapshot = new LinkedHashMap<>();
        snapshot.put(tuple.getId(), Arrays.asList(origin.getId(), source.get(0).getId(), source.get(2).getId()));
        snapshot.put(next.getId(), Arrays.asList(tuple.getId()));
        return snapshot;
    }

    private static void assertCause(Mind mind, IRule result, String basis, IRule donor) throws Exception {
        ICause cause = only(new ArrayList<>(result.getCauses()));
        assertEquals(basis, cause.getRule(mind).getOrigin());
        assertEquals(donor.getId(), only(cause.getDonors(mind)).getId());
    }

    private static IRule primary(Mind mind, String origin) throws Exception {
        List<IRule> matching = new ArrayList<>();
        for (IRule rule : mind.getRules()) {
            if (!rule.isDeleted(mind) && !rule.isGenerated() && origin.equals(rule.getOrigin())) matching.add(rule);
        }
        return only(matching);
    }

    private static List<IRule> productions(Mind mind, String prefix) throws Exception {
        List<IRule> matching = new ArrayList<>();
        for (IRule rule : mind.getRules()) {
            if (!rule.isDeleted(mind) && rule.isGenerated() && rule.getOrigin().startsWith(prefix)) matching.add(rule);
        }
        return matching;
    }

    private static List<ITerm> arguments(Mind mind, IRule rule) throws Exception {
        List<ITerm> terms = new ArrayList<>();
        for (org.kanger.interfaces.IArgument arg : ((Rule) rule).getDomain().getArguments()) {
            terms.add(arg.getValue(mind));
        }
        return terms;
    }

    private static <T> T only(List<T> items) {
        assertEquals(1, items.size(), items::toString);
        return items.get(0);
    }
}
