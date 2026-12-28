package org.kanger;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.kanger.enums.QueryPass;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Rule;
import org.kanger.units.Term;

/** Exercises witness transport without entering the opinion catalog. */
final class WitnessLivePassProbe {
    public static void main(String[] args) throws Exception {
        Mind source = root("!$u seed(u); !$v separate(v);");
        Mind an = root("!@x seed(x)->hit(x); !@x seed(x)->out(x);"
                + "!@x separate(x)->other(x); !@x hit(x)&&out(x)->joined(1);"
                + "!@x hit(x)&&other(x)->crossed(1);");
        List<SentenceProjection.Assertion> input = List.of(
                SentenceProjection.extract(source, atom(source, "seed").getId()),
                SentenceProjection.extract(source, atom(source, "separate").getId()));
        List<String> anBefore = snapshot(an);
        List<String> sourceBefore = snapshot(source);
        List<SentenceProjection.Assertion> exported;
        Mind t2 = Mind.ephemeralChild(an);
        try {
            Mind t3 = Mind.ephemeralChild(t2);
            try {
                List<Long> donors = SentenceProjection.stage(t3, input);
                List<String> before = snapshot(t3);
                Mind t4 = Mind.ephemeralChild(t3);
                try {
                    check(t4);
                    var products = products(t4);
                    require(products.keySet().equals(java.util.Set.of("hit", "out", "other", "joined")),
                            "unexpected T4 delta " + products.keySet());
                    Rule hit = products.get("hit");
                    Rule out = products.get("out");
                    Rule other = products.get("other");
                    require(arg(t4, hit).isCVariable()
                            && arg(t4, hit) == arg(t4, out)
                            && arg(t4, hit) != arg(t4, other), "live witness identity");
                    for (String head : List.of("hit", "out", "other")) {
                        Rule rule = products.get(head);
                        long donor = donors.get(head.equals("other") ? 1 : 0);
                        require(rule.getCauses().stream().anyMatch(cause -> {
                            try {
                                return cause.getDonors(t4).stream().anyMatch(r -> r.getId() == donor)
                                        && cause.getRule(t4) != null;
                            } catch (Exception failure) {
                                throw new IllegalStateException(failure);
                            }
                        }), "missing factual T3 donor for " + head);
                        System.out.println("T4 " + head + " #" + rule.getId() + " witness="
                                + arg(t4, rule).getId() + " donor=T3#" + donor + " Cause=" + rule.getCauses().size());
                    }
                    var joined = products.get("joined");
                    boolean jointCause = false;
                    for (var cause : joined.getCauses()) {
                        var ids = cause.getDonors(t4).stream().map(IRule::getId).toList();
                        jointCause |= ids.contains(hit.getId()) && ids.contains(out.getId());
                    }
                    require(jointCause, "missing joint support at T4");
                    List<String> first = snapshot(t4);
                    check(t4);
                    require(first.equals(snapshot(t4)), "repeated direct CHECK changed T4");
                    exported = List.of(SentenceProjection.extract(t4, hit.getId()),
                            SentenceProjection.extract(t4, out.getId()),
                            SentenceProjection.extract(t4, other.getId()));
                } finally {
                    t3.discardEphemeral(t4);
                }
                require(before.equals(snapshot(t3)), "discard changed T3");
            } finally {
                t2.discardEphemeral(t3);
            }
        } finally {
            an.discardEphemeral(t2);
        }
        require(anBefore.equals(snapshot(an)) && sourceBefore.equals(snapshot(source)), "input mutation");
        nextAn(exported);
        System.out.println("WB_NATIVE_WITNESS_PASS");
    }

