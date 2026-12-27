package org.kanger;

import java.nio.file.Files;
import java.util.Objects;
import org.kanger.interfaces.IRule;
import org.kanger.storage.DB;

/** CHECK must restore projections without reviving primary authorship. */
public final class KangerCheckCompletenessRunner {
    private static final String COMPOUND = "!a(1)&&b(1);";

    public static void main(String[] args) throws Exception {
        Mind root = fresh();
        compile(root, COMPOUND);
        repeatCheck(root);
        remove(root, COMPOUND);
        query(root, "?a(1);", null);
        query(root, "?b(1);", null);

        Mind independent = fresh();
        String other = "!a(1)&&c(1);";
        compile(independent, COMPOUND + other);
        repeatCheck(independent);
        remove(independent, COMPOUND);
        query(independent, "?a(1);", true);
        query(independent, "?b(1);", null);
        query(independent, "?c(1);", true);
        remove(independent, other);
        query(independent, "?a(1);", null);
        query(independent, "?c(1);", null);

        Mind transaction = fresh();
        compile(transaction, "!a(1);" + COMPOUND);
        long primary = id(transaction, "!a(1);");
        Mind branch = child(transaction);
        Mind nested = child(branch);
        remove(nested, "!a(1);");
        state(nested, primary, true);
        state(branch, primary, false);
        require(branch.commit(nested), "nested commit");
        use(branch);
        state(branch, primary, true);
        repeatCheck(branch);
        remove(branch, COMPOUND);
        query(branch, "?a(1);", null);
        transaction.release(branch);
        use(transaction);
        state(transaction, primary, false);
        repeatCheck(transaction);

        Mind storedRoot = fresh();
        User user = (User) storedRoot.getUser();
        user.setDatabaseDir(Files.createTempDirectory("check-371-dumb").toString());
        new DB().init(user);
        Mind stored = (Mind) storedRoot.useStorage("check");
        use(stored);
        compile(stored, "!a(1);" + COMPOUND);
        long persisted = id(stored, "!a(1);");
        Mind child = child(stored);
        remove(child, "!a(1);");
        state(child, persisted, true);
        require(stored.commit(child), "commit to DUMB");
        use(stored);
        state(stored, persisted, true);
        storedRoot = (Mind) stored.closeStorage();
        use(storedRoot);
        stored = (Mind) storedRoot.useStorage("check");
        use(stored);
        try {
            state(stored, persisted, true);
            repeatCheck(stored);
            remove(stored, COMPOUND);
            query(stored, "?a(1);", null);
            query(stored, "?b(1);", null);
        } finally {
            stored.closeStorage();
        }
        System.out.println("CHECK_COMPLETENESS_PASS");
    }

    private static void repeatCheck(Mind mind) throws Exception {
        for (int i = 0; i < 2; i++) {
            require(mind.queryCheck(false), "CHECK");
            query(mind, "?a(1);", true);
            query(mind, "?b(1);", true);
        }
    }

    private static void state(Mind mind, long id, boolean generated) throws Exception {
        IRule rule = mind.getRules().get(id);
        require(rule != null && !rule.isDeleted(mind) && rule.isGenerated() == generated,
                "unexpected Rule status " + id + " generated expected=" + generated
                        + " actual=" + (rule == null ? "missing" : rule.isGenerated()));
    }

    private static void remove(Mind mind, String origin) throws Exception {
        query(mind, "-rule(" + id(mind, origin) + ");", true);
    }

    private static long id(Mind mind, String origin) throws Exception {
        for (IRule r : mind.getRules()) {
            if (!r.isDeleted(mind) && origin.equals(r.getOrigin())) return r.getId();
        }
        throw new AssertionError("missing " + origin);
    }

    private static Mind fresh() throws Exception {
        Mind mind = new Mind(new User());
        use(mind);
        return mind;
    }

    private static Mind child(Mind parent) throws Exception {
        Mind mind = new Mind(parent);
        use(mind);
        return mind;
    }

    private static void use(Mind mind) {
        ((User) mind.getUser()).setCurrentMind(mind);
    }

    private static void compile(Mind mind, String source) throws Exception {
        require(mind.compile(source, null, false), "compile " + source);
    }

    private static void query(Mind mind, String source, Boolean expected) throws Exception {
        Boolean result = mind.query(source);
        require(Objects.equals(expected, result), source + " expected=" + expected + " actual=" + result);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
