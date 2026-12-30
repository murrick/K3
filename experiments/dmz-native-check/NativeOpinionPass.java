package org.kanger;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;
import org.kanger.compiler.Token;
import org.kanger.enums.Tools;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.primitives.Cause;
import org.kanger.units.Domain;
import org.kanger.units.Rule;

/** The native objects are inspected within the lifetime of a CHECK overlay. */
final class NativeOpinionPass implements AutoCloseable {
    record Space(String an, String x) {}
    record Fact(long atom, boolean sign, String source) {
        boolean witness() { return atom < 0; }
        @Override public String toString() { return source; }
    }
    record Group(String rule, List<Fact> required, List<String> fixedDonors) {}
    record Residue(Set<Fact> common, Set<Fact> candidates, Map<Fact, List<Group>> graph,
                   Set<Fact> asserted) {
        static Residue empty() { return new Residue(Set.of(), Set.of(), Map.of(), Set.of()); }

        Set<Fact> distribute(Set<Fact> selected, PrintStream out) throws Unsupported {
            Set<Fact> eligible = new LinkedHashSet<>(selected);
            eligible.addAll(candidates);
            eligible.removeIf(fact -> selected.stream().anyMatch(choice -> opposite(fact, choice)));
            Set<Fact> available = new LinkedHashSet<>();
            for (Fact fact : eligible) if (asserted.contains(fact)) available.add(fact);
            boolean progress;
            do {
                progress = false;
                for (Fact fact : eligible) {
                    if (available.contains(fact)) continue;
                    for (Group group : graph.getOrDefault(fact, List.of())) {
                        if (available.containsAll(group.required)) {
                            available.add(fact);
                            progress = true;
                            break;
                        }
                    }
                }
            } while (progress);
            Set<Fact> result = new LinkedHashSet<>();
            for (Fact fact : candidates) {
                if (eligible.contains(fact) && available.contains(fact)) {
                    result.add(fact);
                    out.println("RESIDUAL INCLUDE " + fact + " " + graph.getOrDefault(fact, List.of()).stream()
                            .filter(group -> available.containsAll(group.required)).toList());
                } else {
                    String reason = eligible.contains(fact) ? "no complete grounded native group" : "opposes selection";
                    out.println("RESIDUAL OMIT " + fact + " " + reason + " " + graph.getOrDefault(fact, List.of()));
                }
            }
            if (contradicts(result)) throw new Unsupported("ambiguous residual signs " + result);
            return freeze(result);
        }
    }

    record Pair(Fact first, Fact second) {}
    record Choice(Fact root, Set<Fact> members) {}
    record Row(Choice first, Choice second) {}
    record Result(Set<Fact> next, List<Row> rows, Residue residue, Set<Fact> blocked, String status,
                  NativeSeparation nativeSeparation, NativeVariantPlan nativePlan) {
        Result(Set<Fact> next, List<Row> rows, Residue residue, Set<Fact> blocked, String status) {
            this(next, rows, residue, blocked, status, null, null);
        }
    }
    static final class Unsupported extends Exception {
        Unsupported(String message) { super(message); }
    }

    /** Logical keys come from Core's typed, signed Ground, independent of Rule IDs. */
    static final class Vocabulary {
        private record Atom(TerminalSupportCapture.Ground shape, Map<Boolean, Fact> signs) {}
        private final List<Atom> atoms = new ArrayList<>();

        private final Map<Fact, SentenceProjection.Assertion> snapshots = new LinkedHashMap<>();
        private final Map<Long, Fact> witnessFacts = new LinkedHashMap<>();
        private Mind catalogRoot;
        private Mind witnessCatalog;

        void clearWitnesses() throws Exception {
            if (witnessCatalog == null) return;
            catalogRoot.discardEphemeral(witnessCatalog);
            snapshots.keySet().removeIf(Fact::witness);
            witnessFacts.clear();
            witnessCatalog = null;
            catalogRoot = null;
        }