    private static void nextAn(List<SentenceProjection.Assertion> exported) throws Exception {
        Mind an = root("!padding(17); !@x hit(x)->continued(x);"
                + "!@x hit(x)&&out(x)->artificial(1);");
        List<String> before = snapshot(an);
        Mind t2 = Mind.ephemeralChild(an);
        try {
            Mind t3 = Mind.ephemeralChild(t2);
            try {
                List<Long> ids = SentenceProjection.stage(t3, exported);
                for (long id : ids) {
                    Rule rule = t3.getRules().get(id);
                    ITerm term = arg(t3, rule);
                    require(rule.getMindId() == t3.getId() && !t3.getRules().isGenerated(rule)
                            && rule.getCauses().isEmpty() && !CanonicalCVarInstance.isCarrier(term)
                            && ((Term) term).getRuleId() == id, "not a local sentence: " + id);
                }
                require(arg(t3, t3.getRules().get(ids.get(0))) != arg(t3, t3.getRules().get(ids.get(1))),
                        "export preserved cross-sentence binding");
                List<String> t3Before = snapshot(t3);
                Mind t4 = Mind.ephemeralChild(t3);
                try {
                    check(t4);
                    require(products(t4).keySet().equals(java.util.Set.of("continued")), "next An delta");
                    Rule continuation = products(t4).get("continued");
                    boolean localCause = false;
                    for (var cause : continuation.getCauses())
                        localCause |= cause.getDonors(t4).stream().anyMatch(d -> d.getId() == ids.get(0));
                    require(localCause, "next An lost actual local donor");
                    var again = SentenceProjection.extract(t4, continuation.getId());
                    List<String> t4Before = snapshot(t4);
                    Mind deeper = Mind.ephemeralChild(t4);
                    try {
                        long local = SentenceProjection.stage(deeper, List.of(again)).get(0);
                        Rule canonical = deeper.getRules().get(local);
                        require(canonical != null && !canonical.isDeleted(deeper), "recursive staging lost sentence");
                        check(deeper);
                        System.out.println("next An continued #" + continuation.getId() + " donor=T3#" + ids.get(0)
                                + "; recursive stage #" + local + " owner=" + canonical.getMindId());
                    } finally {
                        t4.discardEphemeral(deeper);
                    }
                    require(t4Before.equals(snapshot(t4)), "recursive discard changed T4");
                } finally {
                    t3.discardEphemeral(t4);
                }
                require(t3Before.equals(snapshot(t3)), "next An discard changed T3");
            } finally {
                t2.discardEphemeral(t3);
            }
        } finally {
            an.discardEphemeral(t2);
        }
        require(before.equals(snapshot(an)), "next An mutated");
    }

    private static void check(Mind mind) throws Exception {
        ((User) mind.getUser()).setCurrentMind(mind);
        mind.setQueryPass(QueryPass.CHECK);
        mind.link(null, false);
        require(!mind.analyze(null, false), "unexpected collision");
        require(mind.getValues().isEmpty(), "CHECK published Values");
        CanonicalCVarInstance.validateStoredGraph(mind);
        System.out.println("CHECK level=" + mind.getTransactionLevel()
                + " Values=" + mind.getValues().size() + " Solutions=" + mind.getSolutions().size());
    }

    private static TreeMap<String, Rule> products(Mind mind) throws Exception {
        TreeMap<String, Rule> result = new TreeMap<>();
        for (IRule r : mind.getRules()) {
            Rule rule = (Rule) r;
            if (r.isDeleted(mind) || rule.getMindId() != mind.getId()) continue;
            require(mind.getRules().isGenerated(rule) && !rule.isQuery(), "unexpected own entry");
            System.out.println("OWN #" + rule.getId() + " " + rule.getOrigin() + " " + rule.getDomain().toString(mind));
            String name = rule.getDomain().getPredicate(mind).getName(mind);
            require(result.put(name, rule) == null, "duplicate head " + name);
        }
        return result;
    }

    private static List<String> snapshot(Mind mind) throws Exception {
        var result = new ArrayList<String>();
        for (IRule r : mind.getRules()) {
            Rule rule = (Rule) r;
            if (!r.isDeleted(mind)) result.add(rule.getId() + "@" + rule.getMindId()
                    + ":" + rule.getCauses().hashCode());
        }
        result.sort(String::compareTo);
        result.add("terms=" + mind.getTerms().size() + " values=" + mind.getValues().size());
        return result;
    }

    private static Rule atom(Mind mind, String name) throws Exception {
        for (IRule r : mind.getRules()) {
            Rule rule = (Rule) r;
            if (!r.isDeleted(mind) && rule.getTree().size() == 1 && rule.getTree().get(0).size() == 1
                    && name.equals(rule.getDomain().getPredicate(mind).getName(mind))) return rule;
        }
        throw new AssertionError("missing " + name);
    }

    private static ITerm arg(Mind mind, Rule rule) throws Exception {
        return rule.getDomain().getArguments().get(0).getValue(mind);
    }

    private static Mind root(String code) throws Exception {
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
