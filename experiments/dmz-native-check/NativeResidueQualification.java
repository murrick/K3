package org.kanger;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeCause;
import org.kanger.PassObservation.NativeEndpoint;
import org.kanger.PassObservation.NativeRule;

final class NativeResidueQualification {
    private static final String TWO_SUPPORTS = "!@x a(x)->p(x); !@x a(x)->~p(x);"
            + " !@x p(x)->o(x); !@x ~p(x)->o(x); !@x p(x)->l(x); !@x ~p(x)->r(x);"
            + " !@x l(x)&&r(x)->joint(x);";
    private static final String CHAINS = "!@x a(x)->p(x); !@x b(x)->p(x); !@x a(x)->~p(x);"
            + " !@x p(x)->u(x); !@x u(x)->v(x);";

    public static void main(String[] args) throws Exception {
        initialization();
        chains();
        var alternatives = run(TWO_SUPPORTS, "!$u a(u); !z(1);", false).get(0);
        jointAlternatives(alternatives);
        cycles(alternatives);
        multiplePairs();
        fixedBoundary();
        guardedConsole();
        System.out.println("WC_NATIVE_RESIDUE_QUALIFICATION_PASS");
    }

    private static void initialization() throws Exception {
        for (String an : List.of("!@x a(x)->~p(x);", "!@x a(x)->~p(x); !@x p(x)->~a(x);")) {
            String result = console("an\n" + an + "\n.\ndmz\n!a(1); !p(2);\n.\nrun\n"
                    + "ask ?~p(1);\nask ?~a(2);\nask ?unrelated(1);\nexit\n");
            require(!result.contains("ERROR") && result.contains("SATURATED")
                    && result.lines().filter(line -> line.matches("ANSWER #\\d+ true.*")).count() == 2
                    && result.contains("UNKNOWN"), "initial An settlement changed live semantics\n" + result);
        }
        System.out.println("AN SINGLE/DUPLICATE SETTLEMENT PASS");
    }

    private static void chains() throws Exception {
        var passes = run(CHAINS, "!$u a(u); !$v b(v); !z(1);", true);
        for (int i = 0; i < passes.size(); i++) {
            var plan = passes.get(i);
            var obs = plan.observation();
            var common = byOrigin(obs, "!z(1.0);");
            var positive = byOrigin(obs, "!p(u);");
            var independent = byOrigin(obs, "!p(v);");
            var positiveTail = byOrigin(obs, "!v(u);");
            var independentTail = byOrigin(obs, "!v(v);");
            require(obs.facts().get(positive).equals(obs.facts().get(independent)), "missing same-Fact fixture");
            require(obs.rules().get(positiveTail).membership() == (i == 0 ? Membership.P : Membership.D),
                    "generated P/D fixture missing");
            require(plan.residue().variants().size() == 2 && plan.residue().rejectedSelections() > 0,
                    "invalid descendant area did not get rejected");
            for (var variant : plan.residue().variants()) {
                require(variant.included().containsAll(Set.of(common, independent, independentTail)),
                        "independent D or same-Fact/transitive residue lost");
                require(variant.included().contains(positiveTail) == variant.selected().contains(positive),
                        "transitive residue crossed unavailable native support");
                require(variant.included().stream().noneMatch(id -> obs.rules().get(id).membership() == Membership.FIXED),
                        "copied FIXED support");
            }
        }
        System.out.println("REAL NATIVE P AND INHERITED D RESIDUE PASS");
    }

    private static void jointAlternatives(NativeSeparation plan) {
        var obs = plan.observation();
        var or = byOrigin(obs, "!o(u);");
        var and = byOrigin(obs, "!joint(u);");
        require(obs.rules().get(or).causes().size() == 2 && obs.rules().get(and).causes().size() == 1
                && obs.rules().get(and).causes().get(0).donors().size() == 2, "native OR/AND fixture missing");
        require(plan.residue().variants().size() == 2, "OR/AND variant count");
        for (var variant : plan.residue().variants())
            require(variant.included().contains(or) && variant.omitted().contains(and), "OR/AND residue flattened");
        System.out.println("REAL NATIVE OR/AND AND CUT PATHS PASS");
    }

    private static void cycles(NativeSeparation plan) throws Exception {
        var obs = plan.observation();
        var first = byOrigin(obs, "!o(u);");
        var second = byOrigin(obs, "!joint(u);");
        var rules = new LinkedHashMap<>(obs.rules());
        NativeRule original = rules.get(first);
        NativeEndpoint basis = original.causes().get(0).basis();
        rules.put(first, new NativeRule(original.origin(), original.membership(), original.kind(),
                List.of(new NativeCause(basis, List.of(second)))));
        NativeRule partner = rules.get(second);
        rules.put(second, new NativeRule(partner.origin(), partner.membership(), partner.kind(),
                List.of(new NativeCause(basis, List.of(first)))));
        var ungrounded = NativeSeparation.build(new PassObservation(obs.scope(), obs.workMindId(), rules, obs.pairs(), obs.facts()));
        require(ungrounded.residue().variants().size() == 2, "cycle changed variants");
        for (var variant : ungrounded.residue().variants())
            require(variant.omitted().containsAll(Set.of(first, second)), "unanchored residue cycle proved itself");
        var groups = new ArrayList<>(original.causes());
        groups.add(new NativeCause(basis, List.of(second)));
        rules.put(first, new NativeRule(original.origin(), original.membership(), original.kind(), groups));
        var grounded = NativeSeparation.build(new PassObservation(obs.scope(), obs.workMindId(), rules, obs.pairs(), obs.facts()));
        require(grounded.residue().variants().stream().allMatch(v -> v.included().containsAll(Set.of(first, second))),
                "lost an anchored alternative through a cycle");
        System.out.println("ISOLATED RESIDUE GRAPH CYCLES PASS");
    }

