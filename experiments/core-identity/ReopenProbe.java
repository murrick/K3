package org.kanger;

import org.kanger.interfaces.IRule;
import org.kanger.interfaces.internal.IStep;

public final class ReopenProbe {
    public static void main(String[] args) throws Exception {
        User user = new User();
        user.setDatabaseDir(args[1] + "/");
        new org.kanger.storage.dumb2.DB().init(user);
        Mind root = new Mind(user);
        user.setCurrentMind(root);
        Mind mind = (Mind) root.useStorage("structural-interop");
        user.setCurrentMind(mind);

        if ("write".equals(args[0])) {
            require(mind.compile("!@x rel(x) -> alive(x); !rel(7); !$u $v some(v,n,q,u);", null, false),
                    "fixture not committed");
        }
        require(Boolean.TRUE.equals(mind.query("?alive(7);")), "native lookup");
        for (IRule r : mind.getRules()) {
            if (!r.isDeleted(mind) && "!$u $v some(v,n,q,u);".equals(r.getOrigin())) {
                IStep record = user.getStorage("rules").get(r.getId());
                System.out.printf("persisted id=%d bucket=%d%n", r.getId(), record.getHash());
            }
        }
        if ("read".equals(args[0])) {
            int before = mind.getRules().size();
            require(mind.compile("!$a $b some(b,n,q,a);", null, false), "duplicate rejected");
            require(mind.getRules().size() == before, "structural lookup missed legacy record");
            System.out.println("legacy reopen + native lookup + structural dedup PASS");
        }
        mind.closeStorage();
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
