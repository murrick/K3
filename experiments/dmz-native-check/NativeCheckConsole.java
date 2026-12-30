package org.kanger;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;
import org.kanger.compiler.Token;
import org.kanger.enums.QueryPass;
import org.kanger.enums.Tools;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.primitives.Cause;
import org.kanger.units.Domain;
import org.kanger.units.Rule;

/** Disposable, in-memory inspection of one native CHECK. */
public final class NativeCheckConsole {
    private static final String[] FLOORS = {"T1", "T2", "T3", "T4"};

    public static void main(String[] args) throws Exception {
        try (BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            console(input, System.out);
        }
    }

    static void console(BufferedReader input, PrintStream out) throws Exception {
        String[] scene = {"", "", ""};
        OpinionSession session = new OpinionSession(out);
        out.println("step, run, opinions, history, opinion, ask ?..., limits <checks> <depth> <opinions>");
        out.println("Native CHECK | an, x, dmz (multiline, end with .), show, check, reset, exit");
        try {
            for (String line; (line = input.readLine()) != null;) {
                try {
                    String command = line.trim();
                    var space = new NativeOpinionPass.Space(scene[0], scene[1]);
                    if (command.startsWith("options ")) {
                        String[] words = command.split("\\s+");
                        if (words.length != 3 || !words[1].equals("traversal-budget"))
                            throw new IllegalArgumentException("options traversal-budget <visits>");
                        session.traversalBudget(Long.parseLong(words[2]));
                        continue;
                    }
                    if (command.startsWith("limits ")) {
                        String[] words = command.split("\\s+");
                        if (words.length != 4) throw new IllegalArgumentException("limits <checks> <depth> <opinions>");
                        session.limits(Integer.parseInt(words[1]), Integer.parseInt(words[2]), Integer.parseInt(words[3]));
                        continue;
                    }
                    if (command.startsWith("ask ")) {
                        session.ask(space, command.substring(4).trim());
                        continue;
                    }
                    switch (command) {
                        case "an" -> scene[0] = readBlock(input);
                        case "x" -> scene[1] = readBlock(input);
                        case "dmz" -> {
                            scene[2] = readBlock(input);
                            session.resetOpinions();
                        }
                        case "opinion" -> session.seed(space, readBlock(input));
                        case "opinions" -> session.show(space);
                        case "options" -> out.println("traversal-budget=" + session.traversalBudget());
                        case "history" -> session.history();
                        case "step", "run" -> {
                            if (session.empty()) session.seed(space, scene[2]);
                            if (!session.empty()) session.step(space, command.equals("run"));
                        }
                        case "show" -> inspect(scene, false, out);
                        case "check" -> inspect(scene, true, out);
                        case "reset" -> {
                            scene = new String[]{"", "", ""};
                            session.releaseWitnessCatalog();
                            session = new OpinionSession(out);
                            out.println("RESET");
                        }
                        case "exit" -> { return; }
                        case "" -> { }
                        default -> out.println("Unknown command. Use an, x, dmz, show, check, reset or exit.");
                    }
                } catch (Exception failure) {
                    out.println("ERROR " + failure.getClass().getSimpleName() + ": " + failure.getMessage());
                }
            }
        } finally {
            session.releaseWitnessCatalog();
        }
    }

    private static String readBlock(BufferedReader input) throws Exception {
        StringBuilder text = new StringBuilder();
        for (String line; (line = input.readLine()) != null;) {
            if (line.trim().equals(".")) return text.toString();
            text.append(line).append('\n');
        }
        throw new IllegalArgumentException("Expected . to finish a scene block");
    }

    private record Input(String floor, String statement, long ruleId, Integer semantic) {}
    private record Support(Long basis, List<Long> donors, boolean legacy) {}
    private record Entry(long id, String owner, String statement, boolean generated,
                         boolean query, Integer semantic, List<Support> causes) {}

    private static final class Inspection implements AutoCloseable {
        private final User user = new User();
        private final List<Mind> stack = new ArrayList<>();
        private final List<TerminalSupportCapture.Ground> semantics = new ArrayList<>();
        private final List<Input> inputs = new ArrayList<>();
        private final List<String> gaps = new ArrayList<>();

