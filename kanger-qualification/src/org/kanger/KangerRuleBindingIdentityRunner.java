/*
 * MIT License
 * Copyright (c) 2026 Dmitry G. Quznetsov
 */
package org.kanger;

import org.kanger.interfaces.IUser;
import org.kanger.storage.DB;
import org.kanger.units.Rule;

import java.nio.file.Files;

/** Regression for declarations shared across several literals of a Rule. */
public final class KangerRuleBindingIdentityRunner {
    private static final String SHARED = "!@x (p(x) && q(x)) -> r(x);";
    private static final String RENAMED = "!@y (q(y) && p(y)) -> r(y);";
    private static final String INDEPENDENT = "!@x @y (p(x) && q(y)) -> r(x);";

    private KangerRuleBindingIdentityRunner() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.setProperty("user.home", Files.createTempDirectory("kanger-rule-binding-").toString());
            test();
        } else {
            // With a shared user.home, execute successive stages in separate JVMs.
            storage(args[0]);
        }
    }

    public static boolean test() throws Exception {
        Mind mind = freshMind();
        compile(mind, SHARED);
        int hash = primary(mind).getHash();
        compile(mind, RENAMED);
        require(count(mind) == 1, "alpha-renaming / literal permutation created a duplicate");
        compile(mind, INDEPENDENT);
        require(count(mind) == 2, "independent universal declarations were merged");
        require(primary(mind).getHash() == hash, "legacy hash bucket changed");
        compile(mind, "!p(1); !q(2);");
        require(Boolean.TRUE.equals(mind.query("?r(1);", null, false)),
                "independent Rule did not produce r(1)");

        Mind existential = freshMind();
        compile(existential, "!$u (p(u) && q(u));");
        compile(existential, "!$v (q(v) && p(v));");
        require(count(existential) == 1, "alpha-equivalent existential Rule duplicated");
        compile(existential, "!$u $v (p(u) && q(v));");
        require(count(existential) == 2, "independent existential declarations were merged");

        System.out.println("RULE_BINDING_IDENTITY_OK");
        return true;
    }

    private static Mind freshMind() throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private static int count(Mind mind) throws Exception {
        int count = 0;
        for (Object item : mind.getRules()) if (!((Rule) item).isGenerated()) count++;
        return count;
    }

    private static Rule primary(Mind mind) throws Exception {
        for (Object item : mind.getRules()) if (!((Rule) item).isGenerated()) return (Rule) item;
        throw new AssertionError("no primary Rule");
    }

    private static void storage(String stage) throws Exception {
        IUser user;
        if ("seed".equals(stage)) {
            user = UserFactory.createUser("binding-storage", "binding-storage");
        } else {
            user = UserFactory.getUser("binding-storage", "binding-storage");
        }
        new DB().init(user);
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        mind = (Mind) mind.useStorage("binding-legacy");
        user.setCurrentMind(mind);

        if ("seed".equals(stage)) {
            compile(mind, SHARED);
            compile(mind, "!p(1); !q(2);");
            require(!Boolean.TRUE.equals(mind.query("?r(1);", null, false)),
                    "shared variable unexpectedly matched different values");
        } else if ("upgrade".equals(stage)) {
            require(!Boolean.TRUE.equals(mind.query("?r(1);", null, false)),
                    "legacy data failed to reopen without semantic drift");
            compile(mind, RENAMED);
            compile(mind, INDEPENDENT);
            require(Boolean.TRUE.equals(mind.query("?r(1);", null, false)),
                    "new Rule failed on legacy storage");
        } else if ("reopen".equals(stage)) {
            require(Boolean.TRUE.equals(mind.query("?r(1);", null, false)),
                    "persisted production missing on reopen");
            compile(mind, RENAMED);
            compile(mind, INDEPENDENT);
            require(Boolean.TRUE.equals(mind.query("?r(1);", null, false)),
                    "identity failed after reopening");
        } else {
            throw new IllegalArgumentException(stage);
        }
        mind.closeStorage();
        System.out.println("RULE_BINDING_STORAGE_" + stage.toUpperCase() + "_OK");
    }

    private static void compile(Mind mind, String text) throws Exception {
        require(mind.compile(text, null, false), "compile failed: " + text);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
