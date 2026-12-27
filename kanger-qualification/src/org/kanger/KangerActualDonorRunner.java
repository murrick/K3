package org.kanger;

import java.nio.file.Files;
import java.util.Objects;
import java.util.HashMap;
import java.util.Map;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.storage.DB;

public final class KangerActualDonorRunner {
    private static final String RULE = "!@x a(x)->b(9);";
    private static final String FIRST = "!a(1);";
    private static final String SECOND = "!a(2);";
    private static final String HEAD = "!b(9);";

    public static void main(String[] args) throws Exception {
        Mind root = use(new Mind(new User()));
        User user = (User) root.getUser();
        for (boolean factFirst : new boolean[]{true, false}) {
            Mind mind = use(new Mind(new User()));
            compile(mind, factFirst ? FIRST : RULE);
            compile(mind, factFirst ? RULE : FIRST);
            donors(mind, HEAD, RULE, FIRST);
            check(mind);
            donors(mind, HEAD, RULE, FIRST);
        }

        Mind incremental = use(new Mind(new User()));
        String otherRule = "!@x c(x)->b(9);";
        String otherFact = "!c(7);";
        compile(incremental, RULE + FIRST);
        long original = record(incremental, HEAD).getId();
        compile(incremental, SECOND);
        donors(incremental, HEAD, RULE, FIRST, SECOND);
        compile(incremental, otherRule);
        Mind alternative = use(new Mind(incremental));
        compile(alternative, otherFact);
        Map<Long, Long> alternatives = new HashMap<>();
        long firstRule = record(alternative, RULE).getId();
        alternatives.put(record(alternative, FIRST).getId(), firstRule);
        alternatives.put(record(alternative, SECOND).getId(), firstRule);
        alternatives.put(record(alternative, otherFact).getId(), record(alternative, otherRule).getId());
        donorPairs(alternative, HEAD, alternatives);
        check(alternative);
        donorPairs(alternative, HEAD, alternatives);
        require(record(alternative, HEAD).getId() == original, "canonical production ID after CHECK");
        donors(incremental, HEAD, RULE, FIRST, SECOND);
        incremental.release(alternative);
        donors(incremental, HEAD, RULE, FIRST, SECOND);

        Mind local = use(new Mind(new User()));
        String guarded = "!@x (a(x)&&c(x))->b(9);";
        compile(local, guarded + FIRST + SECOND + "!c(1);!c(3);!foreign(9);");
        donors(local, HEAD, guarded, FIRST, "!c(1);");
        check(local);
        donors(local, HEAD, guarded, FIRST, "!c(1);");

        remove(local, "!c(1);");
        query(local, "?b(9);", null);

        Mind rotations = use(new Mind(new User()));
        String variableHead = "!@x a(x)->b(x);";
        compile(rotations, variableHead + FIRST + SECOND);
        donors(rotations, "!b(1);", variableHead, FIRST);
        donors(rotations, "!b(2);", variableHead, SECOND);
        check(rotations);
        donors(rotations, "!b(1);", variableHead, FIRST);
        donors(rotations, "!b(2);", variableHead, SECOND);

        user.setDatabaseDir(Files.createTempDirectory("donor-371-dumb").toString());
        new DB().init(user);
        Mind stored = use((Mind) root.useStorage("donor"));
        compile(stored, RULE + FIRST + SECOND);
        donors(stored, HEAD, RULE, FIRST, SECOND);
        check(stored);
        donors(stored, HEAD, RULE, FIRST, SECOND);

        Mind outer = use(new Mind(stored));
        Mind inner = use(new Mind(outer));
        remove(inner, FIRST);
        donors(inner, HEAD, RULE, SECOND);
        donors(outer, HEAD, RULE, FIRST, SECOND);
        require(outer.commit(inner), "nested commit");
        use(outer);
        donors(outer, HEAD, RULE, SECOND);
        stored.release(outer);
        use(stored);
        donors(stored, HEAD, RULE, FIRST, SECOND);

        Mind committed = use(new Mind(stored));
        remove(committed, SECOND);
        require(stored.commit(committed), "commit to DUMB");
        use(stored);
        donors(stored, HEAD, RULE, FIRST);
        stored = reopen(stored);
        donors(stored, HEAD, RULE, FIRST);
        check(stored);
        donors(stored, HEAD, RULE, FIRST);
        remove(stored, FIRST);
        query(stored, "?b(9);", null);
        stored = reopen(stored);
        query(stored, "?b(9);", null);
        stored.closeStorage();
        System.out.println("ACTUAL_DONOR_PASS");
    }

    private static Mind reopen(Mind stored) throws Exception {
        Mind root = use((Mind) stored.closeStorage());
        return use((Mind) root.useStorage("donor"));
    }

    private static Mind use(Mind mind) {
        ((User) mind.getUser()).setCurrentMind(mind);
        return mind;
    }

    private static void donors(Mind mind, String head, String owner, String... sources) throws Exception {
        use(mind);
        Map<Long, Long> expected = new HashMap<>();
        long ownerId = record(mind, owner).getId();
        for (String source : sources) expected.put(record(mind, source).getId(), ownerId);
        donorPairs(mind, head, expected);
    }

    private static void donorPairs(Mind mind, String head, Map<Long, Long> expected) throws Exception {
        use(mind);
        IRule product = record(mind, head);
        require(product.isGenerated(), "expected generated " + head);
        Map<Long, Long> actual = new HashMap<>();
        for (ICause cause : product.getCauses()) {
            IRule donor = cause.getDonor(mind);
            require(donor != null && !donor.isDeleted(mind), "missing or obsolete donor for " + head);
            actual.put(donor.getId(), cause.getRule(mind).getId());
        }
        require(actual.equals(expected) && product.getCauses().size() == expected.size(),
                head + " expected donor/rule pairs " + expected + ", got " + actual);
    }

    private static IRule record(Mind mind, String source) throws Exception {
        for (IRule rule : mind.getRules()) {
            if (!rule.isDeleted(mind) && source.equals(rule.getOrigin().replace(".0", ""))) return rule;
        }
        throw new AssertionError("missing " + source);
    }

    private static void remove(Mind mind, String source) throws Exception {
        query(mind, "-rule(" + record(mind, source).getId() + ");", true);
    }

    private static void compile(Mind mind, String source) throws Exception {
        require(mind.compile(source, null, false), "compile " + source);
    }

    private static void check(Mind mind) throws Exception {
        require(mind.queryCheck(false), "CHECK");
    }

    private static void query(Mind mind, String source, Boolean expected) throws Exception {
        require(Objects.equals(expected, mind.query(source)), source);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
