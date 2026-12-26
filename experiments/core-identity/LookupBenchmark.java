package org.kanger;

import org.kanger.factory.RuleFactory;
import org.kanger.interfaces.IRule;
import org.kanger.units.Rule;

public final class LookupBenchmark {
    public static void main(String[] args) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 128; i++) text.append("!@x source(x,").append(i).append(") -> result(x);");
        long start = System.nanoTime();
        if (!mind.compile(text.toString(), null, false)) throw new AssertionError("compile failed");
        System.out.printf("build 128 = %.3f ms%n", (System.nanoTime() - start) / 1e6);
        Rule[] rules = new Rule[128];
        int i = 0;
        for (IRule r : mind.getRules()) rules[i++] = (Rule) r;
        if (i != rules.length) throw new AssertionError(i);
        RuleFactory factory = (RuleFactory) mind.getRules();
        for (int round = 0; round < 4; round++) {
            start = System.nanoTime();
            for (int n = 0; n < 1800; n++) {
                Rule rule = rules[n % rules.length];
                if (factory.find(rule) != rule) throw new AssertionError("did not find self");
            }
            System.out.printf("lookup round %d = %.3f ms%n", round, (System.nanoTime() - start) / 1e6);
        }
    }
}
