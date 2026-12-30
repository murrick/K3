package org.kanger;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Qualification {
    private static final String NEGATIVE = "!@x a(x) -> ~p(x); !@x t(x) -> q(x);";
    private static final String POSITIVE_S = "!@x q(x) -> s(x);";
    private static final String NEGATIVE_S = "!@x q(x) -> ~s(x);";
    private static final Pattern PRODUCT = Pattern.compile("^P #\\d+ (\\S+) ", Pattern.MULTILINE);
    private static int cases;

    public static void main(String[] args) throws Exception {
        check("009c conflict", NEGATIVE, "!a(1);", "!p(1); !t(1);", 0, 2, 0,
                "!q(1.0);", "?a(1.0);", "?p(1.0);");
        check("009c no conflict", NEGATIVE, "!a(1);", "!t(1);", 0, 0, 0, "!q(1.0);", "?p(1.0);");
        String old = "!~p(1); !~a(1); !q(1); !t(1);";
        check("009d A", NEGATIVE, "!a(1);", old, 1, 0, 0);
        check("009d B", "", "!a(1);", old, 1, 0, 0);
        check("009d C", "!@x q(x) -> r(x);", "!a(1);", old, 1, 0, 0, "!r(1.0);");
        for (String an : List.of(POSITIVE_S + NEGATIVE_S, NEGATIVE_S + POSITIVE_S)) {
            String order = an.startsWith(POSITIVE_S) ? "direct" : "reverse";
            check("009e " + order, an, "", "!q(1);", 0, 0, 1, "!s(1.0);", "?s(1.0);");
            check("009f A " + order, an, "", "!q(1); !s(1);", 0, 2, 0, "?s(1.0);", "?q(1.0);");
            check("009f B " + order, an, "", "!q(1); !~s(1);", 0, 2, 0, "!s(1.0);", "?q(1.0);");
            check("009g A " + order, an, "", "!~q(1); !~s(1);", 0, 0, 0);
            check("009g B " + order, an, "", "!~q(1); !s(1);", 0, 0, 0);
        }
        duplicates("T1", "[T1, T2]", "!p(1);", "!p(1);", "");
        duplicates("T2", "[T2, T3]", "", "!p(1);", "!p(1);");
        duplicates("T1", "[T1, T2, T3]", "!p(1);", "!p(1);", "!p(1);");
        nativeCauseScenes();
        recursiveCause();
        lifecycle();
        unsupported();
        System.out.println("QUALIFICATION PASS cases=" + cases);
    }

    private static String check(String name, String an, String x, String dmz,
                                long old, long cross, long internal, String... products) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            NativeCheckConsole.inspect(new String[]{an, x, dmz}, true, out);
        }
        String report = bytes.toString(StandardCharsets.UTF_8);
        Matcher matcher = PRODUCT.matcher(report);
        List<String> actual = new ArrayList<>();
        while (matcher.find()) actual.add(matcher.group(1));
        require(actual.stream().sorted().toList().equals(Arrays.stream(products).sorted().toList()), name, report);
        require(count(report, "COLLISION OLD ") == old && count(report, "COLLISION CROSS ") == cross
                && count(report, "COLLISION INTERNAL ") == internal, name, report);
        if (!name.startsWith("Cause "))
            for (String product : products) verifyCauses(name, report, product);
        require(report.contains("Native COMPLETED collision=" + (old + cross + internal > 0))
                && report.contains("Observation COMPLETE")
                && report.contains("Solutions=0 Values=0")
                && report.contains("T4 discarded; T1-T3 rule inventories unchanged")
                && report.contains("Temporary Mind stack released") && !report.contains("query=true"), name, report);
        System.out.println("PASS " + name);
        System.out.print(report);
        cases++;
        return report;
    }

    private static void verifyCauses(String name, String report, String product) {
        String[] lines = report.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("P ") || !lines[i].contains(" " + product + " ")) continue;
            List<String> causes = new ArrayList<>();
            for (int j = i + 1; j < lines.length && lines[j].startsWith("  "); j++) {
                if (lines[j].startsWith("  Cause ")) causes.add(lines[j]);
                if (lines[j].startsWith("    donor=") && !causes.isEmpty()) {
                    int last = causes.size() - 1;
                    causes.set(last, causes.get(last) + " " + lines[j].trim());
                }
            }
            require(!causes.isEmpty() && causes.stream().allMatch(line -> line.contains("owner=T1")
                    && line.contains(" joint=") && line.contains(" donor=#")
                    && !line.contains("UNRESOLVED")), name, report);
            if (name.startsWith("009e")) {
                String rule = product.startsWith("?") ? "q(x) -> ~s(x)" : "q(x) -> s(x)";
                require(causes.size() == 1 && causes.get(0).contains(rule)
                        && causes.get(0).contains("!q(1.0); owner=T3"), name, report);
            }
            if (name.startsWith("009f")) {
                boolean a = name.startsWith("009f A");
                String rule = a ? "q(x) -> ~s(x)" : "q(x) -> s(x)";
                String donor = product.equals("?q(1.0);") ? (a ? "!s(1.0);" : "?s(1.0);") : "!q(1.0);";
                verifyGroup(report, product, 1, rule, donor + " owner=T3");
            }
            if ((name.equals("009c conflict") || name.startsWith("duplicate"))
                    && product.startsWith("?")) {
                boolean backward = product.equals("?a(1.0);");
                String donor = backward ? "!p(1.0);" : "!a(1.0);";
                String owner = name.equals("009c conflict") ? (backward ? "T3" : "T2")
                        : (backward && name.startsWith("duplicate [T2") ? "T2" : "T1");
                verifyGroup(report, product, 1, "a(x) -> ~p(x)", donor + " owner=" + owner);
            }
            if (product.equals("!r(1.0);") || product.equals("!q(1.0);")) {
                String rule = product.startsWith("!r") ? "q(x) -> r(x)" : "t(x) -> q(x)";
                String donor = product.startsWith("!r") ? "!q(1.0);" : "!t(1.0);";
                require(causes.size() == 1 && causes.get(0).contains(rule)
                        && causes.get(0).contains(donor + " owner=T3"), name, report);
            }
        }
    }

    private static void nativeCauseScenes() throws Exception {
        String a = "!@x a(x) -> p(x);";
        String b = "!@x b(x) -> p(x);";
        String c = "!@x c(x) -> ~p(x);";
        String inputs = "!a(1); !b(1); !c(1);";
        for (String an : List.of(a + b + c, c + b + a)) {
            String name = an.startsWith(a) ? "Cause A direct" : "Cause A reverse";
            String report = check(name, an, "", inputs, 0, 0, 1, "!p(1.0);", "?p(1.0);");
            verifyGroup(report, "!p(1.0);", 2, "a(x) -> p(x)", "!a(1.0); owner=T3");
            verifyGroup(report, "!p(1.0);", 2, "b(x) -> p(x)", "!b(1.0); owner=T3");
            verifyGroup(report, "?p(1.0);", 1, "c(x) -> ~p(x)", "!c(1.0); owner=T3");
        }
        String report = check("Cause B", "!@x (a(x) && b(x)) -> p(x);" + c, "", inputs,
                0, 0, 1, "!p(1.0);", "?p(1.0);");
        verifyGroup(report, "!p(1.0);", 1, "a(x) && b(x)) -> p(x)", "!a(1.0); owner=T3", "!b(1.0); owner=T3");
        verifyGroup(report, "?p(1.0);", 1, "c(x) -> ~p(x)", "!c(1.0); owner=T3");
    }

    private static void recursiveCause() throws Exception {
        String report = check("Cause recursive", "!@x a(x) -> p(x); !@x p(x) -> r(x);",
                "", "!a(1);", 0, 0, 0, "!p(1.0);", "!r(1.0);");
        require(Pattern.compile("^P .* !r\\(1\\.0\\); owner=T4.*\\R"
                + "  Cause .*p\\(x\\) -> r\\(x\\); owner=T1.*joint=1\\R"
                + "    donor=.* !p\\(1\\.0\\); owner=T4.*\\R"
                + "      Cause .*a\\(x\\) -> p\\(x\\); owner=T1.*joint=1\\R"
                + "        donor=.* !a\\(1\\.0\\); owner=T3", Pattern.MULTILINE)
                .matcher(report).find(), "Cause recursive", report);
    }

    private static void verifyGroup(String report, String product, int count,
                                    String basis, String... donors) {
        String[] lines = report.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].startsWith("P ") || !lines[i].contains(" " + product + " ")) continue;
            List<List<String>> groups = new ArrayList<>();
            for (int j = i + 1; j < lines.length && lines[j].startsWith("  "); j++) {
                if (lines[j].startsWith("  Cause ")) groups.add(new ArrayList<>());
                groups.get(groups.size() - 1).add(lines[j]);
            }
            require(groups.size() == count && groups.stream().anyMatch(group ->
                    group.get(0).contains(basis) && group.get(0).contains("owner=T1")
                    && group.get(0).endsWith(" joint=" + donors.length)
                    && group.size() == donors.length + 1
                    && Arrays.stream(donors).allMatch(donor -> group.stream()
                            .anyMatch(line -> line.startsWith("    donor=#")
                                    && line.contains(donor)))), product, report);
            return;
        }
        throw new AssertionError("Missing " + product + "\n" + report);
    }

    private static void duplicates(String owner, String floors, String an, String x, String dmz) throws Exception {
        String name = "duplicate " + floors;
        String report = check(name, "!@x a(x) -> ~p(x); !a(1);" + an, x, dmz,
                0, 2, 0, "?a(1.0);", "?p(1.0);");
        Matcher canonical = Pattern.compile("!p\\(1\\.0\\); owner=" + owner
                + " semantic=(S\\d+) inputs=" + Pattern.quote(floors)).matcher(report);
        require(canonical.find(), name, report);
        String identity = canonical.group(1);
        List<String> appearances = report.lines()
                .filter(line -> line.startsWith("INPUT ") && line.endsWith("!p(1);")).toList();
        require(appearances.size() == floors.split(",").length
                && appearances.stream().allMatch(line -> line.contains("semantic=" + identity + " "))
                && appearances.stream().map(line -> line.split(" ")[2]).distinct().count() == 1, name, report);
        require(report.lines().anyMatch(line -> line.startsWith("COLLISION CROSS ")
                && line.contains("?p(1.0); owner=T4") && line.contains("!p(1.0); owner=" + owner)
                && line.contains("inputs=" + floors)), name, report);
    }

    private static void lifecycle() throws Exception {
        String commands = """
                an
                !@x q(x) -> s(x);
                .
                dmz
                !q(1);
                .
                show
                check
                check
                dmz
                !q(1)
                .
                check
                dmz
                ?q(1);
                .
                check
                dmz
                !q(;
                .
                check
                reset
                check
                exit
                """;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            NativeCheckConsole.console(new BufferedReader(new StringReader(commands)), out);
        }
        String report = bytes.toString(StandardCharsets.UTF_8);
        require(count(report, "P count=1") == 2 && count(report, "P count=0") == 1
                && count(report, "ERROR ") == 3 && count(report, "Temporary Mind stack released") == 3
                && report.contains("RESET") && report.contains("expected ;")
                && report.contains("accepts KANGER assertions only") && !report.contains("query=true"),
                "lifecycle", report);
        System.out.println("PASS lifecycle");
        System.out.print(report);
        cases++;
    }

    private static void unsupported() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            NativeCheckConsole.inspect(new String[]{"!@x q(x) && x = 1 -> s(x);", "", ""}, true, out);
            NativeCheckConsole.inspect(new String[]{"!@a $u rel(a,u);", "", ""}, true, out);
        }
        String report = bytes.toString(StandardCharsets.UTF_8);
        require(report.contains("Native NOT_RUN observation=UNSUPPORTED (executable predicates/functions)")
                && report.contains("Native COMPLETED collision=false")
                && report.contains("Observation UNSUPPORTED [dependent witness profile]")
                && count(report, "Temporary Mind stack released") == 2, "unsupported profile", report);
        System.out.println("PASS unsupported profile");
        System.out.print(report);
        cases++;
    }

    private static long count(String report, String start) {
        return report.lines().filter(line -> line.startsWith(start)).count();
    }

    private static void require(boolean valid, String name, String report) {
        if (!valid) throw new AssertionError(name + "\n" + report);
    }
}
