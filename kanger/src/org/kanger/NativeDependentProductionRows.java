/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger;
import java.util.*;
import org.kanger.ContextProductionCapture.Clause;
import org.kanger.enums.ArgumentType;
import org.kanger.interfaces.IArgument;
import org.kanger.units.*;

/** Whole single-clause ordinary Horn rows; existential dependency roots remain separate positive units. */
final class NativeDependentProductionRows {
    static boolean unit(Rule rule)throws Exception{return rule!=null&&rule.getTree().size()==1&&rule.getTree().get(0).size()==1&&rule.getDomain().isAntc();}
    static void requireSameOrdinaryDeclaration(Rule left, Mind actual, Rule right, Mind replay,
            Runnable work) throws Exception {
        List<List<Domain>> original = left.getTree();
        List<List<Domain>> rebuilt = right.getTree();
        if (original.isEmpty() || original.size() != rebuilt.size())
            throw new IllegalStateException("Different complete native clause count");
        for (int i = 0; i < original.size(); i++) {
            Clause a = ordinaryClause(left, original.get(i), actual, work);
            Clause b = ordinaryClause(right, rebuilt.get(i), replay, work);
            if (!a.equivalent(b, work))
                throw new IllegalStateException("Different native Horn clause at branch " + i);
        }
    }

    static Clause ordinary(Rule rule, Mind mind, Runnable work) throws Exception {
        work.run();
        if (rule == null)
            throw new IllegalStateException("Whole ordinary single Horn clause required");
        int clauses = rule.getTree().size();
        if (clauses != 1)
            throw new IllegalStateException("Whole ordinary single Horn clause required, found " + clauses
                    + " clauses in " + rule.getOrigin());
        return ordinaryClause(rule, rule.getTree().get(0), mind, work);
    }

    static int uniqueGroundProjectionBranch(Rule producer, Rule donor, Rule product, Mind mind,
            Runnable work) throws Exception {
        ContextProductionCapture.Atom input = groundUnit(donor, mind, work);
        ContextProductionCapture.Atom output = groundUnit(product, mind, work);
        int match = -1;
        List<List<Domain>> tree = producer.getTree();
        for (int i = 0; i < tree.size(); i++) {
            Clause clause = ordinaryClause(producer, tree.get(i), mind, work);
            if (clause.literals.size() != 2 || clause.literals.get(0).positive == clause.literals.get(1).positive)
                throw new IllegalStateException("Single-body Horn clauses required for ground projection");
            ContextProductionCapture.Atom first = clause.literals.get(0);
            ContextProductionCapture.Atom head = first.positive ? first : clause.literals.get(1);
            ContextProductionCapture.Atom body = first.positive ? clause.literals.get(1) : first;
            Map<Integer, SemanticTermSnapshot> bindings = new HashMap<>();
            if (matchGroundAtom(body, input, bindings, work) && matchGroundAtom(head, output, bindings, work)) {
                if (match >= 0) throw new IllegalStateException("Multiple native clauses match the same ground projection");
                match = i;
            }
        }
        if (match < 0) throw new IllegalStateException("No native clause matches the ground projection");
        return match;
    }

    private static ContextProductionCapture.Atom groundUnit(Rule rule, Mind mind, Runnable work) throws Exception {
        if (!unit(rule)) throw new IllegalStateException("Positive ground projection unit required");
        List<Domain> branch = rule.getTree().get(0);
        for (IArgument argument : branch.get(0).getArguments()) {
            work.run();
            if (argument.getType() != ArgumentType.TERM)
                throw new IllegalStateException("Ground projection arguments required");
        }
        return Clause.instantiateSetClause(branch, rule, mind, Collections.emptyMap(), work).literals.get(0);
    }

    private static boolean matchGroundAtom(ContextProductionCapture.Atom pattern, ContextProductionCapture.Atom ground,
            Map<Integer, SemanticTermSnapshot> bindings, Runnable work) {
        if (!pattern.predicate.equals(ground.predicate) || pattern.arguments.size() != ground.arguments.size())
            return false;
        for (int i = 0; i < pattern.arguments.size(); i++) {
            work.run();
            ContextProductionCapture.Slot slot = pattern.arguments.get(i);
            SemanticTermSnapshot value = ground.arguments.get(i).value;
            SemanticTermSnapshot expected = slot.variable < 0 ? slot.value : bindings.putIfAbsent(slot.variable, value);
            if (expected != null && !expected.semanticallyEquals(value, work)) return false;
        }
        return true;
    }

    private static Clause ordinaryClause(Rule rule, List<Domain> branch, Mind mind, Runnable work) throws Exception {
        work.run();
        if (rule.isQuery() || rule.isGenerated() || rule.isDeleted(mind) || branch.isEmpty())
            throw new IllegalStateException("Live ordinary Horn clause required");
        int heads=0;
        for(Domain domain:branch) {
            work.run();if(domain.isSystem(mind)||domain.isCalculated(mind))throw new IllegalStateException("Ordinary Horn predicate required");if(domain.isAntc())heads++;
            for(IArgument argument:domain.getArguments()) {
                work.run();if(argument.getType()==ArgumentType.TVARIABLE){if(((TVariable)argument.getObject(mind)).getRuleId()!=rule.getId())throw new IllegalStateException("Different Horn variable owner");}
                else if(argument.getType()!=ArgumentType.TERM||!SemanticTermSnapshot.isOrdinaryValue(argument.getValue(mind)))throw new IllegalStateException("Ordinary Horn slots required");
            }
        }
        if(heads>1)throw new IllegalStateException("Single positive Horn head required");
        Clause clause=Clause.shapeOf(branch,mind);
        if(clause==null)throw new IllegalStateException("Unsupported Horn clause");
        return clause;
    }
}
