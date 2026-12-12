package org.kanger.storage.dumb2.adapter;

import org.kanger.Mind;
import org.kanger.enums.DataType;
import org.kanger.enums.UnitType;
import org.kanger.interfaces.ITerm;
import org.kanger.storage.dumb2.descriptor.Descriptor;
import org.kanger.storage.dumb2.descriptor.StructuralValue;
import org.kanger.units.Term;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Explicit recursive structural projection for one persistent KANGER Term. */
public final class TermAdapter implements KangerUnitAdapter<Term> {

    public static final String TYPE_NAME = "TERM";
    public static final String LAYOUT_NAME = "Term-v2";
    public static final String KIND_NAME = "TermKind";
    private static final String INSTANCE_KIND = "CVAR_INSTANCE_V1";
    public static final TermAdapter INSTANCE = new TermAdapter(true);
    static final TermAdapter HISTORICAL = new TermAdapter(false);

    private final Descriptor descriptor;
    private final boolean scoped;

    private TermAdapter(boolean scoped) {
        this.scoped = scoped;
        List<String> kinds = new ArrayList<>(Arrays.asList("VOID", "PERIOD", "TERM", "STRING",
                "NUMERIC", "DATE", "INTERVAL_TEXT", "INTERVAL_ITEMS", "SET_TEXT", "SET_ITEMS", "BLOB"));
        List<Descriptor.VariantCase> variants = new ArrayList<>(Arrays.asList(
                Descriptor.variantCase("VOID", Descriptor.NULL),
                Descriptor.variantCase("PERIOD", Descriptor.UTF8),
                Descriptor.variantCase("TERM", Descriptor.SELF),
                Descriptor.variantCase("STRING", Descriptor.UTF8),
                Descriptor.variantCase("NUMERIC", Descriptor.FLOAT64),
                Descriptor.variantCase("DATE", Descriptor.INT64),
                Descriptor.variantCase("INTERVAL_TEXT", Descriptor.UTF8),
                Descriptor.variantCase("INTERVAL_ITEMS", Descriptor.list(Descriptor.SELF)),
                Descriptor.variantCase("SET_TEXT", Descriptor.UTF8),
                Descriptor.variantCase("SET_ITEMS", Descriptor.list(Descriptor.SELF)),
                Descriptor.variantCase("BLOB", Descriptor.BYTES)));
        if (scoped) {
            kinds.add(INSTANCE_KIND);
            variants.add(Descriptor.variantCase(INSTANCE_KIND, Descriptor.struct("CVarInstance-v1",
                    Arrays.asList(Descriptor.field("declaration", Descriptor.ref("dictionary")),
                            Descriptor.field("environment", Descriptor.list(Descriptor.ref("dictionary")))))));
        }
        List<Descriptor.Field> fields = new ArrayList<>(Arrays.asList(
                Descriptor.field("id", Descriptor.INT64),
                Descriptor.field("mindId", Descriptor.INT64),
                Descriptor.field("deleted", Descriptor.BOOL),
                Descriptor.field("kind", Descriptor.enumeration(KIND_NAME, kinds)),
                Descriptor.field("hash", Descriptor.INT32),
                Descriptor.field("value", Descriptor.variant("kind", variants)),
                Descriptor.field("index", Descriptor.INT32),
                Descriptor.field("name", Descriptor.conditional(
                        Descriptor.greaterThanInt64("index", 0), Descriptor.ref("dictionary"))),
                Descriptor.field("rule", Descriptor.conditional(
                        Descriptor.greaterThanInt64("index", 0), Descriptor.ref("rules"))),
                Descriptor.field("domini", Descriptor.conditional(
                        Descriptor.greaterThanInt64("index", 0), Descriptor.BOOL))));
        if (scoped) {
            fields.add(Descriptor.field("scopePresent", Descriptor.INT64));
            fields.add(Descriptor.field("scope", Descriptor.conditional(
                    Descriptor.equalsInt64("scopePresent", 1), Descriptor.list(Descriptor.ref("tvariables")))));
        }
        descriptor = Descriptor.struct(scoped ? LAYOUT_NAME : "Term-v1", fields);
    }

