package org.kanger;

import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import org.kanger.enums.StorageLifecycleErrorCode;
import org.kanger.exception.StorageLifecycleException;
import org.kanger.factory.DictionaryFactory;
import org.kanger.interfaces.ITerm;
import org.kanger.storage.DB;
import org.kanger.interfaces.internal.IBase;
import org.kanger.interfaces.internal.IStep;
import org.kanger.units.Term;

public final class KangerScopedStorageRecoveryRunner {
    public static void main(String[] args) throws Exception {
        User user = new User();
        user.setDatabaseDir(Files.createTempDirectory("kanger-storage-recovery").toString());
        DB data = new DB();
        data.init(user);
        Mind root = use(user, new Mind(user));
        Mind stored = use(user, (Mind) root.useStorage("corrupt"));
        require(stored.compile("!@a $u rel(a,u); !@x rel(1,x)->hit(x);", null, false),
                "create scoped production");
        Long carrier = null;
        for (ITerm term : stored.getTerms()) {
            if (CanonicalCVarInstance.isCarrier(term)) {
                carrier = term.getId();
                break;
            }
        }
        require(carrier != null, "fixture did not persist a carrier");
        root = use(user, (Mind) stored.closeStorage());

        // Store an invalid witness reference while preserving the physical chain.
        data.use("corrupt");
        IBase dictionary = data.getBase(DictionaryFactory.SCHEMA);
        IStep record = dictionary.get(carrier);
        Term witness = (Term) record.getData(root);
        MalformedWitness.breakEnvironment(witness);
        record.setData(witness);
        dictionary.update(record);
        data.close();

        reject(root, user);
        require(root.compile("!memory(7);", null, false), "memory write after rejected open");
        require(Boolean.TRUE.equals(root.query("?memory(7);")), "memory query after rejected open");

        reject(root, user);
        require(Boolean.TRUE.equals(root.query("?memory(7);")), "offline U0 survives rejected rebase");
        Mind child = new Mind(root);
        use(user, child);
        require(child.compile("!pending(8);", null, false), "pending write");
        reject(child, user);
        Mind restored = (Mind) user.getCurrentMind();
        require(restored.getTransactionLevel() == 1, "pending stack restored");
        require(Boolean.TRUE.equals(restored.query("?pending(8);")), "pending assertion restored");
        root = (Mind) restored.getNext();
        root.release(restored);
        use(user, root);

        stored = use(user, (Mind) root.useStorage("healthy"));
        require(stored.compile("!healthy(9);", null, false), "healthy database write");
        require(Boolean.TRUE.equals(stored.query("?memory(7);")), "offline U0 assimilated");
        root = use(user, (Mind) stored.closeStorage());
        stored = use(user, (Mind) root.useStorage("healthy"));
        require(Boolean.TRUE.equals(stored.query("?healthy(9);")), "healthy database reopen");
        stored.closeStorage();
        System.out.println("SCOPED_STORAGE_RECOVERY_PASS");
    }

    private static final class MalformedWitness extends Term {
        static void breakEnvironment(Term witness) {
            List<?> key = (List<?>) witness.getValue();
            restoreInstanceReferences(witness, (Long) key.get(0),
                    Collections.singletonList(Long.MAX_VALUE));
        }
    }

    private static void reject(Mind mind, User user) throws Exception {
        try {
            mind.useStorage("corrupt");
            throw new AssertionError("corrupt witness unexpectedly opened");
        } catch (StorageLifecycleException expected) {
            require(StorageLifecycleErrorCode.STORAGE_SEMANTIC_CORRUPTION.name().equals(expected.getCode()),
                    "unexpected diagnostic: " + expected);
            require(expected.getSuppressed().length == 0, "storage or session cleanup failed");
            require(user.isClosed(), "rejected storage is still attached");
        }
    }

    private static Mind use(User user, Mind mind) {
        user.setCurrentMind(mind);
        return mind;
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
