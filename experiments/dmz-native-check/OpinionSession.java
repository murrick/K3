package org.kanger;

import static org.kanger.NativeOpinionPass.freeze;
import static org.kanger.NativeOpinionPass.opposite;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.kanger.NativeOpinionPass.Fact;
import org.kanger.NativeOpinionPass.Result;
import org.kanger.NativeOpinionPass.Space;
import org.kanger.NativeOpinionPass.Unsupported;

/** Session history contains only logical input sets and detached diagnostics. */
final class OpinionSession {
    private record Opinion(int id, Set<Fact> facts) {}
    private record Interaction(Space space, Set<Fact> facts) {}
    private record Plan(Opinion origin, Interaction source, Result result, int generation) {}
    private record NativeProgress(Space space, NativeResidue.Cursor cursor) {}
    private record Edge(int parent, int child, String operation, Interaction interaction) {}
    private static final class Limit extends Exception {
        Limit(String reason) { super(reason); }
    }

    private static final class TraversalLimit extends Exception {}

    private final NativeOpinionPass.Vocabulary vocabulary = new NativeOpinionPass.Vocabulary();
    private final Map<Set<Fact>, Opinion> known = new LinkedHashMap<>();
    private final Map<Integer, Opinion> active = new LinkedHashMap<>();
    private final Map<Integer, Integer> depths = new LinkedHashMap<>();
    private final Set<Plan> plans = new LinkedHashSet<>();
    private final Map<Plan, Set<Space>> unsupportedPlans = new LinkedHashMap<>();
    private final Map<Plan, NativeProgress> nativeProgress = new LinkedHashMap<>();
    private List<Plan> suspendedMatrices;
    private final Map<Interaction, Result> checked = new LinkedHashMap<>();
    private final Set<Edge> edges = new LinkedHashSet<>();
    private final PrintStream out;
    private int maxChecks = 200;
    private int maxDepth = 16;
    private int maxOpinions = 256;
    private int checks;
    private long traversalBudget = 100_000;
    private long traversalVisits;

    long traversalBudget() { return traversalBudget; }

    void traversalBudget(long visits) {
        if (visits < 0) throw new IllegalArgumentException("traversal budget must be nonnegative");
        traversalBudget = visits;
    }

    private void enterTraversalState() throws TraversalLimit {
        if (traversalBudget == 0) return;
        if (traversalVisits == traversalBudget) throw new TraversalLimit();
        traversalVisits++;
    }

    OpinionSession(PrintStream out) { this.out = out; }

    void limits(int checked, int depth, int opinions) {
        if (checked < 1 || depth < 1 || opinions < 1)
            throw new IllegalArgumentException("limits must be positive");
        maxChecks = checked;
        maxDepth = depth;
        maxOpinions = opinions;
    }

    boolean empty() { return known.isEmpty(); }

    void releaseWitnessCatalog() throws Exception {
        vocabulary.clearWitnesses();
    }

    void resetOpinions() throws Exception {
        releaseWitnessCatalog();
        known.clear();
        active.clear();
        depths.clear();
        plans.clear();
        nativeProgress.clear();
        suspendedMatrices = null;
        unsupportedPlans.clear();
        checked.clear();
        edges.clear();
        checks = 0;
    }

    void seed(Space space, String assertions) throws Exception {
        try (NativeOpinionPass nativePass = new NativeOpinionPass(space, vocabulary, out)) {
            nativePass.child(nativePass.base, input -> {
                Opinion opinion = opinion(nativePass.parseOpinion(input, assertions));
                activate(opinion, key(space, opinion), 0);
                edge(null, opinion, "seed", key(space, opinion));
            });
        } catch (Unsupported failure) {
            out.println("UNSUPPORTED " + failure.getMessage());
        } catch (Limit limit) {
            out.println("LIMIT " + limit.getMessage());
        }
    }

    void show(Space space) {
        out.println("policy=causal checks=" + checks + " plans=" + plans.size());
        for (Opinion opinion : active.values()) {
            Result last = checked.get(key(space, opinion));
            out.println("OPINION #" + opinion.id + " " + opinion.facts
                    + (last == null ? " PENDING" : " " + last.status()));
        }
        for (Plan plan : plans) {
            if (plan.result.nativePlan() != null) {
                out.println("PENDING NATIVE MATRIX #" + plan.origin.id + " "
                        + plan.result.nativePlan().separation().rows().size() + " pairs");
            } else {
                out.println("PENDING MATRIX #" + plan.origin.id
                        + " " + plan.result.rows().size() + " pairs common=" + plan.result.residue().common()
                        + " conditional=" + plan.result.residue().candidates());
            }
        }
    }

