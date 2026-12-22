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

public final class GuardProbe {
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

    public static void main(String[] args) throws Exception {
        for (boolean reversed : new boolean[]{false, true}) {
            String f = "(r(x) && f(x) = 1)", g = "(r(x) && g(x) = 1)";
            String rule = "!@x (" + (reversed ? g + " || " + f : f + " || " + g) + ") -> p(1);";
            System.out.println("FIXTURE reversed=" + reversed + " " + rule);
            for (int[] values : new int[][]{{1,1}, {0,1}, {1,0}, {0,0}}) {
                User user = new User();
                Mind mind = new Mind(user);
                user.setCurrentMind(mind);
                define(mind, "f", values[0]);
                define(mind, "g", values[1]);
                System.out.println("PHASE f=" + values[0] + " g=" + values[1]);
                if (!mind.compile(rule + " !r(1);", null, false))
                    throw new AssertionError("Fixture rejected");
                int products = 0;
                for (IRule r : mind.getRules()) if (r.isGenerated() && !r.isDeleted(mind)) {
                    products++;
                    String atom = ((Rule) r).getDomain().toString(mind);
                    if (!atom.equals("!p(1.0);")) throw new AssertionError(atom);
                    System.out.println("LIVE #" + r.getId() + " " + atom + " causes=" + r.getCauses().size());
                    for (ICause cause : r.getCauses()) {
                        if (!cause.getRule(mind).getOrigin().equals(rule)
                                || !cause.getDonor(mind).getOrigin().equals("!r(1);"))
                            throw new AssertionError("Unexpected provenance");
                    }
                }
                int expected = values[0] == 1 || values[1] == 1 ? 1 : 0;
                if (products != expected) throw new AssertionError("Expected " + expected + " actual " + products);
                System.out.println("PRODUCTS " + products);
            }
        }
        System.out.println("GUARD COUNTEREXAMPLE PASS");
    }
}