        Inspection() throws Exception {
            stack.add(new Mind(user));
            user.setCurrentMind(stack.get(0));
        }

        Mind push() throws Exception {
            Mind child = Mind.ephemeralChild(stack.get(stack.size() - 1));
            stack.add(child);
            user.setCurrentMind(child);
            return child;
        }

        void pop() throws Exception {
            Mind child = stack.remove(stack.size() - 1);
            Mind parent = stack.get(stack.size() - 1);
            try {
                parent.discardEphemeral(child);
            } finally {
                user.setCurrentMind(parent);
            }
            if (parent.pendingTransactionCount() != 0)
                throw new IllegalStateException("Unreleased child of Mind " + parent.getId());
        }

        @Override public void close() throws Exception {
            while (stack.size() > 1) pop();
            if (stack.get(0).pendingTransactionCount() != 0)
                throw new IllegalStateException("Unreleased root child");
            user.setCurrentMind(null);
        }

        String owner(Rule rule) {
            for (int i = 0; i < stack.size(); i++)
                if (stack.get(i).getId() == rule.getMindId()) return FLOORS[i];
            return "UNRESOLVED";
        }

        Integer semantic(Rule rule, Mind mind) throws Exception {
            if (!rule.isStored() || rule.isQuery() || rule.getTree().size() != 1
                    || rule.getTree().get(0).size() != 1 || !rule.getDomain().isComplete()) return null;
            TerminalSupportCapture.Ground ground = TerminalSupportCapture.Ground.capture(rule.getDomain(), mind);
            if (ground == null) return null;
            for (int i = 0; i < semantics.size(); i++)
                if (ground.equivalent(semantics.get(i))) return i + 1;
            semantics.add(ground);
            return semantics.size();
        }

        void compile(Mind mind, int floor, String text) throws Exception {
            Compiller compiler = new Compiller(mind);
            Token token = null;
            int end = 0;
            while ((token = Tools.extractLine(text, token)) != null) {
                String statement = token.getToken(text).trim();
                end = token.getPos() + token.getLen();
                if (!statement.startsWith("!"))
                    throw new IllegalArgumentException(FLOORS[floor] + " accepts KANGER assertions only");
                try {
                    Rule rule = (Rule) compiler.compileLine(
                            Parser.parse(statement.substring(1), token.getPos() + 1), true,
                            statement, false, new LinkedList<ITerm>());
                    inputs.add(new Input(FLOORS[floor], statement, rule.getId(), semantic(rule, mind)));
                } catch (Exception failure) {
                    throw new IllegalArgumentException(FLOORS[floor] + " " + statement + " " + failure.getMessage(), failure);
                }
            }
            String remainder = text.substring(end);
            Token remaining = new Token();
            while ((remaining = Parser.nextToken(remainder, remaining)) != null) {
                String fragment = remaining.getToken(remainder);
                if (!fragment.startsWith("//") && !fragment.startsWith("/*"))
                    throw new IllegalArgumentException(FLOORS[floor] + " expected ; after final assertion");
            }
        }

        Map<Long, Entry> inventory(Mind mind) throws Exception {
            Map<Long, Entry> entries = new TreeMap<>();
            for (IRule item : mind.getRules()) {
                Rule rule = (Rule) item;
                if (rule.isDeleted(mind)) continue;
                List<Support> causes = new ArrayList<>();
                for (ICause cause : rule.getCauses()) {
                    IRule basis = cause.getRule(mind);
                    List<Long> donors = cause.getDonors(mind).stream()
                            .map(donor -> donor == null ? null : donor.getId()).toList();
                    boolean legacy = cause instanceof Cause nativeCause && nativeCause.getDonor() != null;
                    causes.add(new Support(basis == null ? null : basis.getId(), donors, legacy));
                }
                causes.sort(java.util.Comparator.comparing(Support::toString));
                entries.put(rule.getId(), new Entry(rule.getId(), owner(rule),
                        rule.isStored() ? rule.getDomain().toString(mind) : rule.getOrigin(),
                        rule.isGenerated(), rule.isQuery(), semantic(rule, mind), List.copyOf(causes)));
            }
            return entries;
        }