    void history() {
        for (Opinion opinion : known.values()) out.println("STATE #" + opinion.id + " " + opinion.facts);
        for (Edge edge : edges) {
            out.println("GENESIS #" + edge.parent + " -> #" + edge.child + " " + edge.operation
                    + " An=" + compact(edge.interaction.space.an())
                    + " X=" + compact(edge.interaction.space.x()));
        }
    }

    private static String compact(String text) { return text.strip().replaceAll("\\R", " "); }

    void step(Space space, boolean untilRest) throws Exception {
        traversalVisits = 0;
        do {
            try {
                wave(space);
            } catch (TraversalLimit limit) {
                out.println("LIMIT traversal budget visits=" + traversalVisits + " checks=" + checks
                        + " opinions=" + known.size());
                out.println("PENDING");
                return;
            } catch (Limit limit) {
                out.println("LIMIT " + limit.getMessage() + " checks=" + checks + " opinions=" + known.size());
                return;
            }
        } while (untilRest && pending(space));
        if (pending(space)) out.println("PENDING");
        else if (!plans.isEmpty()) out.println("QUIESCENT unsupported pending matrices");
        else if (active.isEmpty()) out.println("QUIESCENT no active opinions");
        else if (active.values().stream().allMatch(opinion -> stationary(space, opinion)))
            out.println("SATURATED for current interaction");
        else out.println("QUIESCENT repeated or unsupported opinions");
    }

    private boolean stationary(Space space, Opinion opinion) {
        Result last = checked.get(key(space, opinion));
        return last != null && last.status().equals("ACCEPT") && last.next().equals(opinion.facts);
    }

    private boolean pending(Space space) {
        return plans.stream().anyMatch(plan -> canCompose(plan, space))
                || active.values().stream().anyMatch(opinion -> !checked.containsKey(key(space, opinion)));
    }

    private boolean canCompose(Plan plan, Space space) {
        return !unsupportedPlans.getOrDefault(plan, Set.of()).contains(selectedSpace(plan, space));
    }

    private Space selectedSpace(Plan plan, Space space) {
        NativeProgress progress = nativeProgress.get(plan);
        if (progress != null) return progress.space();
        boolean fixedBoundary = plan.result.nativePlan() != null && plan.result.nativePlan().fixedBoundary();
        return fixedBoundary || !plan.result.blocked().isEmpty() ? plan.source.space : space;
    }

    private void wave(Space space) throws Exception {
        List<Opinion> previous = suspendedMatrices == null ? List.copyOf(active.values()) : List.of();
        List<Plan> matrices = suspendedMatrices == null ? List.copyOf(plans) : suspendedMatrices;
        suspendedMatrices = null;
        for (Opinion opinion : previous) {
            Interaction interaction = key(space, opinion);
            if (checked.containsKey(interaction)) continue;
            try (NativeOpinionPass pass = new NativeOpinionPass(space, vocabulary, out)) {
                pass.child(pass.base, input -> {
                    pass.add(input, opinion.facts);
                    qualify(pass, input, opinion, interaction, depths.getOrDefault(opinion.id, 0));
                });
            } catch (Unsupported failure) {
                unsupported(opinion, interaction, failure);
            }
        }
        for (int index = 0; index < matrices.size(); index++) {
            Plan plan = matrices.get(index);
            // Fixed-boundary collisions must be challenged at their original boundary.
            // A pure internal matrix may be explored with the next manually selected An.
            if (!canCompose(plan, space)) continue;
            Space selected = selectedSpace(plan, space);
            var nativePlan = plan.result.nativePlan();
            int rows = nativePlan == null ? plan.result.rows().size() : nativePlan.separation().rows().size();
            if (plan.generation + rows > maxDepth) {
                if (nativeProgress.containsKey(plan))
                    suspendedMatrices = List.copyOf(matrices.subList(index, matrices.size()));
                throw new Limit("matrix depth " + (plan.generation + rows));
            }
            try (NativeOpinionPass pass = new NativeOpinionPass(selected, vocabulary, out)) {
                if (nativePlan != null) {
                    composeNative(pass, plan, selected, nativePlan);
                } else {
                    Set<Fact> residue = plan.result.residue().common();
                    if (incompatible(residue, pass.fixed, plan.result.blocked()))
                        edge(plan.origin, null, "PRUNE incompatible residue", plan.source);
                    else compose(pass, pass.base, plan, selected, 0, residue, List.of());
                }
            } catch (Limit | TraversalLimit limit) {
                if (nativeProgress.containsKey(plan))
                    suspendedMatrices = List.copyOf(matrices.subList(index, matrices.size()));
                throw limit;
            } catch (Unsupported failure) {
                nativeProgress.remove(plan);
                unsupportedPlans.computeIfAbsent(plan, ignored -> new LinkedHashSet<>()).add(selected);
                edge(plan.origin, null, "UNSUPPORTED matrix " + failure.getMessage(),
                        new Interaction(selected, plan.origin.facts));
                continue;
            }
            plans.remove(plan);
            nativeProgress.remove(plan);
            unsupportedPlans.remove(plan);
        }
    }

