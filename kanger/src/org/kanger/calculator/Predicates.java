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

package org.kanger.calculator;

import org.kanger.Mind;
import org.kanger.enums.ArgumentType;
import org.kanger.enums.DataType;
import org.kanger.enums.LibMode;
import org.kanger.enums.LogMode;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IReactor;
import org.kanger.interfaces.ITerm;
import org.kanger.primitives.Argument;
import org.kanger.primitives.ArgumentsList;
import org.kanger.units.*;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Created by Dmitry G. Quznetsov on 18.01.17.
 */
public class Predicates {


    private enum Comparison {
        EQUAL, DIFFERENT, UNKNOWN;

        int result(boolean negated) {
            if (this == UNKNOWN) return -1;
            return (this == EQUAL) != negated ? 1 : 0;
        }
    }

    private static Comparison compareValues(ITerm left, ITerm right) {
        if (left == null || right == null) return Comparison.UNKNOWN;
        if (left == right) return Comparison.EQUAL;
        if (left.isCVariable() || right.isCVariable()) {
            return left.isCVariable() && right.isCVariable()
                    && left.getId() >= 0 && left.getId() == right.getId()
                    ? Comparison.EQUAL : Comparison.UNKNOWN;
        }
        if (!containsAbstract(left) && !containsAbstract(right)) {
            return left.equalsTo(right) ? Comparison.EQUAL : Comparison.DIFFERENT;
        }
        if (left.getType() != right.getType()) return Comparison.UNKNOWN;
        boolean equal = left.getType() == DataType.SET
                ? sameAbstractSet(left.getValue(), right.getValue())
                : sameStructure(left.getValue(), right.getValue());
        return equal ? Comparison.EQUAL : Comparison.UNKNOWN;
    }

    private static boolean sameAbstractSet(Object left, Object right) {
        if (!(left instanceof Collection<?>) || !(right instanceof Collection<?>)) return false;
        Collection<?> members = (Collection<?>) left;
        List<?> unmatched = new ArrayList<>((Collection<?>) right);
        if (members.size() != unmatched.size()) return false;
        for (Object member : members) {
            Iterator<?> candidates = unmatched.iterator();
            boolean matched = false;
            while (candidates.hasNext()) {
                if (sameStructure(member, candidates.next())) {
                    candidates.remove();
                    matched = true;
                    break;
                }
            }
            if (!matched) return false;
        }
        return true;
    }

    private static boolean containsAbstract(ITerm term) {
        if (term.isCVariable()) return true;
        Object value = term.getValue();
        if (value instanceof ITerm) return containsAbstract((ITerm) value);
        if (value instanceof Collection<?>) {
            for (Object member : (Collection<?>) value) {
                if (member instanceof ITerm && containsAbstract((ITerm) member)) return true;
            }
        }
        return false;
    }

    // Pairwise equality proves identity of the structure. A failed pairing
    // with an abstract member remains inconclusive.
    private static boolean sameStructure(Object left, Object right) {
        if (left instanceof ITerm && right instanceof ITerm) {
            return compareValues((ITerm) left, (ITerm) right) == Comparison.EQUAL;
        }
        if (!(left instanceof Collection<?>) || !(right instanceof Collection<?>)) return false;
        Collection<?> leftMembers = (Collection<?>) left, rightMembers = (Collection<?>) right;
        if (leftMembers.size() != rightMembers.size()) return false;
        Iterator<?> other = rightMembers.iterator();
        for (Object member : leftMembers) {
            if (!sameStructure(member, other.next())) return false;
        }
        return true;
    }

