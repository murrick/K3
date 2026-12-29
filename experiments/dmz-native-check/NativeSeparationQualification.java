package org.kanger;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.kanger.NativeOpinionPass.Fact;
import org.kanger.NativeOpinionPass.Result;
import org.kanger.NativeSeparation.Kind;
import org.kanger.PassObservation.Membership;
import org.kanger.PassObservation.NativeEndpoint;

/** Tests the real native pass plus the opinion session's continuation guard. */
final class NativeSeparationQualification {
    private static final String COLLIDING = "!@x a(x)->p(x); !@x b(x)->p(x); !@x a(x)->~p(x);";
    private static final String INDEPENDENT = "!$u a(u); !$v b(v);";
    private static final String SCOPED = "!@a $u rel(a,u);";
    private static final String GROUPED = "!@x rel(1,x)->p(x); !@x rel(2,x)->p(x); !@x rel(1,x)->~p(x);";

    public static void main(String[] args) throws Exception {
        sameFact();
        fixed();
        jointAlternatives();
        accepts("!@x a(x)->p(x); !@x b(x)->~p(x);", INDEPENDENT);
        accepts("!@x rel(1,x)->left(x); !@x rel(2,x)->right(x);"
                + " !@x left(x)->p(x); !@x right(x)->~p(x);", SCOPED);
        Result grouped = check(GROUPED, SCOPED);
        require(grouped.nativeSeparation() == null && grouped.status().startsWith("UNSUPPORTED grouped native collision"),
                "grouped collision was flattened");
        requireHeld(grouped);
        guard(COLLIDING, INDEPENDENT, "SEPARATED native");
        guard(GROUPED, SCOPED, "UNSUPPORTED grouped native collision");
        System.out.println("WC_NATIVE_SEPARATION_QUALIFICATION_PASS");
    }

    private static void sameFact() throws Exception {
        NativeSeparation separated = separation(check(COLLIDING, INDEPENDENT));
        var observation = separated.observation();
        var internal = separated.rows().stream().filter(row -> row.kind() == Kind.INTERNAL).findFirst().orElseThrow();
        require(separated.rows().stream().anyMatch(row -> row.kind() == Kind.CROSS), "missing cross-layer pair");
        var pair = internal.pair();
        NativeEndpoint colliding = List.of(pair.left(), pair.right()).stream()
                .filter(endpoint -> observation.facts().get(endpoint).sign()).findFirst().orElseThrow();
        Fact fact = observation.facts().get(colliding);
        var independent = observation.facts().entrySet().stream()
                .filter(entry -> entry.getValue().equals(fact) && !entry.getKey().equals(colliding))
                .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
        require(!separated.areas().containsKey(independent)
                && separated.areas().values().stream().noneMatch(area -> area.nodes().containsKey(independent)),
                "independent endpoint entered the colliding areas");
        var cause = observation.rules().get(independent).causes();
        require(cause.size() == 1 && cause.get(0).donors().size() == 1
                && observation.rules().get(cause.get(0).donors().get(0)).origin().equals("!$v b(v);"),
                "same-Fact independent endpoint lost its actual donor");
        System.out.println("SAME FACT NATIVE ENDPOINTS PASS");
    }

    private static void fixed() throws Exception {
        var separated = separation(check("!$u seed(u); !@x seed(x)->p(x); !@x seed(x)->~p(x);", ""));
        var fixed = separated.rows().stream().filter(row -> row.kind() == Kind.FIXED).findFirst().orElseThrow();
        var observation = separated.observation();
        var endpoint = List.of(fixed.pair().left(), fixed.pair().right()).stream()
                .filter(id -> observation.rules().get(id).membership() == Membership.FIXED).findFirst().orElseThrow();
        require(!separated.areas().containsKey(endpoint), "fixed endpoint became a movable area root");
        System.out.println("FIXED BOUNDARY PASS");
    }

    private static void jointAlternatives() throws Exception {
        var separated = separation(check("!@x seed(x)&&a(1)->p(x); !@x seed(x)&&b(1)->p(x);"
                + " !@x seed(x)->~p(x);", "!$u seed(u); !a(1); !b(1);"));
        var observation = separated.observation();
        var root = separated.areas().keySet().stream()
                .filter(endpoint -> observation.facts().containsKey(endpoint)
                        && observation.facts().get(endpoint).source().equals("!$v0 p(v0);"))
                .findFirst().orElseThrow();
        var area = separated.areas().get(root);
        var causes = area.nodes().get(root).causes();
        var alternatives = new ArrayList<Set<String>>();
        for (var cause : causes) {
            require(area.nodes().containsKey(cause.basis()) && cause.donors().size() == 2, "truncated AND group");
            alternatives.add(Set.copyOf(cause.donors().stream().map(id -> area.nodes().get(id).origin()).toList()));
        }
        require(causes.size() == 2 && alternatives.containsAll(List.of(
                Set.of("!$u seed(u);", "!a(1.0);"), Set.of("!$u seed(u);", "!b(1.0);"))),
                "OR alternatives or their actual AND donors lost");
        System.out.println("NATIVE OR/AND AREAS PASS");
    }

    private static void accepts(String an, String input) throws Exception {
        var result = check(an, input);
        require(result.status().equals("ACCEPT") && result.nativeSeparation() == null, "false witness separation");
        require(result.next().stream().anyMatch(f -> f.source().equals("!$v0 p(v0);"))
                && result.next().stream().anyMatch(f -> f.source().equals("!$v0 ~p(v0);")),
                "expected both independent witness polarities");
    }

    private static Result check(String an, String input) throws Exception {
        var vocabulary = new NativeOpinionPass.Vocabulary();
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, ""), vocabulary, System.out)) {
            var seeds = new ArrayList<Set<Fact>>();
            pass.child(pass.base, source -> seeds.add(pass.parseOpinion(source, input)));
            var results = new ArrayList<Result>();
            pass.child(pass.base, t3 -> {
                pass.add(t3, seeds.get(0));
                pass.child(t3, t4 -> results.add(pass.check(t4, seeds.get(0))));
            });
            return results.get(0);
        } finally {
            vocabulary.clearWitnesses();
        }
    }

    private static NativeSeparation separation(Result result) {
        requireHeld(result);
        require(result.nativeSeparation() != null, "native separation missing");
        return result.nativeSeparation();
    }

    private static void requireHeld(Result result) {
        require(result.status().endsWith("continuation blocked") && result.next().isEmpty()
                && result.rows().isEmpty() && result.residue().equals(NativeOpinionPass.Residue.empty()),
                "witness conflict was fed to the ground continuation");
    }

    private static void guard(String an, String input, String outcome) throws Exception {
        String script = "an\n" + an + "\n.\ndmz\n" + input + "\n.\nrun\nask ?$x p(x);\n"
                + "an\n!@x p(x)->escaped(x);\n.\nrun\nask ?$x escaped(x);\nhistory\nexit\n";
        var buffer = new ByteArrayOutputStream();
        try (var out = new PrintStream(buffer, false, java.nio.charset.StandardCharsets.UTF_8)) {
            NativeCheckConsole.console(new BufferedReader(new StringReader(script)), out);
        }
        String report = buffer.toString(java.nio.charset.StandardCharsets.UTF_8);
        require(report.contains(outcome) && report.contains("continuation blocked")
                && !report.contains("ANSWER #") && !report.contains("DMZtmp #")
                && report.lines().filter(line -> line.contains("CHECK physical")).count() == 1,
                "console continued unqualified witness conflict\n" + report);
        System.out.print(report);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