    private void composeNative(NativeOpinionPass pass, Plan plan, Space space, NativeVariantPlan nativePlan)
            throws Exception {
        var progress = nativeProgress.computeIfAbsent(plan,
                unused -> new NativeProgress(space, nativePlan.separation().residue().cursor()));
        int rejected = progress.cursor().resume(this::enterTraversalState, variant -> {
            NativeResidue.dumpVariant(out, variant);
            List<String> roots = variant.roots().stream().map(NativeSeparation::address).sorted().toList();
            Set<Fact> facts;
            try {
                facts = nativePlan.project(variant, vocabulary);
            } catch (Unsupported failure) {
                edge(plan.origin, null, "UNSUPPORTED native variant " + roots + " " + failure.getMessage(), plan.source);
                return;
            }
            Interaction interaction = new Interaction(space, facts);
            if (!checked.containsKey(interaction) && checks >= maxChecks) throw new Limit("CHECK count " + maxChecks);
            Opinion child = opinion(facts);
            out.println("NATIVE COMBINATION " + roots + " -> #" + child.id + " " + child.facts);
            edge(plan.origin, child, "compose native " + roots, interaction);
            if (checked.containsKey(interaction)) {
                check(pass, pass.base, child, interaction, plan.generation);
            } else {
                try {
                    pass.child(pass.base, input -> {
                        pass.add(input, child.facts);
                        qualify(pass, input, child, interaction, plan.generation);
                    });
                } catch (Unsupported failure) {
                    edge(plan.origin, null, "UNSUPPORTED native variant " + roots + " " + failure.getMessage(), interaction);
                }
            }
        });
        if (rejected != 0) out.println("NATIVE RESIDUE REJECT selections=" + rejected);
    }

    private void compose(NativeOpinionPass pass, Mind prefix, Plan plan, Space space, int row,
                         Set<Fact> selected, List<Fact> roots) throws Exception {
        if (row == plan.result.rows().size()) {
            Set<Fact> residue;
            try {
                residue = plan.result.residue().distribute(selected, out);
            } catch (Unsupported failure) {
                edge(plan.origin, null, "UNSUPPORTED residue " + failure.getMessage(), plan.source);
                return;
            }
            Set<Fact> finished = new LinkedHashSet<>(selected);
            finished.addAll(residue);
            if (incompatible(finished, pass.fixed, plan.result.blocked())) {
                edge(plan.origin, null, "PRUNE incompatible distributed residue", plan.source);
                return;
            }
            Opinion opinion = opinion(finished);
            Interaction interaction = new Interaction(space, opinion.facts);
            out.println("COMBINATION " + roots + " -> #" + opinion.id + " " + finished);
            edge(plan.origin, opinion, "compose " + roots, interaction);
            pass.add(prefix, residue);
            qualify(pass, prefix, opinion, interaction, plan.generation);
            return;
        }
        NativeOpinionPass.Row entry = plan.result.rows().get(row);
        for (var area : List.of(entry.first(), entry.second())) {
            Set<Fact> next = new LinkedHashSet<>(selected);
            next.addAll(area.members());
            if (area.members().isEmpty() || incompatible(next, pass.fixed, plan.result.blocked())) {
                out.println("PRUNE row=" + row + " root=" + area.root() + " incompatible with prefix or fixed boundary");
                edge(plan.origin, null, "PRUNE " + roots + " + " + area.root(), plan.source);
                continue;
            }
            Set<Fact> added = new LinkedHashSet<>(next);
            if (row != 0) added.removeAll(selected);
            List<Fact> choices = new ArrayList<>(roots);
            choices.add(area.root());
            try {
                pass.child(prefix, child -> {
                    pass.add(child, added);
                    compose(pass, child, plan, space, row + 1, freeze(next), choices);
                });
            } catch (Unsupported failure) {
                edge(plan.origin, null, "UNSUPPORTED prefix " + choices + " " + failure.getMessage(),
                        new Interaction(space, freeze(next)));
            }
        }
    }