        private Fact resolveWitness(Rule rule, Mind mind) throws Exception {
            SentenceProjection.Assertion detached;
            try {
                detached = SentenceProjection.extract(mind, rule.getId());
            } catch (IllegalArgumentException failure) {
                throw new Unsupported("unsupported witness assertion #" + rule.getId() + ": " + failure.getMessage());
            }
            if (witnessCatalog == null) {
                catalogRoot = new Mind(new User());
                witnessCatalog = Mind.ephemeralChild(catalogRoot);
            }
            long id = SentenceProjection.stage(witnessCatalog, List.of(detached)).get(0);
            Fact fact = witnessFacts.get(id);
            if (fact == null) {
                Rule canonical = witnessCatalog.getRules().get(id);
                // Negative handles are reserved for native catalog Rule IDs.
                fact = new Fact(-1 - id, canonical.getDomain().isAntc(), canonical.getOrigin());
                witnessFacts.put(id, fact);
                snapshots.put(fact, detached);
            }
            return fact;
        }

        Rule project(Fact fact, Mind target) throws Exception {
            return project(List.of(fact), target).get(0);
        }

        List<Rule> project(Collection<Fact> facts, Mind target) throws Exception {
            List<SentenceProjection.Assertion> detached = new ArrayList<>();
            for (Fact fact : facts) {
                SentenceProjection.Assertion snapshot = snapshots.get(fact);
                if (snapshot == null) throw new Unsupported("missing detached assertion " + fact);
                detached.add(snapshot);
            }
            List<Long> ids = SentenceProjection.stage(target, detached);
            List<Rule> records = new ArrayList<>();
            for (long id : ids) records.add(target.getRules().get(id));
            return records;
        }

        Fact resolve(Rule rule, Mind mind) throws Exception {
            if (rule.isQuery() || rule.getTree().size() != 1
                    || rule.getTree().get(0).size() != 1)
                throw new Unsupported("non-ground assertion #" + rule.getId());
            if (hasWitness(rule, mind)) return resolveWitness(rule, mind);
            if (!rule.isStored() || !rule.getDomain().isComplete())
                throw new Unsupported("non-ground assertion #" + rule.getId());
            var ground = TerminalSupportCapture.Ground.capture(rule.getDomain(), mind);
            if (ground == null) throw new Unsupported("dependent witness or unsupported value #" + rule.getId());
            var shape = new TerminalSupportCapture.Ground(ground.predicate, true, ground.arguments);
            int i = 0;
            while (i < atoms.size() && !shape.equivalent(atoms.get(i).shape)) i++;
            if (i == atoms.size()) atoms.add(new Atom(shape, new java.util.HashMap<>()));
            String printed = rule.getDomain().toString(mind);
            if (!printed.startsWith("!") && !printed.startsWith("?"))
                throw new Unsupported("unsupported literal rendering " + printed);
            String source = printed.startsWith("?") ? "!~" + printed.substring(1) : printed;
            int id = i;
            Fact fact = atoms.get(i).signs.computeIfAbsent(ground.sign, sign -> new Fact(id, sign, source));
            if (!snapshots.containsKey(fact))
                snapshots.put(fact, SentenceProjection.extract(mind, rule.getId()).withDisplay(fact.source));
            return fact;
        }
    }

    @FunctionalInterface interface ChildAction { void run(Mind child) throws Exception; }
    private final Vocabulary vocabulary;
    private final PrintStream out;
    private final User user = new User();
    private final Mind root;
    final Mind base;
    private final Set<Long> fixedIds;
    final Set<Fact> fixed;
    private final List<String> rootBefore;

    NativeOpinionPass(Space space, Vocabulary vocabulary, PrintStream out) throws Exception {
        this.vocabulary = vocabulary;
        this.out = out;
        root = new Mind(user);
        user.setCurrentMind(root);
        Mind x = null;
        try {
            compile(root, space.an);
            root.discardEphemeral(Mind.ephemeralChild(root));
            rootBefore = inventory(root);
            x = Mind.ephemeralChild(root);
            user.setCurrentMind(x);
            compile(x, space.x);
            nativeProfile(x);
            fixedIds = visible(x).keySet();
            Set<Fact> facts = new LinkedHashSet<>();
            for (Rule rule : visible(x).values()) {
                if (rule.isStored()) facts.add(vocabulary.resolve(rule, x));
            }
            fixed = freeze(facts);
            base = x;
        } catch (Exception failure) {
            if (x != null) root.discardEphemeral(x);
            user.setCurrentMind(null);
            throw failure;
        }
    }

    void child(Mind parent, ChildAction action) throws Exception {
        List<String> before = inventory(parent);
        int children = parent.pendingTransactionCount();
        Mind child = Mind.ephemeralChild(parent);
        user.setCurrentMind(child);
        try {
            action.run(child);
        } finally {
            try {
                parent.discardEphemeral(child);
                if (parent.pendingTransactionCount() != children)
                    throw new IllegalStateException("temporary child reservation leaked");
                if (!before.equals(inventory(parent)))
                    throw new IllegalStateException("parent changed after discard at T" + (parent.getTransactionLevel() + 1));
            } finally {
                user.setCurrentMind(parent);
            }
        }
    }