    private static final class References extends Term {
        static boolean instance(Term term) { return hasInstanceKey(term); }
        static List<Long> scope(Term term) { return scopeReferences(term); }
        static void restoreScope(Term term, List<Long> scope) { restoreScopeReferences(term, scope); }
        static void restoreInstance(Term term, long declaration, List<Long> environment) {
            restoreInstanceReferences(term, declaration, environment);
        }
    }

    private static StructuralValue references(String schema, List<?> values) {
        List<StructuralValue> refs = new ArrayList<>();
        for (Object value : values) refs.add(StructuralValue.ref(schema, (Long) value));
        return StructuralValue.list(refs);
    }

    private static long reference(String schema, StructuralValue value) throws IOException {
        if (value.getKind() != StructuralValue.Kind.REF || !schema.equals(value.getReferenceSchema())
                || value.getReferenceId() < 0) throw new IOException("Invalid " + schema + " reference in TERM");
        return value.getReferenceId();
    }

    private static List<Long> readReferences(String schema, StructuralValue values) throws IOException {
        requireKind(values, StructuralValue.Kind.LIST, schema);
        List<Long> ids = new ArrayList<>();
        for (StructuralValue value : values.asList()) ids.add(reference(schema, value));
        return ids;
    }

    @Override public UnitType getRuntimeType() { return UnitType.TERM; }
    @Override public String getTypeName() { return TYPE_NAME; }
    @Override public Descriptor getDescriptor() { return descriptor; }

    @Override
    public StructuralValue project(Term value, Mind mind) throws Exception {
        return projectTerm(value, mind);
    }

    @Override
    public Term materialize(StructuralValue value, Mind mind) throws Exception {
        return materializeTerm(value, mind);
    }

    private StructuralValue projectTerm(Term term, Mind mind) throws IOException {
        if (term == null || mind == null) throw new NullPointerException();
        String kind = References.instance(term) ? INSTANCE_KIND : kind(term);
        if (!scoped && INSTANCE_KIND.equals(kind)) throw new IOException("Unsupported legacy witness format");

        Map<String, StructuralValue> fields =
                new LinkedHashMap<String, StructuralValue>();
        fields.put("id", StructuralValue.int64(term.getId()));
        fields.put("mindId", StructuralValue.int64(term.getMindId()));
        fields.put("deleted", StructuralValue.bool(term.isDeleted(mind)));
        fields.put("kind", StructuralValue.enumeration(KIND_NAME, kind));
        fields.put("hash", StructuralValue.int32(term.getPersistentHash()));
        fields.put("value", projectValue(kind, term.getValue(), mind));
        fields.put("index", StructuralValue.int32(term.getIndex()));
        if (term.getIndex() > 0) {
            fields.put("name", StructuralValue.ref("dictionary", term.getNameId()));
            fields.put("rule", StructuralValue.ref("rules", term.getRuleId()));
            fields.put("domini", StructuralValue.bool(term.isDomini()));
        }
        if (scoped) {
            List<Long> scope = References.scope(term);
            fields.put("scopePresent", StructuralValue.int64(scope == null ? 0 : 1));
            if (scope != null) fields.put("scope", references("tvariables", scope));
        }
        return StructuralValue.struct(fields);
    }

    private static String kind(Term term) throws IOException {
        Object value = term.getValue();
        switch (term.getType()) {
            case VOID: return "VOID";
            case PERIOD: return "PERIOD";
            case TERM: return "TERM";
            case STRING: return "STRING";
            case NUMERIC: return "NUMERIC";
            case DATE: return "DATE";
            case BLOB: return "BLOB";
            case INTERVAL:
                return value instanceof Collection ? "INTERVAL_ITEMS" : "INTERVAL_TEXT";
            case SET:
                return value instanceof Collection ? "SET_ITEMS" : "SET_TEXT";
            default:
                throw new IOException("Unsupported Term data type " + term.getType());
        }
    }

