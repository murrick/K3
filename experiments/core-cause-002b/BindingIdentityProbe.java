package org.kanger;

import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.primitives.Cause;
import org.kanger.units.Rule;

public final class BindingIdentityProbe {
    public static void main(String[] args) throws Exception {
        run("!@x (r(x,2) || r(1,x)) -> p(1);");
        run("!@x (r(1,x) || r(x,2)) -> p(1);");
    }

    private static void run(String rule) throws Exception {
        System.out.println("DEDUPE " + rule + " !r(1,2);");
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        if (!mind.compile(rule + " !r(1,2);", null, false))
            throw new AssertionError("Fixture rejected");
        int products = 0;
        for (IRule item : mind.getRules()) {
            if (!item.isGenerated() || item.isDeleted(mind)) continue;
            Rule production = (Rule) item;
            if (!production.getDomain().toString(mind).equals("!p(1.0);"))
                throw new AssertionError("Unexpected production");
            products++;
            if (item.getCauses().size() != 1) throw new AssertionError("Expected one native edge");
            System.out.println("CANONICAL #" + item.getId() + " "
                    + production.getDomain().toString(mind) + " edges=" + item.getCauses().size());
            for (ICause edge : item.getCauses()) {
                Cause cause = (Cause) edge;
                System.out.println("EDGE rule=#" + cause.getRuleId()
                        + " donor=" + cause.getDonor().toString(mind));
            }
        }
        if (products != 1) throw new AssertionError("Expected one canonical production");
    }
}