    private final transient Mind mind;
    private final Map<String, Operation> sysOps = new HashMap<String, Operation>() {

        /// Системные предикаты
        {

            put("_eq(2)", new Operation(LibMode.PREDICATE, "_eq", 2, new IReactor() {

                @Override
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();

                    ITerm left = arg.get(0).getValue(mind);
                    ITerm right = arg.get(1).getValue(mind);
                    if (left != null && !containsAbstract(left) && right == null) {
                        if (((Argument) arg.get(1)).setValue(mind, arg.get(0).getValue(mind))) {
                            i = 1;
                            if (arg.get(1).getType() == ArgumentType.TVARIABLE) {
                                List<TValue> list = new ArrayList<>();
                                list.add(((TVariable) arg.get(1).getObject(mind)).getCurrent());
                                mind.addTSolve(list);
                            }
                        }
                    } else if (left == null && right != null && !containsAbstract(right)) {
                        if (((Argument) arg.get(0)).setValue(mind, arg.get(1).getValue(mind))) {
                            i = 1;
                            if (arg.get(0).getType() == ArgumentType.TVARIABLE) {
                                List<TValue> list = new ArrayList<>();
                                list.add(((TVariable) arg.get(0).getObject(mind)).getCurrent());
                                mind.addTSolve(list);
                            }
                        }
                    } else {
                        Comparison comparison = compareValues(left, right);
                        if (comparison != Comparison.DIFFERENT) {
                            return comparison.result(false);
                        }
                        // Retain the concrete equality operation's binding and function seeding.
                        for (int slot = 0; slot < 2; slot++) {
                            IArgument argument = arg.get(slot);
                            ITerm other = slot == 0 ? right : left;
                            if (argument.getType() == ArgumentType.TVARIABLE) {
                                TValue value = mind.getCalculator().getFunctions().addTValue(argument, other);
                                if (mind.isLogging() && value != null) {
                                    mind.getLog().add(LogMode.ANALYZER, "Added: " + value);
                                    mind.getLog().add(LogMode.ANALYZER, "\tFrom: " + o);
                                    mind.getLog().add(LogMode.ANALYZER, "-------------------------------------------");
                                }
                            }
                        }
                        for (int slot = 0; slot < 2; slot++) {
                            IArgument argument = arg.get(slot);
                            ITerm other = slot == 0 ? right : left;
                            if (argument.getType() == ArgumentType.FUNCTION) {
                                Function function = (Function) argument.getObject(mind);
                                if (function.isCalculable()) {
                                    function.setResult(other);
                                    mind.getCalculator().calculate(function, mind.isLogging());
                                }
                            }
                        }
                        i = comparison.result(false);
                    }
                    return i;
                }
            }));
        }


        {
            put("_ne(2)", new Operation(LibMode.PREDICATE, "_ne", 2, new IReactor() {
                public Object run(Object o) throws Exception {
                    ArgumentsList arg = ((Domain) o).getArguments();
                    return compareValues(arg.get(0).getValue(mind), arg.get(1).getValue(mind)).result(true);
                }
            }));
        }