    @Override public void close() throws Exception {
        try {
            if (base.pendingTransactionCount() != 0) throw new IllegalStateException("live DMZ overlays");
            root.discardEphemeral(base);
            if (root.pendingTransactionCount() != 0) throw new IllegalStateException("live X overlay");
            if (!rootBefore.equals(inventory(root))) throw new IllegalStateException("T1 changed after discard");
        } finally {
            user.setCurrentMind(null);
        }
    }

    Set<Fact> parseOpinion(Mind mind, String text) throws Exception {
        Set<Fact> facts = new LinkedHashSet<>();
        for (Rule r : compile(mind, text)) facts.add(vocabulary.resolve(r, mind));
        return freeze(facts);
    }

    void add(Mind mind, Set<Fact> facts) throws Exception {
        List<Rule> records;
        try {
            records = vocabulary.project(facts, mind);
        } catch (Exception failure) {
            throw new Unsupported("cannot stage detached literals " + facts + " " + failure.getMessage());
        }
        if (records.size() != facts.size()) throw new Unsupported("staged literal count differs");
        int index = 0;
        for (Fact fact : facts) {
            if (!vocabulary.resolve(records.get(index++), mind).equals(fact))
                throw new Unsupported("literal does not round trip " + fact);
        }
    }

    private static List<Rule> compile(Mind mind, String input) throws Exception {
        Compiller compiler = new Compiller(mind);
        List<Rule> rules = new ArrayList<>();
        Token token = null;
        int end = 0;
        while ((token = Tools.extractLine(input, token)) != null) {
            String statement = token.getToken(input).trim();
            end = token.getPos() + token.getLen();
            if (!statement.startsWith("!")) throw new IllegalArgumentException("expected assertion " + statement);
            rules.add((Rule) compiler.compileLine(Parser.parse(statement.substring(1), token.getPos() + 1),
                    true, statement, false, new LinkedList<ITerm>()));
        }
        String remainder = input.substring(end);
        Token remaining = new Token();
        while ((remaining = Parser.nextToken(remainder, remaining)) != null) {
            String fragment = remaining.getToken(remainder);
            if (!fragment.startsWith("//") && !fragment.startsWith("/*"))
                throw new IllegalArgumentException("expected ; after final assertion");
        }
        return rules;
    }

    private static boolean hasWitness(Rule rule, Mind mind) throws Exception {
        for (var argument : rule.getDomain().getArguments()) {
            if (argument.getType() != org.kanger.enums.ArgumentType.TERM) continue;
            ITerm value = argument.getValue(mind);
            if (value != null && value.isCVariable()) return true;
        }
        return false;
    }

    private static void nativeProfile(Mind mind) throws Exception {
        if (CanonicalCVarInstance.hasScopedWitnesses(mind))
            throw new Unsupported("dependent witness profile");
        for (Rule rule : visible(mind).values()) {
            for (List<Domain> clause : rule.getTree()) {
                for (Domain domain : clause) {
                    if (domain.isSystem(mind) || !domain.getArguments().getFunctions(mind).isEmpty())
                        throw new Unsupported("executable predicates/functions");
                }
            }
        }
    }

    private static Map<Long, Rule> visible(Mind mind) throws Exception {
        Map<Long, Rule> rules = new TreeMap<>();
        for (IRule item : mind.getRules()) if (!item.isDeleted(mind)) rules.put(item.getId(), (Rule) item);
        return rules;
    }

    private static List<String> inventory(Mind mind) throws Exception {
        List<String> snapshot = new ArrayList<>();
        for (Rule rule : visible(mind).values()) {
            snapshot.add(rule.getId() + "@" + rule.getMindId() + " " + rule.getOrigin() + " " + rule.getCauses().hashCode());
        }
        snapshot.add(mind.getTerms().size() + ":" + mind.getPredicates().size() + ":" + mind.getTValues().size()
                + ":" + mind.getDomains().size() + ":" + mind.getExcludedDomains().size() + ":"
                + mind.getUsedDomains().size() + ":" + mind.getSolutions().size() + ":" + mind.getValues().size());
        return snapshot;
    }