    private StructuralValue projectValue(String kind, Object value, Mind mind)
            throws IOException {
        if (INSTANCE_KIND.equals(kind)) {
            List<?> links = (List<?>) value;
            Map<String, StructuralValue> instance = new LinkedHashMap<>();
            instance.put("declaration", StructuralValue.ref("dictionary", (Long) links.get(0)));
            instance.put("environment", references("dictionary", links.subList(1, links.size())));
            return StructuralValue.struct(instance);
        }
        if ("VOID".equals(kind)) {
            if (value != null) throw new IOException("VOID Term must not carry a value");
            return StructuralValue.nullValue();
        }
        if (value == null)
            throw new IOException(kind + " Term must carry a value");

        if ("PERIOD".equals(kind) || "STRING".equals(kind)
                || "INTERVAL_TEXT".equals(kind) || "SET_TEXT".equals(kind))
            return StructuralValue.utf8((String) value);
        if ("NUMERIC".equals(kind))
            return StructuralValue.float64(((Number) value).doubleValue());
        if ("DATE".equals(kind))
            return StructuralValue.int64(((Date) value).getTime());
        if ("BLOB".equals(kind))
            return StructuralValue.bytes((byte[]) value);
        if ("TERM".equals(kind)) {
            if (!(value instanceof Term))
                throw new IOException("TERM payload must be Term");
            return projectTerm((Term) value, mind);
        }
        if ("INTERVAL_ITEMS".equals(kind) || "SET_ITEMS".equals(kind)) {
            if (!(value instanceof Collection))
                throw new IOException(kind + " payload must be Collection");
            List<StructuralValue> items = new ArrayList<StructuralValue>();
            for (Object one : (Collection<?>) value) {
                if (!(one instanceof Term))
                    throw new IOException(kind + " element must be Term");
                items.add(projectTerm((Term) one, mind));
            }
            return StructuralValue.list(items);
        }
        throw new IOException("Unsupported Term kind " + kind);
    }

    private Term materializeTerm(StructuralValue value, Mind mind)
            throws IOException {
        if (value == null || mind == null) throw new NullPointerException();
        if (value.getKind() != StructuralValue.Kind.STRUCT)
            throw new IOException("TERM structural value must be STRUCT");
        Map<String, StructuralValue> fields = value.asStruct();

        long id = require(fields, "id", StructuralValue.Kind.INT64).asInt64();
        long mindId = require(fields, "mindId", StructuralValue.Kind.INT64).asInt64();
        boolean deleted = require(fields, "deleted", StructuralValue.Kind.BOOL).asBool();

        StructuralValue kindValue = require(fields, "kind", StructuralValue.Kind.ENUM);
        if (!KIND_NAME.equals(kindValue.getEnumName()))
            throw new IOException("Invalid TERM kind enum " + kindValue.getEnumName());
        String kind = kindValue.getEnumSymbol();

        int hash = require(fields, "hash", StructuralValue.Kind.INT32).asInt32();
        StructuralValue payload = fields.get("value");
        if (payload == null) throw new IOException("Missing TERM field value");
        boolean instance = INSTANCE_KIND.equals(kind);
        if (instance && !scoped) throw new IOException("Unsupported legacy witness format");
        Object materializedValue = instance ? null : materializeValue(kind, payload, mind);
        DataType type = instance ? DataType.VOID : dataType(kind);

        int index = require(fields, "index", StructuralValue.Kind.INT32).asInt32();
        long nameId = -1L;
        long ruleId = -1L;
        boolean domini = false;
        if (index > 0) {
            StructuralValue name = require(fields, "name", StructuralValue.Kind.REF);
            StructuralValue rule = require(fields, "rule", StructuralValue.Kind.REF);
            if (!"dictionary".equals(name.getReferenceSchema()))
                throw new IOException("Invalid TERM name reference namespace "
                        + name.getReferenceSchema());
            if (!"rules".equals(rule.getReferenceSchema()))
                throw new IOException("Invalid TERM rule reference namespace "
                        + rule.getReferenceSchema());
            nameId = name.getReferenceId();
            ruleId = rule.getReferenceId();
            domini = require(fields, "domini", StructuralValue.Kind.BOOL).asBool();
        } else if (fields.containsKey("name") || fields.containsKey("rule")
                || fields.containsKey("domini")) {
            throw new IOException("Non-C-variable TERM contains conditional metadata");
        }

        Term result = new Term();
        result.setMind(mind);
        result.setId(id);
        result.setMindId(mindId);
        result.setPersistentState(
                type, materializedValue, hash, index, nameId, ruleId, domini);
        if (instance) {
            if (index <= 0) throw new IOException("Witness instance has no CVar metadata");
            requireKind(payload, StructuralValue.Kind.STRUCT, kind);
            Map<String, StructuralValue> links = payload.asStruct();
            long declaration = reference("dictionary", require(links, "declaration", StructuralValue.Kind.REF));
            List<Long> environment = readReferences("dictionary", require(links, "environment", StructuralValue.Kind.LIST));
            if (environment.isEmpty()) throw new IOException("Witness instance has an empty environment");
            References.restoreInstance(result, declaration, environment);
        }
        if (scoped) {
            long mode = require(fields, "scopePresent", StructuralValue.Kind.INT64).asInt64();
            if (mode == 1 && !instance && index > 0) {
                References.restoreScope(result, readReferences("tvariables",
                        require(fields, "scope", StructuralValue.Kind.LIST)));
            } else if (mode != 0 || fields.containsKey("scope")) {
                throw new IOException("Invalid witness scope marker " + mode);
            }
        }
        if (deleted) mind.setUnitDeleted(result, true);
        return result;
    }

