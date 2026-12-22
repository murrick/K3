package org.kanger;
import org.kanger.interfaces.IRule;

public final class CauseBenchmark {
    private static final String RULES = "!@x a(x) && b(x) -> p(x); !@x c(x) && d(x) -> p(x);";
    public static void main(String[] args) throws Exception {
        int facts = Integer.parseInt(args[0]);
        StringBuilder text = new StringBuilder(RULES);
        for (int i = 0; i < facts; i++)
            for (char p : new char[]{'a','b','c','d'}) text.append('!').append(p).append('(').append(i).append(");");
        for (int iteration = 0; iteration < 4; iteration++) {
            User user = new User();
            Mind mind = new Mind(user);
            user.setCurrentMind(mind);
            System.gc();
            long memory = used();
            long start = System.nanoTime();
            if (!mind.compile(text.toString(),null,false)) throw new AssertionError("compile");
            long cold = System.nanoTime()-start;
            start = System.nanoTime();
            for (int j=0;j<3;j++)
                if (!Boolean.TRUE.equals(mind.query("?",null,false))) throw new AssertionError("check");
            long warm=System.nanoTime()-start;
            start=System.nanoTime();
            if (!Boolean.TRUE.equals(mind.query("-a(0);",null,false))) throw new AssertionError("remove");
            long removal=System.nanoTime()-start;
            start=System.nanoTime();
            if (!Boolean.TRUE.equals(mind.query("!a(0);",null,false))) throw new AssertionError("restore");
            long restoration=System.nanoTime()-start;
            int causes=0;
            int products=0;
            for (IRule r:mind.getRules()) if (r.isGenerated()&&!r.isDeleted(mind)) {
                products++; causes+=r.getCauses().size();
            }
            System.gc();
            System.out.printf(java.util.Locale.ROOT,
                    "trial=%d cold_ms=%.3f check_mean_ms=%.3f remove_ms=%.3f restore_ms=%.3f products=%d causes=%d heap_delta=%d%n",
                    iteration,cold/1e6,warm/3e6,removal/1e6,restoration/1e6,products,causes,used()-memory);
        }
    }
    private static long used() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory()-rt.freeMemory();
    }
}