    private static void multiplePairs() throws Exception {
        var plan = run("!@x a(x)->p(x); !@x a(x)->~p(x); !@x b(x)->q(x); !@x b(x)->~q(x);",
                "!$u a(u); !$v b(v); !z(1);", false).get(0);
        var common = byOrigin(plan.observation(), "!z(1.0);");
        require(plan.residue().variants().size() == 4 && plan.residue().variants().stream()
                .allMatch(variant -> variant.included().contains(common)), "independent pair combinations");
        System.out.println("REAL MULTI-PAIR RESIDUE PASS");
    }

    private static void fixedBoundary() throws Exception {
        var fixedOnly = run("!$u a(u); !@x a(x)->~a(x);", "!z(1);", false).get(0);
        require(fixedOnly.rows().stream().allMatch(row -> row.kind() == NativeSeparation.Kind.FIXED)
                && fixedOnly.residue().variants().isEmpty(), "FIXED-only conflict manufactured an alternative");

        var mixed = run("!$u seed(u); !@x seed(x)->p(x); !@x seed(x)->~p(x); !@x p(x)->tail(x);",
                "!z(1);", false).get(0);
        var obs = mixed.observation();
        var blocked = byOrigin(obs, "?seed(u);");
        var tail = byOrigin(obs, "!tail(u);");
        require(mixed.residue().variants().size() == 2 && !mixed.residue().candidates().contains(blocked),
                "mixed FIXED boundary did not preserve the compatible native selection");
        for (var variant : mixed.residue().variants()) {
            require(!variant.selected().contains(blocked) && !variant.included().contains(blocked)
                    && variant.included().contains(tail) == variant.selected().contains(byOrigin(obs, "!p(u);")),
                    "FIXED-blocked node escaped or fixed support was lost");
        }
        System.out.println("FIXED-ONLY REJECTION AND MIXED FIXED SUPPORT PASS");
    }

    private static void guardedConsole() throws Exception {
        String report = console("an\n" + CHAINS + "\n.\ndmz\n!$u a(u); !$v b(v); !z(1);\n.\n"
                + "run\nask ?$x p(x);\nan\n!@x p(x)->escaped(x);\n.\nrun\nask ?$x escaped(x);\nexit\n");
        require(report.contains("NATIVE RESIDUE roots=") && report.contains("continuation blocked")
                && !report.contains("ANSWER #") && !report.contains("DMZtmp #")
                && report.lines().filter(line -> line.contains("CHECK physical")).count() == 1,
                "residue escaped the continuation barrier\n" + report);
        System.out.print(report);
    }

    private static List<NativeSeparation> run(String an, String input, boolean recursive) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        var results = new ArrayList<NativeSeparation>();
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, ""), vocabulary, System.out)) {
            var seeds = new ArrayList<Set<NativeOpinionPass.Fact>>();
            pass.child(pass.base, source -> seeds.add(pass.parseOpinion(source, input)));
            pass.child(pass.base, t3 -> {
                pass.add(t3, seeds.get(0));
                pass.child(t3, t4 -> {
                    results.add(separation(pass.check(t4, seeds.get(0))));
                    if (recursive) pass.child(t4, deeper -> results.add(separation(pass.check(deeper, seeds.get(0)))));
                });
            });
        } finally {
            vocabulary.clearWitnesses();
        }
        return results;
    }

    private static NativeSeparation separation(NativeOpinionPass.Result result) {
        require(result.nativeSeparation() != null && result.next().isEmpty() && result.rows().isEmpty()
                && result.status().endsWith("continuation blocked"), "unqualified native result " + result.status());
        return result.nativeSeparation();
    }

    private static NativeEndpoint byOrigin(PassObservation observation, String origin) {
        return observation.rules().entrySet().stream().filter(entry -> entry.getValue().origin().equals(origin))
                .map(java.util.Map.Entry::getKey).findFirst().orElseThrow(() -> new AssertionError("missing " + origin));
    }

    private static String console(String input) throws Exception {
        var buffer = new ByteArrayOutputStream();
        try (var out = new PrintStream(buffer, false, java.nio.charset.StandardCharsets.UTF_8)) {
            NativeCheckConsole.console(new BufferedReader(new StringReader(input)), out);
        }
        return buffer.toString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
