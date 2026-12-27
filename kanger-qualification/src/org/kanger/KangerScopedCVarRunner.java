package org.kanger;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.kanger.interfaces.IRule;
import org.kanger.storage.DB;
import org.kanger.units.Rule;

public final class KangerScopedCVarRunner {
    private static final String SCOPED = "!@a $u @b rel(a,u,b);";
    private static final String RULES = "!@x rel(1,x,10)->left(x,7);"
            + "!@x rel(1,x,20)->right(x,7); !@x rel(2,x,10)->other(x,7);"
            + "!@x left(x,7)&&right(x,7)->same(1); !@x left(x,7)&&other(x,7)->cross(1);";

    public static void main(String[] args) throws Exception {
        pair("!@a @u ~(rel(a,u,1) && rel(a,u,2));", false);
        pair("!@u ~(rel(1,u,1) && rel(2,u,1));", true);
        Mind query = fresh();
        compile(query, "!@a $u rel(a,u);");
        answer(query, "?$x rel(1,x)&&rel(2,x);", null);
        answer(query, "?$x rel(1,x)&&rel(1,x);", true);
        Mind shared = fresh();
        compile(shared, "!$u @a rel(a,u);");
        answer(shared, "?$x rel(1,x)&&rel(2,x);", true);
        Mind independent = fresh();
        compile(independent, "!$u p(u); !$v q(v);");
        answer(independent, "?$x p(x)&&q(x);", null);
        Mind mixedScope = fresh();
        compile(mixedScope, "!$u @a $v @b $w rel(u,a,v,b,w);"
                + "!@x @y @z rel(x,1,y,10,z)->tuple(x,x,y,z);");
        answer(mixedScope, "?$x $y $z tuple(x,x,y,z);", true);
        require(mixedScope.queryCheck(false), "mixed independent/dependent CHECK");
        answer(mixedScope, "?$x $y $z tuple(x,x,y,z);", true);

        Mind nestedWitness = fresh();
        compile(nestedWitness, "!@a $u rel(a,u); !@a $v outer(a,v); !@x rel(1,x)->hit(x);"
                + "!@x @y hit(x)&&outer(x,y)->nested(y,7);");
        long nestedId = witness(nestedWitness, "nested");
        require(nestedWitness.queryCheck(false), "nested witness CHECK");
        require(nestedId == witness(nestedWitness, "nested"), "unstable nested reference");

        Mind self = fresh();
        compile(self, "!@a $u (rel(a,u)&&~rel(u,a));");
        Mind memory = fresh();
        compile(memory, SCOPED + RULES);
        long[] keys = checkMixed(memory);
        require(memory.queryCheck(false), "CHECK");
        sameIds(keys, checkMixed(memory));
        withdraw(memory);

        Path directory = Files.createTempDirectory("cvar-371");
        Mind root = fresh();
        User user = (User) root.getUser();
        user.setDatabaseDir(directory.toString() + java.io.File.separator);
        new DB().init(user);
        Mind db = open(root);
        Mind draft = new Mind(db);
        user.setCurrentMind(draft);
        compile(draft, SCOPED + RULES);
        checkMixed(draft);
        db.release(draft);
        user.setCurrentMind(db);
        answer(db, "?same(1);", null);

        Mind outer = new Mind(db);
        Mind nested = new Mind(outer);
        user.setCurrentMind(nested);
        compile(nested, SCOPED + RULES);
        keys = checkMixed(nested);
        require(outer.commit(nested), "nested commit");
        user.setCurrentMind(outer);
        sameIds(keys, checkMixed(outer));
        require(db.commit(outer), "storage commit");
        user.setCurrentMind(db);
        sameIds(keys, checkMixed(db));
        root = (Mind) db.closeStorage();
        db = open(root);
        sameIds(keys, checkMixed(db));
        require(db.queryCheck(false), "reopened CHECK");
        sameIds(keys, checkMixed(db));
        withdraw(db);
        root = (Mind) db.closeStorage();
        db = open(root);
        answer(db, "?same(1);", null);
        answer(db, "?$x left(x,7);", null);
        root = (Mind) db.closeStorage();

        Path data = directory.resolve("scope.store");
        try (RandomAccessFile old = new RandomAccessFile(data.toFile(), "rw")) {
            old.writeShort(0x0103);
        }
        Path index = directory.resolve("scope.index");
        Path integrity = directory.resolve("scope.integrity");
        byte[] before = Files.readAllBytes(data);
        byte[] indexBefore = Files.readAllBytes(index);
        byte[] manifestBefore = Files.readAllBytes(integrity);
        try {
            open(root);
            throw new AssertionError("legacy DUMB header accepted");
        } catch (org.kanger.exception.StorageLifecycleException failure) {
            require(failure.getErrorCode() == org.kanger.enums.StorageLifecycleErrorCode.STORAGE_FORMAT_INCOMPATIBLE
                    && failure.toString().contains("recreate from primary assertions"), "incompatible diagnostic " + failure);
        }
        require(java.util.Arrays.equals(before, Files.readAllBytes(data)), "legacy data modified");
        require(java.util.Arrays.equals(indexBefore, Files.readAllBytes(index)), "legacy index modified");
        require(java.util.Arrays.equals(manifestBefore, Files.readAllBytes(integrity)), "legacy manifest modified");
        System.out.println("SCOPED_CVAR_PASS collisions, query, mixed witnesses, CHECK, retraction, nested transactions and DUMB reopen");
    }

