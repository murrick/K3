package org.kanger;

import java.util.ArrayList;
import java.util.List;
import org.kanger.enums.QueryPass;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.units.Rule;

/** Contrasts structural T3 loading with the native public-to-Core injection boundary. */
public final class ProjectionBoundaryProbe {
    public static void main(String[] args) throws Exception {
        run("!@x a(x)->~p(x);", "!a(1);", "!p(1);", true);
        run("!@x t(x)->q(x);", "", "!t(1);", false);
        rejectPublicTargets();
    }

    private static void rejectPublicTargets() throws Exception {
        User user = new User();
        Mind root = new Mind(user);
        user.setCurrentMind(root);
        requireRejected(() -> SentenceProjection.stage(root, List.of()), "private input overlay required");
        Mind shared = new Mind(root);
        try {
            requireRejected(() -> SentenceProjection.stage(shared, List.of()), "private input overlay required");
        } finally {
            root.discardEphemeral(shared);
            user.setCurrentMind(null);
        }
        require(root.pendingTransactionCount() == 0, "public target guard leaked reservation");
        System.out.println("PASS structural target guards");
    }

    @FunctionalInterface interface Operation { void run() throws Exception; }
    private static void requireRejected(Operation operation, String message) throws Exception {
        try {
            operation.run();
            throw new AssertionError("stage admitted an invalid target");
        } catch (IllegalArgumentException ex) {
            require(message.equals(ex.getMessage()), "unexpected rejection " + ex.getMessage());
        }
    }

    private record Observation(boolean collision, List<String> productions, List<String> pairs) {}

    private static void run(String an, String x, String input, boolean contradiction) throws Exception {
        System.out.printf("%nAn=%s X=%s D=%s%n", an, x, input);
        var vocabulary = new NativeOpinionPass.Vocabulary();
        try (NativeOpinionPass pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, x), vocabulary, System.out)) {
            var facts = new java.util.LinkedHashSet<NativeOpinionPass.Fact>();
            List<SentenceProjection.Assertion> detached = new ArrayList<>();
            pass.child(pass.base, source -> {
                facts.addAll(pass.parseOpinion(source, input));
                for (IRule r : source.getRules()) {
                    if (((Rule) r).getMindId() == source.getId() && r.isStored() && !r.isDeleted(source)) {
                        detached.add(SentenceProjection.extract(source, r.getId()));
                    }
                }
            });
            require(detached.size() == 1, "source atom");
            List<Observation> legacy = new ArrayList<>();
            pass.child(pass.base, t3 -> {
                for (NativeOpinionPass.Fact fact : facts) {
                    var compiler = new org.kanger.compiler.Compiller(t3);
                    String text = fact.source();
                    compiler.compileLine(org.kanger.compiler.Parser.parse(text.substring(1), 1),
                            true, text, false, new java.util.LinkedList<org.kanger.interfaces.ITerm>());
                }
                require(own(t3, false).size() == 1 && own(t3, true).isEmpty(), "legacy T3 shape");
                pass.child(t3, t4 -> {
                    Observation observed = observe(t4);
                    legacy.add(observed);
                    System.out.printf("structural load: %s%n", observed);
                    require(observed.collision == contradiction && observed.pairs.size() == (contradiction ? 2 : 0)
                            && observed.productions.size() == (contradiction ? 2 : 1), "legacy CHECK result");
                });
            });
            pass.child(pass.base, t3 -> {
                pass.add(t3, facts);
                require(own(t3, false).size() == 1 && own(t3, true).isEmpty(), "native structural T3 shape");
                List<String> primary = own(t3, false);
                require(primary.stream().allMatch(row -> row.endsWith("Cause=[]")), "staged input acquired Cause");
                int size = t3.getRules().size();
                pass.add(t3, facts);
                require(own(t3, false).equals(primary) && t3.getRules().size() == size,
                        "staged input was not canonicalized");
                pass.child(t3, t4 -> {
                    requireRejected(() -> SentenceProjection.stage(t3, detached), "quiescent input overlay required");
                    Observation observed = observe(t4);
                    System.out.printf("native stage: %s%n", observed);
                    require(observed.equals(legacy.get(0)), "native stage changed T4 products, causes or collisions");
                });
            });
            pass.child(pass.base, t3 -> {
                if (contradiction) {
                    try {
                        SentenceProjection.inject(t3, detached);
                        throw new AssertionError("injection admitted contradiction");
                    } catch (IllegalArgumentException ex) {
                        require("native qualification collision".equals(ex.getMessage()), "unexpected rejection");
                        require(own(t3, false).isEmpty(), "rejection leaked input");
                        System.out.println("native injection: rejected in T3: " + ex.getMessage());
                    }
                } else {
                    SentenceProjection.inject(t3, detached);
                    System.out.println("native injection: visible at T3 before CHECK=" + generated(t3));
                    require(generated(t3).size() == 1, "expected premature q(1)");
                    pass.child(t3, t4 -> {
                        t4.setQueryPass(QueryPass.CHECK);
                        t4.link(null, false);
                        require(!t4.analyze(null, false) && own(t4, true).isEmpty(), "changed T4 delta");
                        System.out.println("native injection: T4 P=" + own(t4, true));
                    });
                }
            });
        }
    }

    private static Observation observe(Mind t4) throws Exception {
        t4.setQueryPass(QueryPass.CHECK);
        try (CollisionProofCapture capture = CollisionProofCapture.begin()) {
            t4.link(null, false);
            boolean collision = t4.analyze(null, false);
            require(capture.branchClosureSnapshot().isEmpty(), "unexpected grouped collision");
            List<String> pairs = new ArrayList<>();
            for (var pair : capture.snapshot()) {
                Rule left = t4.getRules().get(pair.left.nodes.get(pair.left.root).nativeRule);
                Rule right = t4.getRules().get(pair.right.nodes.get(pair.right.root).nativeRule);
                pairs.add(describe(left, t4) + " <> " + describe(right, t4));
                require((left.getMindId() == t4.getId()) != (right.getMindId() == t4.getId()),
                        "expected inter-floor collision");
            }
            return new Observation(collision, own(t4, true), pairs);
        }
    }

    private static String describe(Rule rule, Mind work) throws Exception {
        for (Mind level = work; level != null; level = (Mind) level.getNext()) {
            if (level.getId() == rule.getMindId())
                return rule.getDomain().toString(work) + "@T" + (level.getTransactionLevel() + 1);
        }
        throw new AssertionError("unresolved rule owner");
    }

    private static List<String> generated(Mind mind) throws Exception {
        List<String> rows = new ArrayList<>();
        for (IRule r : mind.getRules()) {
            if (r.isGenerated() && !r.isDeleted(mind) && !r.isQuery()) {
                rows.add(r.getOrigin() + " owner=" + ((Rule) r).getMindId()
                        + " Cause-count=" + r.getCauses().size());
            }
        }
        return rows;
    }

    private static List<String> own(Mind mind, boolean generated) throws Exception {
        List<String> rows = new ArrayList<>();
        for (IRule r : mind.getRules()) {
            if (((Rule) r).getMindId() != mind.getId() || r.isDeleted(mind) || r.isQuery() || r.isGenerated() != generated) continue;
            List<String> supports = new ArrayList<>();
            for (ICause c : r.getCauses()) {
                List<String> donors = new ArrayList<>();
                for (IRule d : c.getDonors(mind)) donors.add(d.getOrigin());
                supports.add(c.getRule(mind).getOrigin() + " <- " + donors);
            }
            rows.add(((Rule) r).getDomain().toString(mind) + " Cause=" + supports);
        }
        return rows;
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