        List<String> memberships(Entry entry) {
            List<String> floors = new ArrayList<>();
            for (Input input : inputs) {
                boolean same = entry.semantic == null ? entry.id == input.ruleId
                        : entry.semantic.equals(input.semantic);
                if (same && !floors.contains(input.floor)) floors.add(input.floor);
            }
            return floors;
        }

        String describe(Entry entry) {
            String key = entry.semantic == null ? "n/a" : "S" + entry.semantic;
            String membership = entry.semantic == null ? "native-inputs=" : "inputs=";
            return "#" + entry.id + " " + entry.statement + " owner=" + entry.owner
                    + " semantic=" + key + " " + membership + memberships(entry)
                    + " generated=" + entry.generated + " query=" + entry.query;
        }

        void printEntry(String label, Entry entry, Map<Long, Entry> all, PrintStream out) {
            out.println(label + describe(entry));
            printCauses(entry, all, "  ", new HashSet<>(), out);
        }

        void printCauses(Entry entry, Map<Long, Entry> all, String indent,
                         Set<Long> path, PrintStream out) {
            if (entry.causes.isEmpty()) return;
            if (!path.add(entry.id)) {
                out.println(indent + "CYCLE #" + entry.id);
                return;
            }
            for (Support cause : entry.causes) {
                Entry basis = cause.basis == null ? null : all.get(cause.basis);
                out.println(indent + "Cause rule=" + endpoint(basis)
                        + (cause.legacy ? " legacy-flat=" : " joint=") + cause.donors.size());
                if (cause.legacy) gaps.add("legacy flat Cause");
                if (cause.donors.isEmpty()) gaps.add("Cause without resolved donors");
                if (basis != null) printCauses(basis, all, indent + "    ", path, out);
                for (Long id : cause.donors) {
                    Entry donor = id == null ? null : all.get(id);
                    out.println(indent + "  donor=" + endpoint(donor));
                    if (donor != null) printCauses(donor, all, indent + "    ", path, out);
                }
            }
            path.remove(entry.id);
        }

        private String endpoint(Entry entry) {
            if (entry != null) return describe(entry);
            gaps.add("unresolved Cause endpoint");
            return "UNRESOLVED";
        }

        void printFloor(String floor, Map<Long, Entry> all, PrintStream out) {
            out.println(floor + " own records:");
            for (Entry entry : all.values())
                if (entry.owner.equals(floor)) printEntry("  ", entry, all, out);
        }

        boolean nativeProfile(Mind mind) throws Exception {
            for (IRule item : mind.getRules()) {
                Rule rule = (Rule) item;
                if (rule.isDeleted(mind)) continue;
                for (List<Domain> branch : rule.getTree())
                    for (Domain domain : branch)
                        if (domain.isSystem(mind) || !domain.getArguments().getFunctions(mind).isEmpty()) return false;
            }
            return true;
        }

        void execute(Mind work, Map<Long, Entry> before, PrintStream out) throws Exception {
            if (!nativeProfile(work)) {
                out.println("Native NOT_RUN observation=UNSUPPORTED (executable predicates/functions)");
                return;
            }
            if (CanonicalCVarInstance.hasScopedWitnesses(work)) gaps.add("dependent witness profile");
            try (CollisionProofCapture capture = CollisionProofCapture.begin()) {
                work.setQueryPass(QueryPass.CHECK);
                final boolean conflict;
                try {
                    work.link(null, false);
                    conflict = work.analyze(null, false);
                } catch (Exception failure) {
                    out.println("Native FAILED observation=NOT_COMPLETED");
                    throw failure;
                }
                out.println("Native COMPLETED collision=" + conflict);
                Map<Long, Entry> after = inventory(work);
                int products = 0;
                for (Entry entry : after.values()) {
                    if (entry.query) gaps.add("query record #" + entry.id);
                    if (before.containsKey(entry.id)) continue;
                    if (!entry.owner.equals("T4")) {
                        printEntry("UNATTRIBUTED ", entry, after, out);
                        gaps.add("new record without T4 ownership #" + entry.id);
                        continue;
                    }
                    printEntry("P ", entry, after, out);
                    products++;
                    if (!entry.generated || entry.semantic == null) gaps.add("unsupported production #" + entry.id);
                }
                for (Entry entry : before.values())
                    if (!entry.equals(after.get(entry.id))) gaps.add("input record changed in work view #" + entry.id);
                out.println("P count=" + products);
                if (capture.branchClosureSnapshot().isEmpty()) {
                    List<CollisionProofCapture.Conflict> pairs = capture.snapshot();
                    for (CollisionProofCapture.Conflict pair : pairs)
                        printPair(pair, before, after, out);
                    if (conflict != !pairs.isEmpty()) gaps.add("analysis boolean and pair capture differ");
                } else {
                    gaps.add("grouped witnesses present; native pair snapshot unavailable");
                    for (ContextQualification.CollisionWitness group : capture.branchClosureSnapshot())
                        out.println("COLLISION UNSUPPORTED GROUP " + group.getLeft() + " <> " + group.getRight());
                }
                out.println("Solutions=" + work.getSolutions().size() + " Values=" + work.getValues().size());
                out.println(gaps.isEmpty() ? "Observation COMPLETE" :
                        "Observation UNSUPPORTED " + new java.util.LinkedHashSet<>(gaps));
            }
        }

