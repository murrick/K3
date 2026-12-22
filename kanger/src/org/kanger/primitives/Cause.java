/*
 * MIT License
 *
 * Copyright (c) 2021 Dmitry G. Quznetsov
 *
 *  Permission is hereby granted, free of charge, to any person obtaining a copy
 *  of this software and associated documentation files (the "Software"), to
 *  deal in the Software without restriction, including without limitation the
 *  rights to use, copy, modify, merge, publish, distribute, sublicense, and/or
 *  sell copies of the Software, and to permit persons to whom the Software is
 *  furnished to do so, subject to the following conditions:
 *
 *  The above copyright notice and this permission notice shall be included in
 *  all copies or substantial portions of the Software.
 *
 *  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 *  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 *  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 *  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 *  FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS
 *  IN THE SOFTWARE.
 *
 */

package org.kanger.primitives;

import org.kanger.Mind;
import org.kanger.QueryDemandTrace;
import org.kanger.QueryTaint;
import org.kanger.QueryTaintCarrier;
import org.kanger.QueryTaintSolve;
import org.kanger.SemanticEffectTelemetry;
import org.kanger.enums.UnitType;
import org.kanger.factory.RuleFactory;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IMind;
import org.kanger.interfaces.IRule;
import org.kanger.storage.ByteBuffer;
import org.kanger.units.Domain;
import org.kanger.units.Rule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

/**
 * Created by Dmitry G. Quznetsov on 27.05.20.
 */
public class Cause implements ICause {

    private Solve donor;
    private List<Long> donorRuleIds = Collections.emptyList();

    private long ruleId = -1;

    public Cause() {
    }

    public Cause(Domain dst, Domain src, Mind mind) throws Exception {
        this.donor = new Solve(src.getPredicate(), src.isAntc(), src.getArguments().convertBase(mind));
        this.ruleId = dst.getRuleId();
        SemanticEffectTelemetry.recordCause(this);
        QueryDemandTrace.recordCause(dst, src, mind);
        QueryTaint.recordUnification(dst, src, mind);
        QueryTaintCarrier.recordCause(dst, src, mind);
        QueryTaintSolve.recordCause(dst, src, mind);
    }

    /** One alternative with a simultaneous group of canonical logical donors. */
    public static Cause joint(long ruleId, Collection<Long> donorIds) {
        Cause cause = new Cause();
        cause.ruleId = ruleId;
        TreeSet<Long> ordered = new TreeSet<>(donorIds);
        if (ruleId < 0 || ordered.isEmpty() || ordered.first() < 0)
            throw new IllegalArgumentException("Invalid causal Rule references");
        cause.donorRuleIds = Collections.unmodifiableList(new ArrayList<>(ordered));
        return cause;
    }

    public List<Long> getDonorRuleIds() {
        return donorRuleIds;
    }

    public ByteBuffer pack() {
        ByteBuffer packet = new ByteBuffer();
        if (donorRuleIds.isEmpty()) return packet.putLong(ruleId).append(donor.pack()).createMarked();
        packet.putLong(-1L).putLong(ruleId).putInt(donorRuleIds.size());
        for (long id : donorRuleIds) packet.putLong(id);
        return packet.createMarked();
    }

    public Cause apply(ByteBuffer packet) throws Exception {
        long id = packet.getLong();
        if (id == -1L) {
            long basis = packet.getLong();
            int count = packet.getInt();
            if (count < 1) throw new IllegalArgumentException("Empty causal donor group");
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < count; i++) ids.add(packet.getLong());
            Cause group = joint(basis, ids);
            if (group.donorRuleIds.size() != count) throw new IllegalArgumentException("Duplicate causal donor");
            ruleId = group.ruleId;
            donorRuleIds = group.donorRuleIds;
            donor = null;
        } else {
            packet.mark();
            try {
                setPersistentState(id, new Solve().apply(packet));
            } finally {
                packet.release();
            }
        }
        return this;
    }

    @Override public int hashCode() {
        return Objects.hash(ruleId, donor, donorRuleIds);
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof Cause)) return false;
        Cause cause = (Cause) other;
        return ruleId == cause.ruleId && donorRuleIds.equals(cause.donorRuleIds)
                && (donor == null ? cause.donor == null : cause.donor != null
                    && donor.isAntc() == cause.donor.isAntc() && donor.equals(cause.donor));
    }

    public UnitType getUnitType() {
        return UnitType.CAUSE;
    }

    /** Legacy normalized donor projection, present only for legacy edges. */
    public Solve getDonor() {
        return donor;
    }

    @Override
    public IRule getDonor(IMind mind) throws Exception {
        List<IRule> group = getDonors(mind);
        return group.size() == 1 ? group.get(0) : null;
    }

    @Override
    public List<IRule> getDonors(IMind mind) throws Exception {
        RuleFactory rules = (RuleFactory) mind.getRules();
        if (donor != null) return Collections.<IRule>singletonList(rules.find(donor));
        List<IRule> group = new ArrayList<>();
        for (long id : donorRuleIds) group.add(rules.get(id));
        return group;
    }

    @Override
    public IRule getRule(IMind mind) throws Exception {
        return ((RuleFactory) mind.getRules()).get(ruleId);
    }

    public void setRule(Rule rule) {
        this.ruleId = rule.getId();
    }

    /** Restores one edge from a legacy packet without inferring application boundaries. */
    public void setPersistentState(long ruleId, Solve donor) {
        this.ruleId = ruleId;
        this.donor = Objects.requireNonNull(donor, "donor");
        this.donorRuleIds = Collections.emptyList();
    }

    public long getRuleId() {
        return ruleId;
    }
}