        {
            put("_gr(2)", new Operation(LibMode.PREDICATE, "_gr", 2, new IReactor() {
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();
                    if (!arg.get(0).isEmpty(mind) && !arg.get(1).isEmpty(mind) && !arg.get(0).getValue(mind).isCVariable() && !arg.get(1).getValue(mind).isCVariable()) {
                        int rc = arg.get(0).getValue(mind).compareTo(arg.get(1).getValue(mind));
//                        if (rc != -2) {
                        i = rc > 0 ? 1 : 0;
//                        }
                    }
                    return i;
                }
            }));
        }

        {
            put("_ge(2)", new Operation(LibMode.PREDICATE, "_ge", 2, new IReactor() {
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();
                    if (!arg.get(0).isEmpty(mind) && !arg.get(1).isEmpty(mind) && !arg.get(0).getValue(mind).isCVariable() && !arg.get(1).getValue(mind).isCVariable()) {
                        int rc = arg.get(0).getValue(mind).compareTo(arg.get(1).getValue(mind));
//                        if (rc != -2) {
                        i = rc >= 0 ? 1 : 0;
//                        }
                    }
                    return i;
                }
            }));
        }

        {
            put("_lr(2)", new Operation(LibMode.PREDICATE, "_lr", 2, new IReactor() {
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();
                    if (!arg.get(0).isEmpty(mind) && !arg.get(1).isEmpty(mind) && !arg.get(0).getValue(mind).isCVariable() && !arg.get(1).getValue(mind).isCVariable()) {
                        int rc = arg.get(0).getValue(mind).compareTo(arg.get(1).getValue(mind));
//                        if (rc != -2) {
                        i = rc < 0 ? 1 : 0;
//                        }
                    }
                    return i;
                }
            }));
        }

        {
            put("_le(2)", new Operation(LibMode.PREDICATE, "_le", 2, new IReactor() {
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();
                    if (!arg.get(0).isEmpty(mind) && !arg.get(1).isEmpty(mind) && !arg.get(0).getValue(mind).isCVariable() && !arg.get(1).getValue(mind).isCVariable()) {
                        int rc = arg.get(0).getValue(mind).compareTo(arg.get(1).getValue(mind));
//                        if (rc != -2) {
                        i = rc <= 0 ? 1 : 0;
//                        }
                    }
                    return i;
                }
            }));
        }

        {
            put("_in(2)", new Operation(LibMode.PREDICATE, "_in", 2, new IReactor() {
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();
//                    if (arg.get(1).isFSet()) {
//                        mind.getCalculator().calculate(arg.get(1).getF(mind), mind.isLogging());
//                    }

                    if (arg.get(0).isEmpty(mind) && mind.getCalculator().getFunctions().isDefined(arg.get(1))) {
                        if (arg.get(1).getValue(mind).getType() == DataType.INTERVAL
                                || arg.get(1).getValue(mind).getType() == DataType.SET
                                || arg.get(1).getValue(mind).getType() == DataType.STRING
                                || arg.get(1).getValue(mind).getType() == DataType.BLOB) {
                            ITerm top = null;
                            for (ITerm cur : mind.getCalculator().expand(arg.get(1).getValue(mind), null, true)) {
                                if (top == null) top = cur;
                                mind.getCalculator().getFunctions().addTValue(arg.get(0), cur);
                                i = 1;
                            }
                        }
                        Term top = null;
                        if (top != null) {
                            ((Argument) arg.get(0)).setValue(mind, top);
                        }
                    } else if (!arg.get(0).isEmpty(mind) && !arg.get(1).isEmpty(mind) && !arg.get(0).getValue(mind).isCVariable() && !arg.get(1).getValue(mind).isCVariable()) {
                        if (arg.get(1).getValue(mind).getType() == DataType.INTERVAL
                                || arg.get(1).getValue(mind).getType() == DataType.SET
                                || arg.get(1).getValue(mind).getType() == DataType.STRING
                                || arg.get(1).getValue(mind).getType() == DataType.BLOB) {
                            i = _in(arg.get(0).getValue(mind), arg.get(1).getValue(mind), null) ? 1 : 0;
                        }
                    }
                    return i;
                }
            }));
        }

        {
            put("_in(3)", new Operation(LibMode.PREDICATE, "_in", 3, new IReactor() {
                public Object run(Object o) throws Exception {
                    int i = -1;
                    ArgumentsList arg = ((Domain) o).getArguments();
//                    if (arg.get(1).isFSet()) {
//                        mind.getCalculator().calculate(arg.get(1).getF(mind), mind.isLogging());
//                    }
                    if (arg.get(0).isEmpty(mind) && mind.getCalculator().getFunctions().isDefined(arg.get(1))) {
                        if (arg.get(1).getValue(mind).getType() == DataType.INTERVAL
                                || arg.get(1).getValue(mind).getType() == DataType.SET
                                || arg.get(1).getValue(mind).getType() == DataType.STRING
                                || arg.get(1).getValue(mind).getType() == DataType.BLOB) {
//                            if (arg.get(1).isFSet()) {
//                                mind.getCalculator().calculate(arg.get(1).getF(mind), mind.isLogging());
//                            }
                            ITerm top = null;
                            for (ITerm cur : mind.getCalculator().expand(arg.get(1).getValue(mind), arg.get(2).getValue(mind), true)) {
                                if (top == null) top = cur;
                                mind.getCalculator().getFunctions().addTValue(arg.get(0), cur);
                                i = 1;
                            }
                        }
                        Term top = null;
                        if (top != null) {
                            ((Argument) arg.get(0)).setValue(mind, top);
                        }
                    } else if (!arg.get(0).isEmpty(mind) && !arg.get(1).isEmpty(mind) && !arg.get(0).getValue(mind).isCVariable() && !arg.get(1).getValue(mind).isCVariable()) {
                        if (arg.get(1).getValue(mind).getType() == DataType.INTERVAL
                                || arg.get(1).getValue(mind).getType() == DataType.SET
                                || arg.get(1).getValue(mind).getType() == DataType.STRING
                                || arg.get(1).getValue(mind).getType() == DataType.BLOB) {
                            i = _in(arg.get(0).getValue(mind), arg.get(1).getValue(mind), arg.get(2).getValue(mind)) ? 1 : 0;
                        }
                    }
                    return i;
                }
            }));
        }

    };

    public Predicates(Mind mind) {
        this.mind = mind;
    }

    public Map<String, Operation> getSysOps() {
        return sysOps;
    }

    private boolean cmp(int rc, int rcmin, int rcmax, ITerm cmin, ITerm cur, ITerm step) throws Exception {
        boolean res = false;
        if (rc < 0 ? (rcmin >= 0 && rcmax <= 0) : (rcmin <= 0 && rcmax >= 0)) {
            if (cur.getType() == DataType.NUMERIC && step == null) {
                step = mind.getTerms().add(1);
            }
            if (cur.getType() == DataType.NUMERIC && step.getType() == DataType.NUMERIC
                    && Math.abs((double) step.getValue()) > Term.FLT_EPSILON
                    && Math.abs(((double) cur.getValue() - (double) cmin.getValue()) % (double) step.getValue()) > Term.FLT_EPSILON) {
                res = false;
            } else {
                res = true;
            }
        } else {
            res = false;
        }
        return res;
    }


    //TODO: ОШИБКА! ?$x x : "123123123123";

    public boolean _in(ITerm cur, ITerm interval, ITerm step) throws Exception {
        boolean res = false;
        if (interval.getType() == DataType.INTERVAL) {

            int rcmin = -2;
            int rcmax = -2;
            int i = -1;
            ITerm min = ((List<Term>) interval.getValue()).get(0);
            ITerm max = ((List<Term>) interval.getValue()).get(1);
            int rc = min.compareTo(max);
//            Term cmin = rc < 0 ? min : max;

            if (cur.getType() == DataType.INTERVAL) {

                ITerm xmin = (Term) ((Collection) cur.getValue()).toArray()[0];
                ITerm xmax = (Term) ((Collection) cur.getValue()).toArray()[1];
                int xrc = xmin.compareTo(xmax);
                rcmin = rc == xrc ? xmin.compareTo(min) : xmin.compareTo(max);
                rcmax = rc == xrc ? xmax.compareTo(max) : xmax.compareTo(min);
                res = cmp(rc, rcmin, rcmax, min, cur, step);

            } else if (cur.getType() == DataType.SET) {

                for (ITerm t : mind.getCalculator().expand(cur, step, false)) {
                    rcmin = t.compareTo(min);
                    rcmax = t.compareTo(max);
                    if (cmp(rc, rcmin, rcmax, min, cur, step)) {
                        res = true;
                    } else {
                        res = false;
                        break;
                    }
                }

            } else {
                rcmin = cur.compareTo(min);
                rcmax = cur.compareTo(max);
                res = cmp(rc, rcmin, rcmax, min, cur, step);
            }
        } else if (interval.getType() == DataType.SET) {

            for (ITerm c : mind.getCalculator().expand(cur, step, false)) {
                res = false;
                for (Term t : (Collection<Term>) interval.getValue()) {
                    if (t.getType() == DataType.INTERVAL || t.getType() == DataType.SET) {
                        if (_in(c, t, step)) {
                            res = true;
                            break;
                        }
                    } else if (c.getId() == t.getId()) {
                        res = true;
                        break;
                    }
                }
                if (!res) {
                    break;
                }
            }
        } else if (interval.getType() == DataType.STRING) {
            String scur = cur.getValue().toString();
            if (cur.getType() == DataType.NUMERIC) {
                scur = ((Double) cur.getValue()).longValue() + "";
            }
            if (step == null) {
                res = interval.getValue().toString().contains(scur)
                        || Pattern.matches(scur, interval.getValue().toString());
            } else {
                Pattern pt = Pattern.compile(step.getValue().toString());
                Matcher mt = pt.matcher(interval.getValue().toString());
                while (mt.find()) {
                    for (int k = 0; k < mt.groupCount(); ++k) {
                        ITerm t = mind.getTerms().add(mt.group(k + 1) + "");
                        if (cur.getId() == t.getId()) {
                            res = true;
                            break;
                        }
                    }
                }
            }
        } else if (interval.getType() == DataType.BLOB) {
            res = indexOf((byte[]) interval.getValue(), (byte[]) cur.getValue()) != -1;
        }
        return res;
    }

    public int indexOf(byte[] source, byte[] sample) {
        int pos = 0;
        while (pos < source.length) {
            boolean complete = true;
            for (int i = 0; i < sample.length; ++i) {
                if (source.length <= pos + i) {
                    break;
                } else if (sample[i] != source[pos + i]) {
                    complete = false;
                    break;
                }
            }
            if (complete) {
                return pos;
            } else {
                ++pos;
            }
        }
        return -1;
    }


}

