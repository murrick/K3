package org.kanger;

import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;

public final class WitnessCauseProbe {
    public static void main(String[] args) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        if (!mind.compile("!@a $u rel(a,u); !@v rel(1,v) -> hit(v); !@v hit(v) -> out(v);", null, false))
            throw new AssertionError("Rejected dependent witness fixture");
        boolean followed = false;
        for (IRule r : mind.getRules()) if (!r.isDeleted(mind)) {
            System.out.println("#" + r.getId() + " " + r.getOrigin() + " stored=" + r.isStored()
                    + " generated=" + r.isGenerated() + " causes=" + r.getCauses().size());
            if (!r.isGenerated() || !r.getOrigin().startsWith("!out(")) continue;
            for (ICause cause : r.getCauses()) {
                IRule donor = cause.getDonor(mind);
                if (donor == null || !donor.getOrigin().startsWith("!hit(")
                        || !donor.getCauses().isEmpty()) throw new AssertionError("Unexpected path");
                System.out.println("RECURSION out -> " + donor.getOrigin() + " -> no recorded cause");
                followed = true;
            }
        }
        if (!followed) throw new AssertionError("Missing out -> hit");
    }
}
