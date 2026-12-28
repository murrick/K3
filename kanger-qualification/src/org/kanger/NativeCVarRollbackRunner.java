package org.kanger;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.kanger.exception.ParseErrorException;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;

/** Checks the open Mind before root settlement can hide a leaked declaration. */
public final class NativeCVarRollbackRunner {
    private static final String SCOPED = "!@a $u rel(a,u);";

    public static void main(String[] args) throws Exception {
        Mind root = root();
        Mind work = use(new Mind(root));
        require(Boolean.TRUE.equals(work.query(SCOPED, null, false)), "initial assertion");
        graph(work);
        List<Long> rules = rules(work);
        List<Long> witnesses = witnesses(work);
        for (int i = 0; i < 3; i++) {
            require(work.query(SCOPED, null, false) == null, "duplicate ACCEPT result");
            unchanged(work, rules, witnesses);
            require(work.compile(SCOPED, null, false), "duplicate compile result");
            unchanged(work, rules, witnesses);
        }
        // Keep the accepted fixture in an open frame for the remaining controls.
        require(work.query("?@a $u missing(a,u);", null, false) == null, "absent quantified QUERY");
        unchanged(work, rules, witnesses);
        try {
            work.compile("!@a $u partial(a,u); !@x @x p(x);", null, false);
            throw new AssertionError("invalid batch unexpectedly compiled");
        } catch (ParseErrorException expected) {
            unchanged(work, rules, witnesses);
        }

        require(work.compile("!p(1);", null, false), "collision fixture");
        rules = rules(work);
        for (String rejected : new String[]{"!$u (rel(u,u)&&~p(1));", "!@a $u (rel(a,u)&&~p(1));"}) {
            require(work.query(rejected, null, false) == null, "contradictory assertion accepted");
            unchanged(work, rules, witnesses);
        }

        Mind child = use(new Mind(work));
        require(child.compile("!@a $u discarded(a,u); !@x discarded(1,x)->seen(x);", null, false),
                "nested assertion with carrier");
        graph(child);
        work.release(child);
        use(work);
        require(work.query("?$x seen(x);", null, false) == null, "rolled-back carrier remains usable");
        unchanged(work, rules, witnesses);
        Mind sibling = use(new Mind(root));
        require(sibling.compile("!@a $u sibling(a,u);", null, false), "sibling assertion");
        List<Long> siblingWitnesses = lexicalWitnesses(sibling);
        require(!siblingWitnesses.isEmpty(), "missing sibling declaration");
        use(work);
        child = use(new Mind(work));
        require(child.compile("!@a $u sibling_test(a,u);", null, false), "sibling rollback fixture");
        work.release(child);
        require(lexicalWitnesses(sibling).equals(siblingWitnesses), "rollback damaged sibling declaration");
        root.release(sibling);
        use(work);
        unchanged(work, rules, witnesses);

        child = use(new Mind(work));
        require(child.compile("!@a $u committed(a,u);", null, false), "nested commit fixture");
        require(work.commit(child), "nested commit");
        use(work);
        graph(work);
        require(Boolean.TRUE.equals(work.query("?$x committed(1,x);", null, false)), "committed scope missing");
        graph(work);
        require(root.commit(work), "outer commit");
        use(root);
        graph(root);
        require(Boolean.TRUE.equals(root.query("?$x committed(1,x);", null, false)), "outer commit lost declaration");
        graph(root);
        System.out.println("NATIVE_CVAR_ROLLBACK_MEMORY_PASS");

        if (args.length == 1) verifyStorage(args[0]);
    }

    private static void verifyStorage(String provider) throws Exception {
        Mind root = root();
        User user = (User) root.getUser();
        user.setDatabaseDir(Files.createTempDirectory("cvar-rollback-store").toString());
        Object db = Class.forName(provider).getConstructor().newInstance();
        db.getClass().getMethod("init", org.kanger.interfaces.IUser.class).invoke(db, user);
        Mind storage = use((Mind) root.useStorage("scope"));
        Mind work = use(new Mind(storage));
        require(work.compile(SCOPED, null, false), "stored fixture");
        List<Long> rules = rules(work);
        List<Long> terms = witnesses(work);
        require(work.compile(SCOPED, null, false), "stored duplicate");
        unchanged(work, rules, terms);
        require(work.query("?@a $u missing(a,u);", null, false) == null, "stored QUERY");
        unchanged(work, rules, terms);
        require(storage.commit(work), "storage commit");
        use(storage);
        graph(storage);
        root = use((Mind) storage.closeStorage());
        storage = use((Mind) root.useStorage("scope"));
        try {
            graph(storage);
            require(Boolean.TRUE.equals(storage.query("?$x rel(1,x);", null, false)), "reopen lost assertion");
            graph(storage);
        } finally {
            storage.closeStorage();
        }
        System.out.println("NATIVE_CVAR_ROLLBACK_REOPEN_PASS " + provider);
    }

    private static List<Long> lexicalWitnesses(Mind mind) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (ITerm term : mind.getTerms()) {
            if (!(term instanceof org.kanger.units.Term) || !term.isCVariable()) continue;
            org.kanger.units.Term value = (org.kanger.units.Term) term;
            if (mind.getRules().get(value.getRuleId()) != null) ids.add(term.getId());
        }
        return ids;
    }

    private static List<Long> witnesses(Mind mind) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (ITerm term : mind.getTerms()) if (term.isCVariable() && !term.isDeleted(mind)) ids.add(term.getId());
        return ids;
    }

    private static List<Long> rules(Mind mind) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (IRule rule : mind.getRules()) if (!rule.isDeleted(mind)) ids.add(rule.getId());
        return ids;
    }

    private static void unchanged(Mind mind, List<Long> rules, List<Long> witnesses) throws Exception {
        graph(mind);
        require(rules.equals(rules(mind)), "Rule identities changed after rollback");
        require(witnesses.equals(witnesses(mind)), "CVar identities changed after rollback");
    }

    private static void graph(Mind mind) throws Exception {
        CanonicalCVarInstance.validateStoredGraph(mind);
    }

    private static Mind root() throws Exception { return use(new Mind(new User())); }

    private static Mind use(Mind mind) {
        ((User) mind.getUser()).setCurrentMind(mind);
        return mind;
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
