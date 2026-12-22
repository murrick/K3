package org.kanger.storage.dumb2.adapter;

import org.kanger.primitives.Cause;
import org.kanger.primitives.Solve;
import org.kanger.storage.dumb2.descriptor.Descriptor;
import org.kanger.storage.dumb2.descriptor.StructuralValue;

import java.io.IOException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

/** Neutral embedded structural projection for one Rule cause. */
final class CauseStructuralAdapter {

    static final String LAYOUT_NAME = "Cause-v1";

    static final Descriptor DESCRIPTOR = Descriptor.struct(LAYOUT_NAME, Arrays.asList(
            Descriptor.field("rule", Descriptor.ref("rules")),
            Descriptor.field("donor", SolveStructuralAdapter.DESCRIPTOR)));

    static final Descriptor GROUP_DESCRIPTOR = Descriptor.struct("Cause-v2", Arrays.asList(
            Descriptor.field("rule", Descriptor.ref("rules")),
            Descriptor.field("donors", Descriptor.list(Descriptor.ref("rules"))),
            Descriptor.field("legacy", Descriptor.list(SolveStructuralAdapter.DESCRIPTOR))));

    static StructuralValue projectGroup(Cause cause) throws IOException {
        Map<String, StructuralValue> fields = new LinkedHashMap<>();
        fields.put("rule", StructuralValue.ref("rules", cause.getRuleId()));
        List<StructuralValue> refs = new ArrayList<>();
        for (long id : cause.getDonorRuleIds()) refs.add(StructuralValue.ref("rules", id));
        fields.put("donors", StructuralValue.list(refs));
        fields.put("legacy", StructuralValue.list(cause.getDonor() == null
                ? Collections.emptyList() : Collections.singletonList(SolveStructuralAdapter.project(cause.getDonor()))));
        return StructuralValue.struct(fields);
    }

    static Cause materializeGroup(StructuralValue value) throws IOException {
        Map<String, StructuralValue> fields = value.asStruct();
        StructuralValue basis = require(fields, "rule", StructuralValue.Kind.REF);
        if (!"rules".equals(basis.getReferenceSchema())) throw new IOException("Invalid cause basis reference");
        List<StructuralValue> refs = require(fields, "donors", StructuralValue.Kind.LIST).asList();
        List<StructuralValue> legacy = require(fields, "legacy", StructuralValue.Kind.LIST).asList();
        if (refs.isEmpty()) {
            if (legacy.size() != 1) throw new IOException("Expected one legacy cause edge");
            Cause cause = new Cause();
            cause.setPersistentState(basis.getReferenceId(), SolveStructuralAdapter.materialize(legacy.get(0)));
            return cause;
        }
        if (!legacy.isEmpty()) throw new IOException("Mixed cause representations");
        List<Long> ids = new ArrayList<>();
        for (StructuralValue ref : refs) {
            if (ref.getKind() != StructuralValue.Kind.REF || !"rules".equals(ref.getReferenceSchema())
                    || ref.getReferenceId() < 0) throw new IOException("Invalid cause donor reference");
            ids.add(ref.getReferenceId());
        }
        Cause cause = Cause.joint(basis.getReferenceId(), ids);
        if (cause.getDonorRuleIds().size() != ids.size()) throw new IOException("Duplicate cause donor reference");
        return cause;
    }

    private CauseStructuralAdapter() {}

    static StructuralValue project(Cause value) throws IOException {
        if (value == null) throw new NullPointerException("value");
        Solve donor = value.getDonor();
        if (donor == null) throw new IOException("CAUSE donor must not be null");

        Map<String, StructuralValue> fields =
                new LinkedHashMap<String, StructuralValue>();
        fields.put("rule", StructuralValue.ref("rules", value.getRuleId()));
        fields.put("donor", SolveStructuralAdapter.project(donor));
        return StructuralValue.struct(fields);
    }

    static Cause materialize(StructuralValue value) throws IOException {
        if (value == null || value.getKind() != StructuralValue.Kind.STRUCT)
            throw new IOException("CAUSE structural value must be STRUCT");
        Map<String, StructuralValue> fields = value.asStruct();

        StructuralValue rule = require(fields, "rule", StructuralValue.Kind.REF);
        if (!"rules".equals(rule.getReferenceSchema()))
            throw new IOException("Invalid CAUSE rule reference namespace "
                    + rule.getReferenceSchema());

        StructuralValue donor =
                require(fields, "donor", StructuralValue.Kind.STRUCT);
        Cause result = new Cause();
        result.setPersistentState(
                rule.getReferenceId(), SolveStructuralAdapter.materialize(donor));
        return result;
    }

    private static StructuralValue require(Map<String, StructuralValue> fields,
                                           String name,
                                           StructuralValue.Kind kind)
            throws IOException {
        StructuralValue value = fields.get(name);
        if (value == null || value.getKind() != kind)
            throw new IOException("Invalid or missing CAUSE field " + name);
        return value;
    }
}
