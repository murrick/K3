package org.kanger;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

final class NativeRuntimeQualification {
    private static final String SHARED = "!@x a(x)->p(x); !@x a(x)->~p(x);";
    private static final String FULL = SHARED + " !@x b(x)->p(x); !@x p(x)->u(x); !@x u(x)->v(x);";
    private static final String INPUT = "!$u a(u); !$v b(v); !z(1);";

    public static void main(String[] args) throws Exception {
        freshAn();
        alternatives();
        independent();
        fixedAndGrouped();
        limits();
        recursionAndGenesis();
        System.out.println("WC_NATIVE_RUNTIME_QUALIFICATION_PASS");
    }

    private static void freshAn() throws Exception {
        String report = console(scene(FULL, INPUT) + "step\nopinions\n"
                + block("an", "!@x p(x)->continued(x); !@x z(x)->concrete(x);")
                + "run\nask ?$x continued(x);\nask ?$x concrete(x);\nhistory\nexit\n");
        require(count(report, "(?m)^NATIVE COMBINATION .*\\!\\$v0 p\\(v0\\);") == 2,
                "same-Fact independent p did not survive both variants", report);
        require(count(report, "CAUSE !@x p\\(x\\)->continued\\(x\\); T1 joint=1") >= 2
                && count(report, "DONOR !\\$v0 p\\(v0\\); D@") >= 2,
                "fresh An lacks the actual local donor", report);
        require(count(report, "(?m)^ANSWER #\\d+ true Solutions=0 Values=0") == 2
                && count(report, "(?m)^ANSWER #\\d+ true Solutions=1 Values=1") == 2
                && report.contains("SATURATED"), "fresh An abstract/concrete query", report);
        require(count(report, "(?m)^GENESIS #1 -> #\\d+ compose native") == 2, "lost genesis", report);
        print("FRESH AN LOCAL CAUSE / SAME FACT / VALUES", report);
    }

    private static void alternatives() throws Exception {
        String report = console(scene(SHARED + " !@x p(x)->o(x); !@x ~p(x)->o(x);"
                + " !@x p(x)->l(x); !@x ~p(x)->r(x); !@x l(x)&&r(x)->joint(x);", "!$u a(u); !z(1);")
                + "step\n" + block("an", "") + "run\nask ?$x o(x);\nask ?$x joint(x);\nexit\n");
        require(count(report, "(?m)^NATIVE COMBINATION .*\\!\\$v0 o\\(v0\\);") == 2
                && count(report, "(?m)^NATIVE COMBINATION .*joint\\(") == 0,
                "AND/OR residue crossed cut at export", report);
        require(count(report, "(?m)^ANSWER #\\d+ true Solutions=0 Values=0") == 2
                && count(report, "(?m)^ANSWER #\\d+ UNKNOWN") == 2, "AND/OR receiving result", report);
        print("LIVE AND/OR / CUT / DETACHED LEAF", report);
    }

    private static void independent() throws Exception {
        for (String[] scenario : List.of(
                new String[]{"!@x a(x)->p(x); !@x b(x)->~p(x);", INPUT},
                new String[]{"!@x rel(1,x)->left(x); !@x rel(2,x)->right(x);"
                        + " !@x left(x)->p(x); !@x right(x)->~p(x);", "!@a $u rel(a,u);"})) {
            String report = console(scene(scenario[0], scenario[1]) + "step\nhistory\nexit\n");
            require(!report.contains("NATIVE PAIR") && !report.contains("SEPARATED")
                    && report.contains("!$v0 p(v0);") && report.contains("!$v0 ~p(v0);"),
                    "false separation for independent witnesses or environments", report);
            print("NO FALSE SEPARATION", report);
        }
    }

