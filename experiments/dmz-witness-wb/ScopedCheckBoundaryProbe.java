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
        run(true, "direct");
        run(false, "direct");
        run(true, "overlay");
        run(false, "overlay");
        run(true, "full");
        siblingEnvironments();
        guardTargets();
        System.out.println("SCOPED_CHECK_OVERLAY_PASS");
    }

    private static void run(boolean staged, String mode) throws Exception {
        boolean full = "full".equals(mode);
        boolean overlay = "overlay".equals(mode);
        List<SentenceProjection.Assertion> exported = null;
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
                    String label = (staged ? "stage" : "structural compile") + " + " + mode;
                    System.out.println(label + " T4=" + t4.getId() + " donor=T3#" + donor);
                    if (full) {
                        require(Boolean.TRUE.equals(t4.queryCheck(false)), "full CHECK rejected");
                    } else if (overlay) {
                        t4.setQueryPass(QueryPass.CHECKFALSE);
                        require(!t4.checkEphemeralOverlay(false), "unexpected collision");
                        require(t4.getQueryPass() == QueryPass.CHECKFALSE, "CHECK mode leaked");
                    } else {
                        t4.setQueryPass(QueryPass.CHECK);
                        require(CanonicalCVarInstance.hasScopedWitnesses(t4), "missing scoped witness");
                        require(!t4.qualifiesAssertions(), "direct CHECK unexpectedly enabled scoped qualification");
                        t4.link(null, false);
                        require(!t4.analyze(null, false), "unexpected collision");
                    }
                    Rule out = null;
                    boolean residual = false;
                    for (var entry : t4.getRules()) {
                        Rule rule = (Rule) entry;
                        if (rule.isDeleted(t4) || !t4.getRules().isGenerated(rule)) continue;
                        String predicate = rule.getDomain().getPredicate(t4).getName(t4);
                        System.out.println("  visible #" + rule.getId() + " owner=" + rule.getMindId() + " " + rule.getOrigin()
                                + " Cause=" + rule.getCauses().size());
                        if ("rel".equals(predicate)) residual = true;
                        if ("out".equals(predicate)) {
                            out = rule;
                            boolean supported = false;
                            for (var cause : rule.getCauses()) {
                                supported |= cause.getDonors(t4).stream().anyMatch(r -> r.getId() == donor);
                            }
                            require(supported, "out lost the actual T3 donor");
                        }
                    }
                    require((out != null) == (full || overlay) && residual == !(full || overlay),
                            "unexpected scoped result: " + label);
                    require(t4.getValues().isEmpty(), "CHECK populated Values");
                    if (overlay) {
                        require(out.getMindId() == t4.getId() && t4.pendingTransactionCount() == 0,
                                "CHECK moved the production or opened a child");
                        var supports = List.copyOf(out.getCauses());
                        long outId = out.getId();
                        t4.setQueryPass(QueryPass.CHECK);
                        require(!t4.qualifiesAssertions(), "scoped qualification leaked outside entry");
                        require(!t4.checkEphemeralOverlay(false), "repeat CHECK collision");
                        Rule repeated = t4.getRules().get(outId);
                        require(repeated != null && !repeated.isDeleted(t4)
                                && repeated.getMindId() == t4.getId()
                                && supports.equals(List.copyOf(repeated.getCauses())), "repeat changed Rule or Cause");
                        CanonicalCVarInstance.validateStoredGraph(t4);
                        require(t3.getRules().get(outId) == null, "T3 acquired a T4 production");
                        exported = List.of(SentenceProjection.extract(t4, outId));
                    }
                } finally {
                    t3.discardEphemeral(t4);
                }
            } finally {
                t2.discardEphemeral(t3);
            }
        } finally {
            an.discardEphemeral(t2);
        }
        if (exported != null) follow(exported);
    }

    private static void follow(List<SentenceProjection.Assertion> exported) throws Exception {
        Mind an = compiled("!@x out(x)->continued(x); !concrete(7);");
        Mind input = Mind.ephemeralChild(an);
        try {
            long staged = SentenceProjection.stage(input, exported).get(0);
            Rule assertion = input.getRules().get(staged);
            var witness = assertion.getDomain().getArguments().get(0).getValue(input);
            require(assertion.getCauses().isEmpty() && witness instanceof org.kanger.units.Term
                    && !CanonicalCVarInstance.isCarrier(witness)
                    && ((org.kanger.units.Term) witness).getRuleId() == staged, "export is not local");
            Mind work = Mind.ephemeralChild(input);
            try {
                ((User) work.getUser()).setCurrentMind(work);
                require(!work.checkEphemeralOverlay(false), "next An collision");
                require(Boolean.TRUE.equals(work.query("?$x continued(x);"))
                        && work.getValues().isEmpty(), "abstract answer leaked Values or was lost");
                require(Boolean.TRUE.equals(work.query("?$x concrete(x);"))
                        && !work.getValues().isEmpty(), "concrete Values positive control");
            } finally {
                input.discardEphemeral(work);
            }
        } finally {
            an.discardEphemeral(input);
        }
        require(an.pendingTransactionCount() == 0, "next An still has an open child");
        System.out.println("  detached next An PASS, abstract Values empty, concrete Values present");
    }

    private static void siblingEnvironments() throws Exception {
        Mind an = compiled("!@x rel(1,x)->left(x); !@x rel(1,x)->same(x);"
                + "!@x rel(2,x)->other(x); !@x left(x)&&same(x)->join(1);"
                + "!@x left(x)&&other(x)->cross(1);");
        Mind source = compiled(INPUT);
        Rule declaration = (Rule) source.getRules().iterator().next();
        var input = List.of(SentenceProjection.extract(source, declaration.getId()));
        Mind t3 = Mind.ephemeralChild(an);
        try {
            SentenceProjection.stage(t3, input);
            for (boolean closeFirst : new boolean[]{true, false}) {
                Mind first = Mind.ephemeralChild(t3);
                Mind second = Mind.ephemeralChild(t3);
                try {
                    var firstRules = environmentProducts(first);
                    var secondRules = environmentProducts(second);
                    Mind survivor = closeFirst ? second : first;
                    Mind discarded = closeFirst ? first : second;
                    var expected = closeFirst ? secondRules : firstRules;
                    t3.discardEphemeral(discarded);
                    if (closeFirst) first = null;
                    else second = null;
                    require(expected.equals(environmentProducts(survivor)), "sibling discard changed T4 rules");
                    Mind recursive = Mind.ephemeralChild(survivor);
                    try {
                        ((User) recursive.getUser()).setCurrentMind(recursive);
                        require(!recursive.checkEphemeralOverlay(false), "recursive CHECK collision");
                        CanonicalCVarInstance.validateStoredGraph(recursive);
                    } finally {
                        survivor.discardEphemeral(recursive);
                    }
                    require(expected.equals(environmentProducts(survivor)), "recursive discard changed T4 rules");
                } finally {
                    if (second != null) t3.discardEphemeral(second);
                    if (first != null) t3.discardEphemeral(first);
                }
            }
            require(t3.pendingTransactionCount() == 0, "sibling pass left a child");
        } finally {
            an.discardEphemeral(t3);
        }
        System.out.println("  same/different environment, sibling and recursive discard PASS");
    }

    private static java.util.Map<String, Long> environmentProducts(Mind work) throws Exception {
        ((User) work.getUser()).setCurrentMind(work);
        require(!work.checkEphemeralOverlay(false), "environment CHECK collision");
        var rules = new java.util.TreeMap<String, Long>();
        var witnesses = new java.util.HashMap<String, Long>();
        for (var entry : work.getRules()) {
            Rule rule = (Rule) entry;
            if (rule.isDeleted(work) || rule.getMindId() != work.getId()) continue;
            String name = rule.getDomain().getPredicate(work).getName(work);
            rules.put(name, rule.getId());
            if (List.of("left", "same", "other").contains(name)) {
                var term = rule.getDomain().getArguments().get(0).getValue(work);
                require(CanonicalCVarInstance.isCarrier(term), "missing resolved witness for " + name);
                witnesses.put(name, term.getId());
            }
        }
        require(rules.keySet().containsAll(List.of("left", "same", "other", "join"))
                && !rules.containsKey("cross"), "unexpected environment delta " + rules);
        require(witnesses.get("left").equals(witnesses.get("same"))
                && !witnesses.get("left").equals(witnesses.get("other")), "incorrect environment identity");
        CanonicalCVarInstance.validateStoredGraph(work);
        return rules;
    }

    private static void guardTargets() throws Exception {
        Mind root = compiled("!ready(1);");
        rejected(root, "private CHECK overlay required");
        Mind shared = new Mind(root);
        try {
            rejected(shared, "private CHECK overlay required");
        } finally {
            root.release(shared);
        }
        Mind overlay = Mind.ephemeralChild(root);
        Mind child = Mind.ephemeralChild(overlay);
        try {
            rejected(overlay, "quiescent CHECK overlay required");
        } finally {
            overlay.discardEphemeral(child);
            root.discardEphemeral(overlay);
        }
        System.out.println("  root/shared/busy target guards PASS");
    }

    private static void rejected(Mind target, String expected) throws Exception {
        try {
            target.checkEphemeralOverlay(false);
            throw new AssertionError("invalid CHECK target accepted");
        } catch (IllegalArgumentException failure) {
            require(expected.equals(failure.getMessage()), "unexpected target rejection " + failure);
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
