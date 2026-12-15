/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger.storage.dumb2;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.kanger.ContextQualification;
import org.kanger.Mind;
import org.kanger.User;
import org.kanger.interfaces.IRule;

/** Exact literal closure without variable bindings through normal Core entry points. */
public final class ExactConcreteClosureRunner {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("exact-concrete-closure-");
        System.setProperty("user.home", directory.toString());
        for (String[] variant : new String[][] {
                {"a", "b"}, {"a()", "b()"}, {"a(1)", "b(1)"}, {"a(1,R)", "b(1,R)"},
                {"a", "b(1)"}, {"a(1)", "b"}
        }) {
            for (boolean reverse : new boolean[] {false, true}) {
                implication(variant[0], variant[1], reverse, false);
                implication(variant[0], variant[1], reverse, true);
            }
        }
        checkTruth(setup("!a;"), "?a;", Boolean.TRUE);
        checkTruth(setup("!a;"), "?~a;", Boolean.FALSE);
        checkTruth(setup("!a -> b; !a(1);"), "?b;", null);
        checkTruth(setup("!a(1,R) -> b; !a(1,S);"), "?b;", null);
        checkTruth(setup("!a && c -> b; !a;"), "?b;", null);
        checkTruth(setup("!a && c -> b; !a; !c;"), "?b;", Boolean.TRUE);
        checkTruth(setup("!~a -> b; !~a;"), "?b;", Boolean.TRUE);
        checkTruth(setup("!a -> ~b; !a;"), "?b;", Boolean.FALSE);
        checkTruth(setup("!a -> b; !b -> c; !a;"), "?c;", Boolean.TRUE);
        checkTruth(setup("!@x a && c(x) -> b(x); !c(1);"), "?b(1);", null);
        checkTruth(setup("!@x a && c(x) -> b(x); !a; !c(1);"), "?b(1);", Boolean.TRUE);
        checkTruth(setup("!@x a(x) -> b; !a(1);"), "?b;", Boolean.TRUE);
        lifecycle();
        reopen(directory);
        System.out.println("EXACT_CONCRETE_CLOSURE_PASS checks=" + checks);
    }

    private static void implication(String body, String head, boolean reverse, boolean batch) throws Exception {
        String rule = "!" + body + " -> " + head + ";";
        String fact = "!" + body + ";";
        String first = reverse ? fact : rule;
        String second = reverse ? rule : fact;
        Mind mind = batch ? setup(first + second) : setup(first);
        if (!batch) checkTruth(mind, second, Boolean.TRUE);
        IRule initial = production(mind, head);
        require(initial != null && !initial.getCauses().isEmpty(), "stored production has cause: " + head);
        int causeCount = initial.getCauses().size();
        for (org.kanger.interfaces.ICause cause : initial.getCauses()) {
            require(cause.getDonor(mind) != null && cause.getRule(mind) != null,
                    "cause resolves to donor and rule");
        }
        require(mind.getRuleSolves().isEmpty(), "no TSolve for a concrete application");
        for (int repeat = 0; repeat < 3; repeat++) {
            checkTruth(mind, "?" + head + ";", Boolean.TRUE);
            require(ContextQualification.inspect(mind, false).isValid(), "CHECK preserves compatibility");
            IRule current = production(mind, head);
            require(current != null && current.getId() == initial.getId(), "stable generated rule identity");
            require(current.getCauses().size() == causeCount, "stable stored cause count");
            require(mind.getRuleSolves().isEmpty(), "no TSolve from repeated qualification");
        }
        checkTruth(mind, "!~" + head + ";", null);
        checkTruth(mind, "?" + head + ";", Boolean.TRUE);
    }

    private static void lifecycle() throws Exception {
        Mind mind = setup("!a -> b; !c -> b; !a; !c;");
        checkTruth(mind, "-a;", Boolean.TRUE);
        checkTruth(mind, "?b;", Boolean.TRUE);
        checkTruth(mind, "-c;", Boolean.TRUE);
        checkTruth(mind, "?b;", null);
        require(production(mind, "b") == null, "last support withdrawn");
        Mind child = new Mind(mind);
        User user = (User) mind.getUser();
        user.setCurrentMind(child);
        try {
            checkTruth(child, "!a;", Boolean.TRUE);
            require(production(child, "b") != null, "child materializes restored production");
        } finally {
            mind.release(child);
            user.setCurrentMind(mind);
        }
        checkTruth(mind, "?b;", null);
        require(production(mind, "b") == null, "rollback preserves absence of production");
        checkTruth(mind, "!a;", Boolean.TRUE);
        checkTruth(mind, "?b;", Boolean.TRUE);
        Mind reverse = setup("!a -> b; !~b;");
        checkTruth(reverse, "!a;", null);
        checkTruth(reverse, "?a;", Boolean.FALSE);
        checkTruth(reverse, "?b;", Boolean.FALSE);
    }

    private static void reopen(Path directory) throws Exception {
        User user = new User();
        user.setDatabaseDir(directory.toString() + File.separator);
        DB db = new DB();
        db.init(user);
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        mind = (Mind) mind.useStorage("ExactClosure");
        user.setCurrentMind(mind);
        checkTruth(mind, "!a -> b;", Boolean.TRUE);
        checkTruth(mind, "!a;", Boolean.TRUE);
        for (int opening = 0; opening < 2; opening++) {
            mind = (Mind) mind.closeStorage();
            user.setCurrentMind(mind);
            mind = (Mind) mind.useStorage("ExactClosure");
            user.setCurrentMind(mind);
            IRule stored = production(mind, "b");
            require(stored != null && !stored.getCauses().isEmpty(), "reopened production has its cause");
            checkTruth(mind, "?b;", Boolean.TRUE);
            checkTruth(mind, "-a;", Boolean.TRUE);
            checkTruth(mind, "?b;", null);
            checkTruth(mind, "!a;", Boolean.TRUE);
            checkTruth(mind, "?b;", Boolean.TRUE);
        }
        user.setCurrentMind(mind.closeStorage());
    }

    private static Mind setup(String source) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        require(mind.compile(source, null, false), "compile: " + source);
        return mind;
    }

    private static IRule production(Mind mind, String head) throws Exception {
        String rendered = head.contains("(") ? head : head + "()";
        IRule found = null;
        for (IRule rule : mind.getRules()) {
            if (rule.isGenerated() && !rule.isDeleted(mind)
                    && rule.toString().startsWith("!" + rendered.replaceAll(
                            "(?<=\\(|,)1(?=,|\\))", "1.0") + ";")) {
                require(found == null, "single live generated occurrence of " + head);
                found = rule;
            }
        }
        return found;
    }

    private static void checkTruth(Mind mind, String source, Boolean expected) throws Exception {
        Boolean actual = mind.query(source, null, false);
        require(java.util.Objects.equals(expected, actual), source + " expected " + expected + ", got " + actual);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
        checks++;
    }
}