    private static void fixedAndGrouped() throws Exception {
        String original = "!$u seed(u); !@x seed(x)->p(x); !@x seed(x)->~p(x);";
        String mixed = console(scene(original, "!z(1);") + "step\n" + block("an", "!@x p(x)->escaped(x);")
                + "step\nhistory\nexit\n");
        require(mixed.contains("NATIVE PAIR FIXED")
                && count(mixed, "(?m)^GENESIS #1 -> #\\d+ compose native .* An="
                        + Pattern.quote(original) + " X=") == 2
                && count(mixed, "(?m)^NATIVE COMBINATION .*\\!\\$u seed\\(") == 0
                && !mixed.contains("!escaped("), "FIXED plan left its original An or exported the anchor", mixed);
        print("FIXED SOURCE AND NO ANCHOR EXPORT", mixed);

        String fixed = console(scene("!$u a(u); !@x a(x)->~a(x);", "!z(1);")
                + "run\nhistory\nexit\n");
        require(fixed.contains("NATIVE PAIR FIXED") && fixed.contains("NATIVE RESIDUE REJECT")
                && !fixed.contains("NATIVE COMBINATION"), "FIXED-only branch escaped", fixed);
        print("FIXED ONLY REJECTED", fixed);

        String grouped = console(scene("!@x rel(1,x)->p(x); !@x rel(2,x)->p(x); !@x rel(1,x)->~p(x);",
                "!@a $u rel(a,u);") + "run\n" + block("an", "") + "run\nask ?$x p(x);\nexit\n");
        require(grouped.contains("UNSUPPORTED grouped native collision") && count(grouped, "CHECK physical") == 1
                && !grouped.contains("NATIVE COMBINATION") && !grouped.contains("ANSWER #"),
                "grouped unsupported pass continued", grouped);
        print("GROUPED REJECTED", grouped);
    }

    private static void limits() throws Exception {
        String script = scene(SHARED + " !@x b(x)->q(x); !@x b(x)->~q(x);", INPUT)
                + "limits 1 4 20\nrun\n" + block("an", "")
                + "limits 1 20 20\nrun\nlimits 50 20 2\nrun\nlimits 50 20 30\nrun\nopinions\nhistory\nexit\n";
        String report = console(script);
        require(report.contains("LIMIT matrix depth") && report.contains("LIMIT CHECK count")
                && report.contains("LIMIT opinion count") && report.contains("SATURATED")
                && count(report, "(?m)^GENESIS #1 -> #\\d+ compose native") == 4,
                "native multi-pair traversal did not honor/resume resource limits", report);
        print("MULTI-PAIR LIMITS AND RESUME", report);
    }

    private static void recursionAndGenesis() throws Exception {
        String report = console(scene(SHARED, "!$u a(u); !z(1);") + "run\nopinions\nhistory\nreset\nopinions\nexit\n");
        var edges = Pattern.compile("(?m)^GENESIS #(\\d+) -> #(\\d+) compose native").matcher(report);
        var parents = new HashMap<String, Set<String>>();
        while (edges.find()) parents.computeIfAbsent(edges.group(2), ignored -> new HashSet<>()).add(edges.group(1));
        require(parents.values().stream().anyMatch(sources -> sources.size() > 1)
                && report.contains("REPEAT exact CHECK") && report.contains("checks=0 plans=0")
                && !report.contains("LIMIT"), "exact dedup or multiple genesis edges lost", report);
        print("RECURSION, DEDUP, GENESIS AND RESET", report);
    }

    private static String scene(String an, String dmz) {
        return block("an", an) + block("dmz", dmz);
    }

    private static String block(String label, String code) {
        return label + "\n" + code + "\n.\n";
    }

    private static String console(String input) throws Exception {
        var buffer = new ByteArrayOutputStream();
        try (var out = new PrintStream(buffer, false, StandardCharsets.UTF_8)) {
            NativeCheckConsole.console(new BufferedReader(new StringReader(input)), out);
        }
        String report = buffer.toString(StandardCharsets.UTF_8);
        require(!report.contains("ERROR "), "console error", report);
        return report;
    }

    private static long count(String text, String regex) {
        return Pattern.compile(regex).matcher(text).results().count();
    }

    private static void require(boolean passed, String label, String report) {
        if (!passed) throw new AssertionError(label + "\n" + report);
    }

    private static void print(String label, String report) {
        System.out.println("\nSCENE " + label);
        System.out.print(report);
    }
}