    private static boolean incompatible(Set<Fact> selected, Set<Fact> fixed, Set<Fact> blocked) {
        if (NativeOpinionPass.contradicts(selected)) return true;
        for (Fact fact : selected) {
            if (blocked.contains(fact)) return true;
            for (Fact external : fixed) if (opposite(fact, external)) return true;
        }
        return false;
    }

    private void qualify(NativeOpinionPass pass, Mind input, Opinion opinion,
                         Interaction interaction, int generation) throws Exception {
        pass.child(input, work -> check(pass, work, opinion, interaction, generation));
    }

    private void check(NativeOpinionPass pass, Mind work, Opinion opinion,
                       Interaction interaction, int generation) throws Exception {
        Result old = checked.get(interaction);
        if (old != null) {
            edge(opinion, opinion, "REPEAT exact CHECK " + old.status(), interaction);
            if (old.status().equals("ACCEPT") && old.next().equals(opinion.facts))
                activate(opinion, interaction, generation);
            return;
        }
        if (generation > maxDepth) throw new Limit("separation depth " + generation);
        if (checks >= maxChecks) throw new Limit("CHECK count " + maxChecks);
        try {
            checks++;
            Result result = pass.check(work, opinion.facts, true);
            Opinion child = result.status().equals("ACCEPT") ? opinion(result.next()) : null;
            checked.put(interaction, result);
            active.remove(opinion.id);
            depths.remove(opinion.id);
            if (child != null) {
                edge(opinion, child, child == opinion ? "unchanged" : "accumulate", interaction);
                out.println("DMZtmp #" + child.id + " " + child.facts);
                activate(child, interaction, generation + (child == opinion ? 0 : 1));
            } else if (result.nativePlan() != null || !result.rows().isEmpty()) {
                plans.add(new Plan(opinion, interaction, result, generation + 1));
                edge(opinion, null, result.nativePlan() == null ? "SEPARATED pending matrix"
                        : "SEPARATED native pending matrix", interaction);
            } else {
                edge(opinion, null, result.status(), interaction);
            }
        } catch (Unsupported failure) {
            unsupported(opinion, interaction, failure);
        }
    }

    private void unsupported(Opinion opinion, Interaction interaction, Unsupported failure) {
        String reason = "UNSUPPORTED " + failure.getMessage();
        checked.put(interaction, new Result(Set.of(), List.of(), NativeOpinionPass.Residue.empty(), Set.of(), reason));
        active.put(opinion.id, opinion);
        edge(opinion, null, reason, interaction);
    }

    private void activate(Opinion opinion, Interaction interaction, int depth) {
        depths.merge(opinion.id, depth, Math::min);
        if (active.putIfAbsent(opinion.id, opinion) != null)
            edge(opinion, opinion, "DEDUP active", interaction);
    }

    void ask(Space space, String query) throws Exception {
        if (!query.startsWith("?")) throw new IllegalArgumentException("expected ?query;");
        for (Opinion opinion : active.values()) {
            try (NativeOpinionPass pass = new NativeOpinionPass(space, vocabulary, out)) {
                pass.child(pass.base, input -> {
                    pass.add(input, opinion.facts);
                    pass.child(input, work -> {
                        Boolean result = work.query(query, null, false);
                        out.println("ANSWER #" + opinion.id + " " + (result == null ? "UNKNOWN" : result)
                                + " Solutions=" + work.getSolutions().size()
                                + " Values=" + work.getValues().size() + " Hypotheses=" + work.getHypothesis().size());
                    });
                });
            } catch (Unsupported failure) {
                out.println("ANSWER #" + opinion.id + " UNSUPPORTED " + failure.getMessage());
            }
        }
    }

    private Opinion opinion(Set<Fact> facts) throws Limit {
        Opinion knownOpinion = known.get(facts);
        if (knownOpinion != null) return knownOpinion;
        if (known.size() >= maxOpinions) throw new Limit("opinion count " + maxOpinions);
        Opinion fresh = new Opinion(known.size() + 1, freeze(facts));
        known.put(fresh.facts, fresh);
        return fresh;
    }

    private Interaction key(Space space, Opinion opinion) { return new Interaction(space, opinion.facts); }

    private void edge(Opinion parent, Opinion child, String operation, Interaction interaction) {
        Edge edge = new Edge(parent == null ? 0 : parent.id, child == null ? 0 : child.id, operation, interaction);
        if (edges.add(edge)) out.println(operation + " #" + edge.parent + " -> #" + edge.child);
    }
}
