package org.kanger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IRule;
import org.kanger.primitives.Cause;
import org.kanger.storage.dumb2.adapter.RuleAdapter;
import org.kanger.storage.dumb2.descriptor.StructuralValue;
import org.kanger.storage.dumb2.descriptor.StructuralValueCodec;
import org.kanger.units.Rule;

public final class StorageBoundaryProbe {
    private static Mind fixture(String source) throws Exception {
        User user = new User();
        Mind mind = new Mind(user);
        user.setCurrentMind(mind);
        if (!mind.compile(source, null, false)) throw new AssertionError("Fixture rejected");
        return mind;
    }

    private static Rule generated(Mind mind, String predicate) throws Exception {
        for (IRule item : mind.getRules()) {
            Rule rule = (Rule) item;
            if (rule.isGenerated() && !rule.isDeleted(mind)
                    && rule.getDomain().toString(mind).startsWith("!" + predicate + "(")) return rule;
        }
        throw new AssertionError("Missing " + predicate);
    }

    private static Set<String> donors(Rule rule, Mind mind) throws Exception {
        Set<String> result = new TreeSet<>();
        for (ICause cause : rule.getCauses()) result.add(((Cause) cause).getDonor().toString(mind));
        return result;
    }

    // Only the donor partition changes. These are valid applications of the
    // independent y/z premises. This checks the projection, not Linker scheduling.
    private static byte[] projectPartition(Rule canonical, Mind mind, List<List<String>> partition)
            throws Exception {
        List<ICause> flat = new ArrayList<>();
        for (List<String> group : partition)
            for (String donor : group) {
                for (ICause cause : canonical.getCauses())
                    if (((Cause) cause).getDonor().toString(mind).equals(donor)) {
                        flat.add(cause);
                        break;
                    }
            }
        if (flat.size() != 4) throw new AssertionError("Missing donor");
        Rule copy = RuleAdapter.INSTANCE.materialize(RuleAdapter.INSTANCE.project(canonical, mind), mind);
        copy.getCauses().clear();
        copy.getCauses().addAll(flat);
        System.out.println("explicit partition=" + partition + " flat=" + donors(copy, mind));
        return StructuralValueCodec.encode(RuleAdapter.INSTANCE.getDescriptor(),
                RuleAdapter.INSTANCE.project(copy, mind));
    }

    public static void main(String[] args) throws Exception {
        Mind joined = fixture("!@x @y a(x,y) && b(x,y) -> p(x);"
                + "!a(1,2); !a(1,3); !b(1,2); !b(1,3);");
        Rule source = generated(joined, "p");
        RuleAdapter adapter = RuleAdapter.INSTANCE;
        StructuralValue projected = adapter.project(source, joined);
        byte[] bytes = StructuralValueCodec.encode(adapter.getDescriptor(), projected);
        Rule reopened = adapter.materialize(StructuralValueCodec.decode(adapter.getDescriptor(), bytes), joined);
        for (StructuralValue edge : projected.asStruct().get("causes").asList()) {
            System.out.println("stored edge fields=" + edge.asStruct().keySet());
            if (!edge.asStruct().keySet().equals(Set.of("rule", "donor")))
                throw new AssertionError("Unexpected persisted fields");
        }
        if (!donors(source, joined).equals(donors(reopened, joined)) || reopened.getCauses().size() != 4)
            throw new AssertionError("Flat round trip failed");
        System.out.println("Rule-v2 actual round trip=" + donors(reopened, joined));

        Mind independent = fixture("!@x @y @z a(x,y) && b(x,z) -> p(x);"
                + "!a(1,2); !a(1,3); !b(1,2); !b(1,3);");
        Rule canonical = generated(independent, "p");
        String a2 = "!a(1.0,2.0);", a3 = "!a(1.0,3.0);";
        String b2 = "!b(1.0,2.0);", b3 = "!b(1.0,3.0);";
        byte[] diagonal = projectPartition(canonical, independent, List.of(List.of(a2,b2), List.of(a3,b3)));
        byte[] crossed = projectPartition(canonical, independent, List.of(List.of(a2,b3), List.of(a3,b2)));
        if (!Arrays.equals(diagonal, crossed)) throw new AssertionError("Projection should erase groups");
        System.out.println("different partitions encoded byte-identically bytes=" + diagonal.length);

        Mind chain = fixture("!@x seed(x) -> a(x); !@x a(x) -> p(x); !seed(1);");
        Rule p = generated(chain, "p");
        IRule intermediate = p.getCauses().iterator().next().getDonor(chain);
        System.out.println("recursive native edge p -> " + intermediate.getOrigin()
                + " -> " + intermediate.getCauses().iterator().next().getDonor(chain).getOrigin());
        System.out.println("public proof root edges=" + ContextProofProjection.solution(chain,p).causes.size()
                + " child edges=" + ContextProofProjection.solution(chain,p).causes.get(0).causes.size());

        Mind witness = fixture("!@a $u rel(a,u); !@v rel(1,v) -> hit(v);");
        Rule hit = generated(witness, "hit");
        System.out.println("dependent production " + hit.getOrigin() + " edge count=" + hit.getCauses().size());
        System.out.println("STORAGE BOUNDARY PASS");
    }
}
