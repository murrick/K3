/*
 * MIT License
 *
 * Copyright (c) 2026 Dmitry G. Quznetsov
 */
package org.kanger;

import org.kanger.enums.DataType;
import org.kanger.interfaces.ITerm;
import org.kanger.units.Term;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Detached semantic value of one ordinary KANGER Term.
 *
 * <p>Operational ID, Mind ownership, deletion state and C-variable descriptors
 * are intentionally excluded. The snapshot preserves the exact logical type,
 * semantic hash and recursively detached payload required by cross-Context
 * query transport and canonicalization.</p>
 */
public final class SemanticTermSnapshot {

    private final DataType type;
    private final int hash;
    private final Object scalar;
    private final List<SemanticTermSnapshot> members;

    private SemanticTermSnapshot(DataType type,
                                 int hash,
                                 Object scalar,
                                 List<SemanticTermSnapshot> members) {
        this.type = type;
        this.hash = hash;
        this.scalar = scalar;
        this.members = members == null
                ? Collections.<SemanticTermSnapshot>emptyList()
                : Collections.unmodifiableList(
                        new ArrayList<SemanticTermSnapshot>(members));
    }

    /** Whether a value, including its nested members, can cross Context boundaries. */
    public static boolean isOrdinaryValue(ITerm value) throws Exception {
        if (!(value instanceof Term) || value.isCVariable()) return false;
        Term term = (Term) value;
        switch (term.getType()) {
            case SET:
                for (ITerm member : term.semanticMembers())
                    if (!isOrdinaryValue(member)) return false;
                return true;
            case INTERVAL:
                for (ITerm member : castMembers(term.getValue()))
                    if (!isOrdinaryValue(member)) return false;
                return true;
            case TERM:
                return term.getValue() instanceof ITerm && isOrdinaryValue((ITerm) term.getValue());
            default:
                return true;
        }
    }

    public static SemanticTermSnapshot capture(ITerm value)
            throws Exception {
        return capture(value, null);
    }

    static SemanticTermSnapshot capture(ITerm value, Runnable work) throws Exception {
        if (work != null) work.run();
        if (!(value instanceof Term)) {
            throw new IllegalArgumentException(
                    "Semantic snapshot requires a Term");
        }
        Term term = (Term) value;
        if (term.isCVariable()) {
            throw new IllegalArgumentException(
                    "C-variable descriptor is not an ordinary semantic value");
        }

        Object raw = term.getValue();
        switch (term.getType()) {
            case BLOB:
                byte[] blob = (byte[]) raw;
                return new SemanticTermSnapshot(
                        term.getType(),
                        term.getHash(work),
                        blob == null
                                ? null
                                : Arrays.copyOf(blob, blob.length),
                        null);
            case DATE:
                return new SemanticTermSnapshot(
                        term.getType(),
                        term.getHash(work),
                        raw == null
                                ? null
                                : Long.valueOf(((Date) raw).getTime()),
                        null);
            case SET:
                return structured(
                        term,
                        term.semanticMembers(work), work);
            case INTERVAL:
                return structured(
                        term,
                        castMembers(raw), work);
            case TERM:
                if (!(raw instanceof ITerm)) {
                    throw new IllegalStateException(
                            "Nested TERM value is not materialized");
                }
                return new SemanticTermSnapshot(
                        term.getType(),
                        term.getHash(work),
                        null,
                        Collections.singletonList(
                                capture((ITerm) raw, work)));
            default:
                return new SemanticTermSnapshot(
                        term.getType(),
                        term.getHash(work),
                        raw,
                        null);
        }
    }

    private static SemanticTermSnapshot structured(
            Term term, Collection<ITerm> values, Runnable work) throws Exception {
        List<SemanticTermSnapshot> members =
                new ArrayList<SemanticTermSnapshot>();
        for (ITerm value : values) {
            members.add(capture(value, work));
        }
        return new SemanticTermSnapshot(
                term.getType(),
                term.getHash(work),
                null,
                members);
    }