        void printPair(CollisionProofCapture.Conflict pair, Map<Long, Entry> before,
                       Map<Long, Entry> after, PrintStream out) {
            long leftId = pair.left.nodes.get(pair.left.root).nativeRule;
            long rightId = pair.right.nodes.get(pair.right.root).nativeRule;
            Entry left = after.get(leftId);
            Entry right = after.get(rightId);
            if (left == null || right == null) {
                out.println("COLLISION UNSUPPORTED #" + leftId + " <> #" + rightId);
                gaps.add("unresolved collision participant");
                return;
            }
            String kind = kind(left, right, before);
            out.println("COLLISION " + kind + " " + describe(left) + " <> " + describe(right));
            if (kind.equals("UNSUPPORTED") || left.semantic == null || right.semantic == null)
                gaps.add("unsupported pair endpoints");
        }

        private String kind(Entry left, Entry right, Map<Long, Entry> before) {
            if (left.owner.equals("UNRESOLVED") || right.owner.equals("UNRESOLVED")) return "UNSUPPORTED";
            boolean leftNew = !before.containsKey(left.id);
            boolean rightNew = !before.containsKey(right.id);
            if (leftNew != left.owner.equals("T4") || rightNew != right.owner.equals("T4")) return "UNSUPPORTED";
            if ((leftNew && !left.generated) || (rightNew && !right.generated)) return "UNSUPPORTED";
            if (leftNew && rightNew) return "INTERNAL";
            if (leftNew || rightNew) return "CROSS";
            return "OLD";
        }
    }

    static void inspect(String[] scene, boolean run, PrintStream out) throws Exception {
        try (Inspection inspection = new Inspection()) {
            List<Map<Long, Entry>> lower = new ArrayList<>();
            for (int floor = 0; floor < scene.length; floor++) {
                Mind mind = floor == 0 ? inspection.stack.get(0) : inspection.push();
                inspection.compile(mind, floor, scene[floor]);
                lower.add(inspection.inventory(mind));
            }
            for (Input input : inspection.inputs)
                out.println("INPUT " + input.floor + " #" + input.ruleId + " "
                        + (input.semantic == null ? "semantic=n/a" : "semantic=S" + input.semantic) + " " + input.statement);
            Map<Long, Entry> before = lower.get(2);
            for (int i = 0; i < scene.length; i++) inspection.printFloor(FLOORS[i], before, out);
            out.println("T4 own records before CHECK: []");
            if (!run) return;
            Mind work = inspection.push();
            try {
                inspection.execute(work, before, out);
            } finally {
                inspection.pop();
                for (int i = 0; i < lower.size(); i++)
                    if (!lower.get(i).equals(inspection.inventory(inspection.stack.get(i))))
                        throw new IllegalStateException(FLOORS[i] + " changed after discard");
                out.println("T4 discarded; T1-T3 rule inventories unchanged");
            }
        }
        out.println("Temporary Mind stack released");
    }

    private NativeCheckConsole() {}
}