    private static Mind open(Mind root) throws Exception {
        Mind stored = (Mind) root.useStorage("scope");
        ((User) stored.getUser()).setCurrentMind(stored);
        return stored;
    }

    private static void pair(String constraint, boolean accepted) throws Exception {
        for (boolean reverse : new boolean[]{true, false}) {
            Mind mind = fresh();
            compile(mind, reverse ? constraint : SCOPED);
            require(mind.compile(reverse ? SCOPED : constraint, null, false) == accepted,
                    "collision expected acceptance=" + accepted + ", reverse=" + reverse);
        }
    }

    private static long[] checkMixed(Mind mind) throws Exception {
        answer(mind, "?$x rel(1,x,10)&&rel(1,x,20);", true);
        answer(mind, "?$x rel(1,x,10)&&rel(2,x,10);", null);
        answer(mind, "?same(1);", true);
        answer(mind, "?cross(1);", null);
        long left = witness(mind, "left");
        long right = witness(mind, "right");
        long other = witness(mind, "other");
        require(left == right && left != other, "witness identity");
        return new long[]{left, other};
    }

    private static void withdraw(Mind mind) throws Exception {
        long id = -1;
        for (IRule r : mind.getRules()) if (SCOPED.equals(r.getOrigin())) id = r.getId();
        require(id >= 0, "source missing");
        answer(mind, "-rule(" + id + ");", true);
        answer(mind, "?same(1);", null);
        answer(mind, "?$x left(x,7);", null);
    }

    private static long witness(Mind mind, String predicate) throws Exception {
        for (IRule r : mind.getRules()) {
            if (r.isGenerated() && r.isStored() && !r.isDeleted(mind)
                    && predicate.equals(((Rule) r).getDomain().getPredicate(mind).getName(mind))) {
                org.kanger.interfaces.ITerm value = ((Rule) r).getDomain().get(0).getValue(mind);
                require(CanonicalCVarInstance.isCarrier(value), "missing instance for " + predicate);
                return value.getId();
            }
        }
        throw new AssertionError("missing production " + predicate);
    }

    private static void sameIds(long[] before, long[] after) {
        require(java.util.Arrays.equals(before, after), "unstable carrier IDs");
    }

    private static Mind fresh() throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        return mind;
    }

    private static void compile(Mind mind, String text) throws Exception {
        require(mind.compile(text, null, false), "compile " + text);
    }

    private static void answer(Mind mind, String text, Boolean expected) throws Exception {
        Boolean result = mind.query(text);
        require(Objects.equals(expected, result), text + " expected=" + expected + " actual=" + result);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