    @SuppressWarnings("unchecked")
    private static Collection<ITerm> castMembers(Object raw) {
        if (!(raw instanceof Collection)) {
            throw new IllegalStateException(
                    "Structured Term payload is not materialized");
        }
        return (Collection<ITerm>) raw;
    }

    public DataType getType() {
        return type;
    }

    public int getHash() {
        return hash;
    }

    /** Walk set members without materializing or copying an uncharged input tree. */
    void appendFlatSetMembers(List<ITerm> result, Runnable work) {
        visitFlatSetMembers(node -> {
            node.chargePayload(work);
            result.add(node.materialize());
        }, work);
    }

    void visitFlatSetMembers(java.util.function.Consumer<SemanticTermSnapshot> visitor, Runnable work) {
        Deque<Iterator<SemanticTermSnapshot>> pending = new ArrayDeque<>();
        pending.push(Collections.singletonList(this).iterator());
        while (!pending.isEmpty()) {
            Iterator<SemanticTermSnapshot> current = pending.peek();
            if (!current.hasNext()) {
                pending.pop();
                continue;
            }
            work.run();
            SemanticTermSnapshot node = current.next();
            if (node.type == DataType.INTERVAL)
                throw new IllegalArgumentException("Set interval members require native range expansion");
            if (node.type == DataType.SET) {
                pending.push(node.members.iterator());
            } else {
                visitor.accept(node);
            }
        }
    }

    private void chargePayload(Runnable work) {
        Deque<Iterator<SemanticTermSnapshot>> pending = new ArrayDeque<>();
        pending.push(Collections.singletonList(this).iterator());
        while (!pending.isEmpty()) {
            Iterator<SemanticTermSnapshot> children = pending.peek();
            if (!children.hasNext()) {
                pending.pop();
                continue;
            }
            work.run();
            SemanticTermSnapshot node = children.next();
            if (node.scalar instanceof byte[]) {
                for (byte ignored : (byte[]) node.scalar) work.run();
            }
            if (!node.members.isEmpty()) pending.push(node.members.iterator());
        }
    }

    /** Exact containment, including nested ordinary values. */
    public boolean containsSemanticValue(SemanticTermSnapshot other) {
        if (semanticallyEquals(other)) return true;
        for (SemanticTermSnapshot member : members)
            if (member.containsSemanticValue(other)) return true;
        return false;
    }

    /**
     * Exact semantic equality. Hash is only a prefilter; Term.equalsTo remains
     * the authority so frontier deduplication cannot turn a hash collision into
     * a missing query.
     */
    public boolean semanticallyEquals(
            SemanticTermSnapshot other) {
        if (other == null
                || type != other.type
                || hash != other.hash) {
            return false;
        }
        return materialize().equalsTo(
                other.materialize());
    }

    boolean semanticallyEquals(SemanticTermSnapshot other, Runnable work) {
        work.run();
        if (other == null || type != other.type || hash != other.hash) return false;
        chargePayload(work);
        other.chargePayload(work);
        return materialize().equalsTo(other.materialize(), work);
    }

    /**
     * Recreates a detached Term with no operational ID or Mind ownership.
     */
    public Term materialize() {
        Object value;
        switch (type) {
            case BLOB:
                byte[] blob = (byte[]) scalar;
                value = blob == null
                        ? null
                        : Arrays.copyOf(blob, blob.length);
                break;
            case DATE:
                value = scalar == null
                        ? null
                        : new Date(((Long) scalar).longValue());
                break;
            case SET:
            case INTERVAL:
                List<ITerm> projected =
                        new ArrayList<ITerm>();
                for (SemanticTermSnapshot member : members) {
                    projected.add(member.materialize());
                }
                value = projected;
                break;
            case TERM:
                value = members.isEmpty()
                        ? null
                        : members.get(0).materialize();
                break;
            default:
                value = scalar;
                break;
        }

        Term term = new Term();
        term.setPersistentState(
                type,
                value,
                hash,
                0,
                -1L,
                -1L,
                false);
        return term;
    }
}