    private Object materializeValue(String kind,
                                           StructuralValue value,
                                           Mind mind) throws IOException {
        if ("VOID".equals(kind)) {
            requireKind(value, StructuralValue.Kind.NULL, kind);
            return null;
        }
        if ("PERIOD".equals(kind) || "STRING".equals(kind)
                || "INTERVAL_TEXT".equals(kind) || "SET_TEXT".equals(kind)) {
            requireKind(value, StructuralValue.Kind.UTF8, kind);
            return value.asUtf8();
        }
        if ("NUMERIC".equals(kind)) {
            requireKind(value, StructuralValue.Kind.FLOAT64, kind);
            return value.asFloat64();
        }
        if ("DATE".equals(kind)) {
            requireKind(value, StructuralValue.Kind.INT64, kind);
            return new Date(value.asInt64());
        }
        if ("BLOB".equals(kind)) {
            requireKind(value, StructuralValue.Kind.BYTES, kind);
            return value.asBytes();
        }
        if ("TERM".equals(kind)) {
            requireKind(value, StructuralValue.Kind.STRUCT, kind);
            return materializeTerm(value, mind);
        }
        if ("INTERVAL_ITEMS".equals(kind) || "SET_ITEMS".equals(kind)) {
            requireKind(value, StructuralValue.Kind.LIST, kind);
            List<ITerm> items = new ArrayList<ITerm>();
            for (StructuralValue one : value.asList()) {
                requireKind(one, StructuralValue.Kind.STRUCT, kind);
                items.add(materializeTerm(one, mind));
            }
            return items;
        }
        throw new IOException("Unknown TERM kind " + kind);
    }

    private static DataType dataType(String kind) throws IOException {
        if ("VOID".equals(kind)) return DataType.VOID;
        if ("PERIOD".equals(kind)) return DataType.PERIOD;
        if ("TERM".equals(kind)) return DataType.TERM;
        if ("STRING".equals(kind)) return DataType.STRING;
        if ("NUMERIC".equals(kind)) return DataType.NUMERIC;
        if ("DATE".equals(kind)) return DataType.DATE;
        if ("INTERVAL_TEXT".equals(kind) || "INTERVAL_ITEMS".equals(kind))
            return DataType.INTERVAL;
        if ("SET_TEXT".equals(kind) || "SET_ITEMS".equals(kind))
            return DataType.SET;
        if ("BLOB".equals(kind)) return DataType.BLOB;
        throw new IOException("Unknown TERM kind " + kind);
    }

    private static void requireKind(StructuralValue value,
                                    StructuralValue.Kind expected,
                                    String termKind) throws IOException {
        if (value.getKind() != expected)
            throw new IOException(termKind + " TERM payload must be " + expected);
    }

    private static StructuralValue require(Map<String, StructuralValue> fields,
                                           String name,
                                           StructuralValue.Kind kind)
            throws IOException {
        StructuralValue value = fields.get(name);
        if (value == null || value.getKind() != kind)
            throw new IOException("Invalid or missing TERM field " + name);
        return value;
    }
}
