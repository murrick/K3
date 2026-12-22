/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger;

import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.units.Rule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Experimental, opt-in capture for DMZ conflict attribution qualification.
 * Detached graphs preserve each existing ICause pair as a separate edge.
 * An edge is not a complete proof certificate: Core's cause representation
 * may contain partial, unresolved or cyclic supports. No attribution or
 * admissibility decision is made here.
 */
final class CollisionProofCapture implements AutoCloseable {
    private static final ThreadLocal<CollisionProofCapture> ACTIVE =
            new ThreadLocal<CollisionProofCapture>();

    static final class Edge {
        final int rule;
        final int donor;
        final List<Integer> donors;
        Edge(int rule, List<Integer> donors) {
            this.rule = rule;
            this.donors = Collections.unmodifiableList(new ArrayList<>(donors));
            this.donor = donors.size() == 1 ? donors.get(0) : -1;
        }
    }

    static final class Node {
        final String origin;
        final String domain;
        final boolean generated;
        final long nativeRule;
        final TerminalSupportCapture.Ground ground;
        final List<DmzReplayProvenance.SourceObservation> sources;
        final List<Edge> causes;

        Node(String origin, String domain, boolean generated, List<Edge> causes, long nativeRule,
                TerminalSupportCapture.Ground ground, List<DmzReplayProvenance.SourceObservation> sources) {
            this.origin = origin;
            this.domain = domain;
            this.generated = generated;
            this.nativeRule = nativeRule; this.ground = ground; this.sources = sources;
            this.causes = Collections.unmodifiableList(new ArrayList<Edge>(causes));
        }
    }

    static final class Graph {
        final int root;
        final List<Node> nodes;
        Graph(int root, List<Node> nodes) {
            this.root = root;
            this.nodes = Collections.unmodifiableList(new ArrayList<Node>(nodes));
        }
    }

    static final class Conflict {
        final Graph left;
        final Graph right;
        final TerminalSupportCapture.CollisionObservations observations;
        Conflict(Graph left, Graph right, TerminalSupportCapture.CollisionObservations observations) {
            this.left = left; this.right = right; this.observations = observations;
        }
    }

    private final CollisionProofCapture previous;
    private final Thread owner;
    private final List<Conflict> conflicts = new ArrayList<Conflict>();
    private boolean closed;

    private CollisionProofCapture() {
        previous = ACTIVE.get();
        owner = Thread.currentThread();
        ACTIVE.set(this);
    }

    static CollisionProofCapture begin() { return new CollisionProofCapture(); }

    static void record(Mind mind, Rule left, Rule right) throws Exception {
        CollisionProofCapture capture = ACTIVE.get();
        if (capture == null) return;
        capture.conflicts.add(new Conflict(build(mind, left), build(mind, right),
                TerminalSupportCapture.collisionObservations(mind)));
    }

    private final List<ContextQualification.CollisionWitness> branchClosures = new ArrayList<>();

    static void recordBranchClosure(ContextQualification.CollisionWitness witness) {
        CollisionProofCapture capture = ACTIVE.get();
        if (capture != null) capture.branchClosures.add(witness);
    }

    List<ContextQualification.CollisionWitness> branchClosureSnapshot() {
        return Collections.unmodifiableList(new ArrayList<>(branchClosures));
    }

    List<Conflict> snapshot() {
        if (!branchClosures.isEmpty())
            throw new IllegalStateException("Branch closure requires grouped supports; pair capture unsupported");
        return Collections.unmodifiableList(new ArrayList<Conflict>(conflicts));
    }

    static Graph build(Mind mind, IRule root) throws Exception {
        Builder builder = new Builder(mind);
        return new Graph(builder.visit(root), builder.nodes);
    }

    private static final class Builder {
        final Mind mind;
        final Map<Long, Integer> indexes = new HashMap<Long, Integer>();
        final List<Node> nodes = new ArrayList<Node>();
        Builder(Mind mind) { this.mind = mind; }

        int visit(IRule rule) throws Exception {
            if (rule == null) return -1; // explicitly unresolved, never silently factual
            Integer existing = indexes.get(rule.getId());
            if (existing != null) return existing;
            int index = nodes.size();
            indexes.put(rule.getId(), index);
            nodes.add(null); // reserve before visiting causes: cycles stay finite
            List<Edge> edges = new ArrayList<Edge>();
            for (ICause cause : rule.getCauses()) {
                int basis = visit(cause.getRule(mind));
                List<Integer> group = new ArrayList<>();
                for (IRule donor : cause.getDonors(mind)) group.add(visit(donor));
                edges.add(new Edge(basis, group));
            }
            String origin = rule.getOrigin();
            TerminalSupportCapture.Ground ground = null;
            Rule nativeRule = (Rule) rule;
            if (!rule.isQuery() && nativeRule.getTree().size() == 1 && nativeRule.getTree().get(0).size() == 1) {
                org.kanger.units.Domain domain = nativeRule.getDomain();
                ground = TerminalSupportCapture.Ground.capture(new org.kanger.primitives.Solve(domain.getPredicate(),
                        domain.isAntc(), domain.getArguments().convertBase(mind)), mind);
            }
            nodes.set(index, new Node(origin == null ? "" : origin,
                    nativeRule.getDomain().toString(mind), rule.isGenerated(), edges, rule.getId(), ground,
                    DmzReplayProvenance.observedSources(mind, rule.getId())));
            return index;
        }
    }

    @Override public void close() {
        if (closed) return;
        if (owner != Thread.currentThread() || ACTIVE.get() != this) {
            throw new IllegalStateException("Collision capture must close on owner thread in stack order");
        }
        closed = true;
        if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
    }
}