    Result check(Mind work, Set<Fact> input) throws Exception {
        return check(work, input, false);
    }

    Result check(Mind work, Set<Fact> input, boolean planNative) throws Exception {
        out.println("D " + input + " CHECK physical T" + (work.getTransactionLevel() + 1));
        Set<Long> before = visible(work).keySet();
        Map<Long, Fact> movable = new LinkedHashMap<>();
        Map<Fact, Rule> byFact = new LinkedHashMap<>();
        Set<Fact> products = new LinkedHashSet<>();
        List<Rule> nativeProducts = new ArrayList<>();
        Set<Pair> pairs = new LinkedHashSet<>();
        Set<Fact> blocked = new LinkedHashSet<>();
        boolean fixedConflict = false;
        try (CollisionProofCapture capture = CollisionProofCapture.begin()) {
            boolean conflict = work.checkEphemeralOverlay(false);
            Map<Long, Rule> rules = visible(work);
            boolean collisionObserved = conflict || !capture.branchClosureSnapshot().isEmpty()
                    || !capture.snapshot().isEmpty();
            if (collisionObserved && includesWitness(work, rules.values())) {
                return separateWitnesses(work, capture, conflict, before, planNative);
            }
            for (Rule rule : rules.values()) {
                if (fixedIds.contains(rule.getId())) continue;
                if (!before.contains(rule.getId()) && (!rule.isGenerated() || rule.getMindId() != work.getId()))
                    throw new Unsupported("unattributed native record #" + rule.getId());
                if (rule.isQuery()) throw new Unsupported("query record #" + rule.getId());
                Fact fact = vocabulary.resolve(rule, work);
                movable.put(rule.getId(), fact);
                if (byFact.putIfAbsent(fact, rule) != null && !fact.witness())
                    throw new Unsupported("duplicate native literal " + fact);
                if (!before.contains(rule.getId())) {
                    products.add(fact);
                    nativeProducts.add(rule);
                }
            }
            for (Fact fact : input)
                if (!byFact.containsKey(fact) && !fixed.contains(fact))
                    throw new Unsupported("input disappeared in native CHECK " + fact);
            out.println("P " + products + " Solutions=" + work.getSolutions().size() + " Values=" + work.getValues().size());
            boolean witnessPass = movable.values().stream().anyMatch(Fact::witness)
                    || fixed.stream().anyMatch(Fact::witness);
            for (Rule product : nativeProducts) {
                if (witnessPass) out.println("  NATIVE #" + product.getId() + " " + floor(product, work)
                        + " " + product.getDomain().toString(work));
                dumpCauses(product, work, new HashSet<>(), "  ");
            }
            if (!capture.branchClosureSnapshot().isEmpty()) {
                for (var group : capture.branchClosureSnapshot())
                    out.println("GROUP " + group.getLeft() + " <> " + group.getRight());
                throw new Unsupported("grouped native collision");
            }
            List<CollisionProofCapture.Conflict> collisions = capture.snapshot();
            if (conflict != !collisions.isEmpty())
                throw new Unsupported("native collision boolean and pair capture differ");
            for (var pair : collisions) {
                long left = pair.left.nodes.get(pair.left.root).nativeRule;
                long right = pair.right.nodes.get(pair.right.root).nativeRule;
                Rule l = rules.get(left);
                Rule r = rules.get(right);
                if (l == null || r == null) throw new Unsupported("unresolved native collision participant");
                Fact a = vocabulary.resolve(l, work);
                Fact b = vocabulary.resolve(r, work);
                if (!opposite(a, b)) throw new Unsupported("non-antipodal native pair " + a + " " + b);
                boolean external = fixedIds.contains(left) || fixedIds.contains(right);
                boolean newLeft = l.getMindId() == work.getId();
                boolean newRight = r.getMindId() == work.getId();
                String kind = external ? "FIXED" : newLeft != newRight ? "CROSS"
                        : newLeft ? "INTERNAL" : "OLD";
                out.println("PAIR " + kind + " " + a + " " + floor(l, work) + " <> " + b + " " + floor(r, work));
                if (!external) pairs.add(a.sign ? new Pair(a, b) : new Pair(b, a));
                else if (fixedIds.contains(left) && fixedIds.contains(right)) fixedConflict = true;
                else blocked.add(fixedIds.contains(left) ? b : a);
            }
        }
        if (fixedConflict || pairs.isEmpty() && !blocked.isEmpty())
            return new Result(Set.of(), List.of(), Residue.empty(), freeze(blocked), "EXCLUDED fixed boundary");
        if (pairs.isEmpty()) {
            Set<Fact> next = new LinkedHashSet<>(input);
            next.addAll(byFact.keySet());
            if (contradicts(next)) throw new Unsupported("unreported native antipodes in D or P");
            return new Result(freeze(next), List.of(), Residue.empty(), Set.of(), "ACCEPT");
        }
        Map<Fact, Choice> areas = new LinkedHashMap<>();
        Set<Fact> assigned = new LinkedHashSet<>();
        Set<Fact> allCuts = new LinkedHashSet<>();
        List<Row> rows = new ArrayList<>();
        for (Pair pair : pairs) {
            for (Fact rootFact : List.of(pair.first, pair.second)) {
                if (areas.containsKey(rootFact)) continue;
                Set<Fact> included = new LinkedHashSet<>();
                Set<Fact> cut = new LinkedHashSet<>();
                walk(byFact.get(rootFact), rootFact, blocked, movable, work, included, cut);
                if (contradicts(included)) throw new Unsupported("ambiguous causal area " + rootFact + " " + included);
                out.println("AREA " + rootFact + " includes=" + included + " cut=" + cut);
                assigned.addAll(included);
                allCuts.addAll(cut);
                areas.put(rootFact, new Choice(rootFact, freeze(included)));
            }
            rows.add(new Row(areas.get(pair.first), areas.get(pair.second)));
        }
        Set<Fact> unallocatedD = new LinkedHashSet<>(input);
        Set<Fact> unallocatedP = new LinkedHashSet<>(products);
        Set<Fact> roots = areas.keySet();
        unallocatedD.removeAll(assigned);
        unallocatedD.removeAll(roots);
        unallocatedP.removeAll(assigned);
        unallocatedP.removeAll(roots);
        unallocatedD.removeAll(allCuts);
        unallocatedP.removeAll(allCuts);
        out.println("RESIDUE D=" + unallocatedD + " P=" + unallocatedP + " cut=" + allCuts);
        Set<Fact> asserted = new LinkedHashSet<>(input);
        Map<Fact, List<Group>> graph = new LinkedHashMap<>();
        for (var entry : byFact.entrySet()) {
            Rule rule = entry.getValue();
            List<Group> groups = new ArrayList<>();
            for (ICause cause : rule.getCauses()) {
                Set<Fact> required = new LinkedHashSet<>();
                IRule basis = cause.getRule(work);
                List<String> fixedDonors = new ArrayList<>();
                for (IRule donor : donors(cause, work)) {
                    requireMovable(donor, movable, required);
                    if (fixedIds.contains(donor.getId())) fixedDonors.add(donor.getOrigin() + " " + floor((Rule) donor, work));
                }
                requireMovable(basis, movable, required);
                groups.add(new Group(basis.getOrigin(), List.copyOf(required), List.copyOf(fixedDonors)));
            }
            if (!groups.isEmpty()) {
                graph.put(entry.getKey(), List.copyOf(groups));
                asserted.remove(entry.getKey());
            }
        }
        Set<Fact> common = new LinkedHashSet<>(unallocatedD);
        common.retainAll(asserted);
        Set<Fact> candidates = new LinkedHashSet<>(unallocatedD);
        candidates.removeAll(common);
        candidates.addAll(unallocatedP);
        for (Fact fact : candidates) {
            if (!graph.containsKey(fact)) throw new Unsupported("residual production lacks native Cause " + fact);
            out.println("RESIDUAL GROUPS " + fact + " " + graph.get(fact));
        }
        Residue residue = new Residue(freeze(common), freeze(candidates), Map.copyOf(graph), freeze(asserted));
        return new Result(Set.of(), List.copyOf(rows), residue, freeze(blocked), "SEPARATED");
    }

