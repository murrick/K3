package org.kanger;

import org.kanger.enums.LibMode;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IReactor;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Function;
import org.kanger.units.Operation;
import org.kanger.units.Rule;

public final class UdfLifecycleProbe {
    // Same native dynamic constant-function fixture as the factory safety runner.
    private static void define(Mind mind, String name, double value) throws Exception {
        Operation op = new Operation(LibMode.FUNCTION, name, 1, (IReactor<Function>) fn -> {
            Mind context = fn.getMind();
            ITerm expected = context.getTerms().add(value);
            IArgument result = fn.getArguments().get(fn.getRange());
            if (result.isEmpty(context)) return fn.setParameter(fn.getRange(), expected) ? 1 : 0;
            return result.getValue(context).getId() == expected.getId() ? 2 : 0;
        });
        op.getParams().add("x");
        op.getParams().add(name);
        op.getScripts().add(name + " = " + value + ";");
        mind.getLibrary().add(op);
    }

    private static void inventory(String phase, Mind mind) throws Exception {
        System.out.println("PHASE " + phase);
        for (IRule r : mind.getRules()) if (r.isGenerated() && !r.isDeleted(mind)) {
            System.out.println("  PRODUCT " + ((Rule)r).getDomain().toString(mind)
                    + " cause-count=" + r.getCauses().size());
            for (ICause c : r.getCauses())
                System.out.println("  DONOR " + c.getDonor(mind).getOrigin());
        }
    }

    public static void main(String[] args) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        define(mind, "f", 1);
        if (!mind.query("!@x source(x) -> output(f(x));", null, false)
                || !mind.query("!source(1);", null, false))
            throw new AssertionError("Fixture rejected");
        inventory("before redefinition", mind);
        define(mind, "f", 2);
        inventory("after redefinition", mind);
        System.out.println("CHECK " + mind.query("?", null, false));
        inventory("after CHECK", mind);
        System.out.println("query output(2)=" + mind.query("?output(2);", null, false));
        System.out.println("query output(1)=" + mind.query("?output(1);", null, false));
        inventory("after queries", mind);
    }
}
