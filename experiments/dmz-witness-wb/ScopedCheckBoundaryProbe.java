package org.kanger;

import java.util.LinkedList;
import java.util.List;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;
import org.kanger.enums.QueryPass;
import org.kanger.units.Rule;

/** Reproduces the difference between direct CHECK and full native qualification. */
final class ScopedCheckBoundaryProbe {
    private static final String INPUT = "!@a $u rel(a,u);";
    private static final String CONSUMER = "!@x rel(1,x)->out(x);";

    public static void main(String[] args) throws Exception {
        run(true, false);
        run(false, false);
        run(true, true);
        System.out.println("WB_SCOPED_DIRECT_CHECK_RED_REPRODUCED");
    }

    private static void run(boolean staged, boolean full) throws Exception {
        Mind an = compiled(CONSUMER);
        Mind t2 = Mind.ephemeralChild(an);
        try {
            Mind t3 = Mind.ephemeralChild(t2);
            try {
                long donor;
                if (staged) {
                    Mind source = compiled(INPUT);
                    Rule declaration = (Rule) source.getRules().iterator().next();
                    donor = SentenceProjection.stage(t3,
                            List.of(SentenceProjection.extract(source, declaration.getId()))).get(0);
                } else {
                    Rule declaration = (Rule) new Compiller(t3).compileLine(
                            Parser.parse(INPUT.substring(1), 1), true, INPUT, false, new LinkedList<>());
                    donor = declaration.getId();
                }
                Mind t4 = Mind.ephemeralChild(t3);
                try {
                    ((User) t4.getUser()).setCurrentMind(t4);
                    String label = (staged ? "stage" : "structural compile") + (full ? " + queryCheck" : " + direct CHECK");
                    System.out.println(label + " T4=" + t4.getId() + " donor=T3#" + donor);
                    if (full) {
                        require(Boolean.TRUE.equals(t4.queryCheck(false)), "full CHECK rejected");
                    } else {
                        t4.setQueryPass(QueryPass.CHECK);
                        require(CanonicalCVarInstance.hasScopedWitnesses(t4), "missing scoped witness");
                        require(!t4.qualifiesAssertions(), "direct CHECK unexpectedly enabled scoped qualification");
                        t4.link(null, false);
                        require(!t4.analyze(null, false), "unexpected collision");
                    }
                    boolean out = false;
                    boolean residual = false;
                    for (var entry : t4.getRules()) {
                        Rule rule = (Rule) entry;
                        if (rule.isDeleted(t4) || !t4.getRules().isGenerated(rule)) continue;
                        String predicate = rule.getDomain().getPredicate(t4).getName(t4);
                        System.out.println("  visible #" + rule.getId() + " owner=" + rule.getMindId() + " " + rule.getOrigin()
                                + " Cause=" + rule.getCauses().size());
                        if ("rel".equals(predicate)) residual = true;
                        if ("out".equals(predicate)) {
                            out = true;
                            boolean supported = false;
                            for (var cause : rule.getCauses()) {
                                supported |= cause.getDonors(t4).stream().anyMatch(r -> r.getId() == donor);
                            }
                            require(supported, "out lost the actual T3 donor");
                        }
                    }
                    require(out == full && residual == !full, "unexpected scoped result: " + label);
                    require(t4.getValues().isEmpty(), "CHECK populated Values");
                } finally {
                    t3.discardEphemeral(t4);
                }
            } finally {
                t2.discardEphemeral(t3);
            }
        } finally {
            an.discardEphemeral(t2);
        }
    }

    private static Mind compiled(String code) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        require(mind.compile(code, null, false), "compile failed");
        return mind;
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