    private static boolean includesWitness(Mind work, Collection<Rule> rules) throws Exception {
        if (CanonicalCVarInstance.hasScopedWitnesses(work)) return true;
        for (Rule rule : rules) {
            if (rule.getTree().size() == 1 && rule.getTree().get(0).size() == 1 && hasWitness(rule, work))
                return true;
        }
        return false;
    }

    private Result separateWitnesses(Mind work, CollisionProofCapture capture, boolean conflict, Set<Long> before,
                                     boolean planNative) throws Exception {
        try {
            var boundary = new PassObservation.Boundary(fixedIds, before);
            if (planNative) {
                var plan = NativeVariantPlan.capture(work, capture, conflict, boundary);
                plan.separation().dump(out, false);
                return new Result(Set.of(), List.of(), Residue.empty(), Set.of(),
                        "SEPARATED native pending matrix", plan.separation(), plan);
            }
            var separation = PassObservation.separate(work, capture, conflict, vocabulary, boundary);
            separation.dump(out, true);
            String status = "SEPARATED native; continuation blocked";
            return new Result(Set.of(), List.of(), Residue.empty(), Set.of(), status, separation, null);
        } catch (Exception failure) {
            String detail = failure instanceof Unsupported ? failure.getMessage()
                    : failure.getClass().getSimpleName() + ": " + failure.getMessage();
            return new Result(Set.of(), List.of(), Residue.empty(), Set.of(),
                    "UNSUPPORTED " + detail + "; continuation blocked");
        }
    }

    private void requireMovable(IRule endpoint, Map<Long, Fact> movable, Set<Fact> required) throws Unsupported {
        Fact fact = movable.get(endpoint.getId());
        if (fact != null) required.add(fact);
        else if (!fixedIds.contains(endpoint.getId()))
            throw new Unsupported("causal endpoint outside visible D/P and fixed layers #" + endpoint.getId());
    }

    private void walk(Rule node, Fact rootFact, Set<Fact> blocked, Map<Long, Fact> movable,
                      Mind work, Set<Fact> included, Set<Fact> cut) throws Exception {
        Fact here = movable.get(node.getId());
        if (here == null) return;
        if (opposite(here, rootFact) || blocked.contains(here)) {
            cut.add(here);
            return;
        }
        if (!included.add(here)) return;
        for (ICause cause : node.getCauses()) {
            List<IRule> donors = donors(cause, work);
            boolean partial = false;
            for (IRule donor : donors) {
                Fact fact = movable.get(donor.getId());
                if (fact != null && (opposite(fact, rootFact) || blocked.contains(fact))) partial = true;
                walk((Rule) donor, rootFact, blocked, movable, work, included, cut);
            }
            out.println("  AREA CAUSE " + here + (partial ? " CUT-DONOR" : " native")
                    + " basis=" + cause.getRule(work).getOrigin()
                    + " donors=" + donors.stream().map(IRule::getId).toList());
        }
    }

    private void dumpCauses(Rule node, Mind work, Set<Long> path, String indent) throws Exception {
        if (!path.add(node.getId())) {
            out.println(indent + "CYCLE #" + node.getId());
            return;
        }
        for (ICause cause : node.getCauses()) {
            List<IRule> donors = donors(cause, work);
            Rule basis = (Rule)cause.getRule(work);
            out.println(indent + "CAUSE " + basis.getOrigin() + " " + floor(basis, work) + " joint=" + donors.size());
            for (IRule donor : donors) {
                Rule r = (Rule)donor;
                out.println(indent + "  DONOR " + r.getOrigin() + " " + floor(r, work));
                dumpCauses(r, work, path, indent + "    ");
            }
        }
        path.remove(node.getId());
    }

    private static List<IRule> donors(ICause cause, Mind work) throws Exception {
        if (!(cause instanceof Cause nativeCause) || nativeCause.getDonor() != null)
            throw new Unsupported("legacy flat Cause");
        List<IRule> donors = cause.getDonors(work);
        IRule basis = cause.getRule(work);
        if (basis == null || basis.isDeleted(work) || donors.isEmpty()
                || donors.stream().anyMatch(d -> d == null || d.isDeleted(work)))
            throw new Unsupported("unresolved Cause endpoint");
        return donors;
    }

    private String floor(Rule rule, Mind work) {
        if (fixedIds.contains(rule.getId())) return rule.getMindId() == root.getId() ? "T1" : "T2";
        return (rule.getMindId() == work.getId() ? "P" : "D") + "@" + rule.getMindId();
    }

    static boolean opposite(Fact a, Fact b) { return a.atom == b.atom && a.sign != b.sign; }
    static boolean contradicts(Collection<Fact> facts) {
        Map<Long, Boolean> signs = new java.util.HashMap<>();
        for (Fact fact : facts) {
            Boolean previous = signs.putIfAbsent(fact.atom, fact.sign);
            if (previous != null && previous != fact.sign) return true;
        }
        return false;
    }
    static <T> Set<T> freeze(Collection<T> set) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(set));
    }
}
