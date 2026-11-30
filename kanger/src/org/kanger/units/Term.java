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

package org.kanger.units;

import org.kanger.Mind;
import org.kanger.enums.DataType;
import org.kanger.enums.Enums;
import org.kanger.enums.Tools;
import org.kanger.enums.UnitType;
import org.kanger.exception.OutOfBufferException;
import org.kanger.interfaces.IArgument;
import org.kanger.interfaces.IMind;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.interfaces.internal.IUnit;
import org.kanger.primitives.ArgumentsList;
import org.kanger.storage.ByteBuffer;

import java.util.*;

/**
 * Created by Dmitry G. Quznetsov on 20.05.15.
 * <p>
 * Элемент словаря
 */
public class Term implements IUnit<Term>, ITerm {

    public static final double FLT_EPSILON = 0.00000000001;

    private static final long serialVersionUID = 196402070008L;


    private long id = -1;                       // Идентификатор
    private long mindId = -1;                   // id транзакции
    private DataType type = DataType.VOID;      // Тип данных
    private Object value = null;                // Значение
    private int hash = 0;                       // Хэш
    private int index = 0;                      // Индекс c-переменной
    private ITerm name = null;                  // Оригинальное имя c-переменной
    private IRule rule = null;                  // Ссылка на правило для c-переменной
    private boolean domini = false;             // Признак доминирующей c-переменной

    private Mind mind = null;
    private long nameId = -1;
    private long ruleId = -1;

    public Term() {
    }

    public Term(Mind mind) {
        this.mind = mind;
    }

    public Term(Object str, Mind mind) throws Exception {
        this.mind = mind;
        construct(str);
    }

    public ByteBuffer pack() {
        ByteBuffer packet = new ByteBuffer()
                .putLong(id)
                .putLong(mindId)
                .putByte(isDeleted(mind) ? 1 : 0)
                .putInt(type.ordinal())
                .putInt(hash);
        switch (type) {
            case DATE:
                packet.putLong(((Date) value).getTime());
                break;
            case NUMERIC:
                packet.putDouble((double) value);
                break;
            case INTERVAL:
            case SET:
                if (value instanceof Collection) {
                    packet.putByte(1)
                            .putInt(((Collection) value).size());
                    for (Term t : (Collection<Term>) value) {
                        packet.append(t.pack());
                    }
                } else {
                    packet.putByte(0)
                            .putString((String) value);
                }
                break;
            case PERIOD:
            case STRING:
                packet.putString((String) value);
                break;
            case BLOB:
                packet.putBytes((byte[]) value);
                break;
            case TERM:
                packet.append(((Term) value).pack());
                break;
        }
        packet.putInt(index);
        if (index > 0) {
            packet.putLong(nameId);
            packet.putLong(ruleId);
            packet.putByte(domini ? 1 : 0);
        }
        return packet.createMarked();
    }

    public Term apply(ByteBuffer packet) throws OutOfBufferException {
        id = packet.getLong();
        mindId = packet.getLong();
        if (packet.getByte() != 0) {
            setDeleted(true, mind);
        }
        type = DataType.values()[packet.getInt()];
        hash = packet.getInt();
        switch (type) {
            case DATE:
                value = new Date(packet.getLong());
                break;
            case NUMERIC:
                value = packet.getDouble();
                break;
            case SET:
            case INTERVAL:
                if (packet.getByte() != 0) {
                    value = new ArrayList<Term>();
                    int cnt = packet.getInt();
                    for (int i = 0; i < cnt; ++i) {
                        try {
                            packet.mark();
                            Term t = new Term().apply(packet);
                            ((List<Term>) value).add(t);
                        } finally {
                            packet.release();
                        }
                    }
                } else {
                    value = packet.getString();
                }
                break;
            case PERIOD:
            case STRING:
                value = packet.getString();
                break;
            case BLOB:
                value = packet.getBytes();
                break;
            case TERM:
                try {
                    packet.mark();
                    value = new Term().apply(packet);
                } finally {
                    packet.release();
                }
                break;
        }

        index = packet.getInt();
        if (index > 0) {
            nameId = packet.getLong();
            ruleId = packet.getLong();
            domini = packet.getByte() > 0;
        }
        /*
         * Historical SET hashes may contain Context-local member IDs.
         * Never trust that cached value across Contexts/reopen: semantic SET
         * identity is derived from semantic member hashes.
         */
        if (type == DataType.SET) {
            hash = 0;
        }
        return this;
    }

    private TimeZone timeZone() {
        return TimeZone.getTimeZone(mind.getUser().getTimeZone());
    }

    private void construct(Object o) throws Exception {
        value = null;
        if (o instanceof Number) {
            type = DataType.NUMERIC;
            value = ((Number) o).doubleValue();
        } else if (o instanceof Date) {
            type = DataType.DATE;
            value = o;
        } else if (o instanceof byte[]) {
            type = DataType.BLOB;
            value = o;
//        } else if (o instanceof PTree) {
//            if ("..".equals(((PTree) o).getName())) {
//                List<ITerm> list = new ArrayList<>();
//                list.add(mind.getTerms().add(((PTree) o).getLeft().getName()));
//                list.add(mind.getTerms().add(((PTree) o).getRight().getName()));
//                type = DataType.INTERVAL;
//                value = list;
//            }
        } else if (o instanceof ITerm[]) {
            List<ITerm> list = new ArrayList<>();
            list.add(((ITerm[]) o)[0]);
            list.add(((ITerm[]) o)[1]);
            type = DataType.INTERVAL;
            value = list;
        } else if (o instanceof Object[]) {
            List<ITerm> list = new ArrayList<>();
            for (Object a : (Object[]) o) {
                list.add(mind.getTerms().add(a));
            }
            type = DataType.SET;
            value = list;
        } else if (o instanceof ArgumentsList) {
            List<ITerm> list = new ArrayList<>();
            for (IArgument a : (ArgumentsList) o) {
                list.add(a.getValue(mind));
            }
            type = DataType.SET;
            value = list;
        } else if (!(o instanceof String)) {
            o = o.toString();
        }

        if (value == null) {
            if (o instanceof String) {
                String token = ((String) o).trim();
                if (token.isEmpty()) {
                    token = (String) o;
                }
                try {
                    Date d;
                    if ((token.startsWith("\"") && token.endsWith("\"")) || (token.startsWith("\'") && token.endsWith("\'"))) {
                        token = token.substring(1);
                        token = token.substring(0, token.length() - 1);
                        if (Tools.isInterval(token)) {
                            type = DataType.INTERVAL;
                            value = constructInterval(token);
                        } else if (Tools.isPeriod(token)) {
                            type = DataType.PERIOD;
                            value = token;
                        } else if ((d = Tools.parseDate(token, timeZone())) != null) {
                            type = DataType.DATE;
                            value = d;
                        } else {
                            type = DataType.STRING;
                            value = token;
                        }
                    } else if (Tools.isBlob(token)) {
                        type = DataType.BLOB;
                        value = constructBlob(token);
                    } else if (Tools.isInterval(token)) {
                        type = DataType.INTERVAL;
                        value = constructInterval(token);
                    } else if (Tools.isPeriod(token)) {
                        type = DataType.PERIOD;
                        value = token;
                    } else if ((d = Tools.parseDate(token, timeZone())) != null) {
                        type = DataType.DATE;
                        value = d;
                    } else if (Tools.isFloat(token)) {
                        type = DataType.NUMERIC;
                        value = Double.parseDouble(token);
                    } else if (Tools.isInt(token)) {
                        type = DataType.NUMERIC;
                        value = Double.parseDouble(token);
                    } else {
                        type = DataType.STRING;
                        value = token;
                    }
                } catch (NumberFormatException ex) {
                    type = DataType.STRING;
                    value = token;
                }
            } else {
                type = DataType.TERM;
                value = o;
            }
        }
        getHash();
    }

    private byte[] constructBlob(String str) {
        byte[] buffer = new byte[]{};
        if (str.charAt(0) == '#') {
            str = str.substring(1);
            str = str.replace("-", "");
            str = str.replace("\n", "");
            str = str.replace("\\n", "");
            str = str.replace("\r", "");
            str = str.replace(" ", "");
            if (!str.isEmpty()) {
                buffer = new byte[str.length() / 2 + (str.length() % 2 == 0 ? 0 : 1)];
                for (int i = 0; i < buffer.length; ++i) {
                    String sub = str.substring(i * 2);
                    if (sub.length() == 1) {
                        sub = "0" + sub;
                    } else if (sub.length() > 2) {
                        sub = sub.substring(0, 2);
                    }
                    buffer[i] = (byte) (Integer.parseInt(sub, 16) & 0xFF);
                }
            }
        }
        return buffer;
    }

    private Object constructInterval(String ch) throws Exception {
        if (ch.contains("..")) {
            if (ch.startsWith("{") && ch.endsWith("}")) {
                ch = ch.substring(1, ch.length() - 1);
            }
            List<ITerm> list = new ArrayList<>();
            for (String s : ch.split("\\.\\.")) {
                if (!s.trim().isEmpty()) {
                    ITerm t = mind.getTerms().add(s);
                    list.add(t);
                }
            }
            return list;
        } else {
            return ch;
        }
    }

    @Override
    public DataType getType() {
        return type;
    }

    /**
     * Returns the stored hash without triggering semantic recomputation.
     */
    public int getPersistentHash() {
        return hash;
    }

    /**
     * Restores Term payload and C-variable metadata without resolving references.
     */
    public void setPersistentState(DataType type,
                                   Object value,
                                   int hash,
                                   int index,
                                   long nameId,
                                   long ruleId,
                                   boolean domini) {
        if (type == null) throw new NullPointerException("type");
        this.type = type;
        this.value = value;
        this.hash = hash;
        this.index = index;
        this.name = null;
        this.rule = null;
        this.nameId = index > 0 ? nameId : -1;
        this.ruleId = index > 0 ? ruleId : -1;
        this.domini = index > 0 && domini;
    }

    @Override
    public long getId() {
        return id;
    }

    @Override
    public void setId(long id) {
        this.id = id;
    }

    public IRule getRule(Mind mind) throws Exception {
        if (rule == null) {
            rule = mind.getRules().get(ruleId);
        }
        return rule;
    }

    public void setRule(IRule r) {
        this.rule = r;
        this.ruleId = r.getId();
    }

    public boolean isCVariable() {
        return index > 0;
    }

    @Override
    public boolean equalsTo(ITerm term) {
        return equalsTo((Term) term);
    }

    public String formatValue() {
        if (type == DataType.INTERVAL) {
            if (value instanceof Collection && ((Collection) value).size() == 2) {
                return ((Collection) value).toArray()[0].toString()
                        + ".."
                        + ((Collection) value).toArray()[1].toString();
            } else {
                return value.toString();
            }
        } else if (type == DataType.SET) {
            String s = "";
            for (Object a : ((Collection) value)) {
                if (!s.isEmpty()) {
                    s += ",";
                }
                s += a.toString();
            }
            return "[" + s + "]";
        } else if (type == DataType.BLOB) {
            String s = "#";
            for (byte x : ((byte[]) value)) {
                s += String.format("%02X", x & 0xFF);
            }
            return s;
        } else {
            return value.toString();
        }
    }

    @Override
    public String toString() {
        if (value != null) {
            if (isCVariable()) {
                switch (mind.getDebugLevel() & 0x00FF) {
                    case Enums.DEBUG_LEVEL_DEBUG:
                        return formatValue();
                    default:
                        try {
                            return getName(mind).toString();
                        } catch (Exception e) {
                            System.err.println(new Date());
                            e.printStackTrace(System.err);
                            return "";
                        }
                }
            } else if (type == DataType.DATE) {
                return Tools.formatDate((Date) value, timeZone());
            } else {
                return formatValue();
            }
        } else {
            return "";
        }
    }

    private List<ITerm> expandedSetMembers() throws Exception {
        return expandedSetMembers(null);
    }

    private List<ITerm> expandedSetMembers(Runnable chargeWork) throws Exception {
        if (mind != null) {
            return mind.getCalculator().expand(this, null, false, chargeWork);
        }
        List<ITerm> members = new ArrayList<>();
        if (value instanceof Collection) {
            for (Object member : (Collection) value) {
                if (chargeWork != null) chargeWork.run();
                members.add((ITerm) member);
            }
        }
        return members;
    }

    /**
     * Returns the semantic SET membership used by hash/equality, detached from
     * physical storage representation details.
     */
    public List<ITerm> semanticMembers() throws Exception {
        return new ArrayList<ITerm>(expandedSetMembers());
    }

    /** Resolve SET membership while charging the expansion work before materialization. */
    public List<ITerm> semanticMembers(Runnable work) throws Exception {
        return new ArrayList<ITerm>(expandedSetMembers(work));
    }

    @Override
    public int getHash() {
        return getHash(null);
    }

    public int getHash(Runnable chargeWork) {
        if (hash != 0 || value == null) {
            return hash;
        }

        int computed = 3;
        switch (type) {
            case PERIOD:
                long time = periodDuration(chargeWork);
                computed = 47 * computed + (int) (time ^ (time >>> 32));
                break;
            case INTERVAL:
            case TERM:
            case SET:
                return hashComposite(chargeWork);
            case DATE:
                long date = ((Date) value).getTime();
                computed = 47 * computed + (int) (date ^ (date >>> 32));
                break;
            case BLOB:
                if (chargeWork != null) chargePayload(scalarPayloadLength(), chargeWork);
                computed = Arrays.hashCode((byte[]) value);
                break;
            case STRING:
                if (chargeWork != null) chargePayload(scalarPayloadLength(), chargeWork);
                computed = value.hashCode();
                break;
            case NUMERIC:
                computed = Double.hashCode((Double) value);
        }
        hash = computed;
        return hash;
    }

    private int hashComposite(Runnable chargeWork) {
        Deque<CompositeHashFrame> pending = new ArrayDeque<>();
        pending.push(new CompositeHashFrame(this));
        while (true) {
            CompositeHashFrame frame = pending.peek();
            try {
                if (!frame.hasNext(chargeWork)) {
                    pending.pop();
                    int computed = frame.finish();
                    frame.term.hash = computed;
                    if (pending.isEmpty()) return computed;
                    pending.peek().fold(computed);
                    continue;
                }

                if (chargeWork != null) chargeWork.run();
                Term child = frame.nextChild();
                if (child.hash == 0 && child.value != null && child.isCompositeHash()) {
                    pending.push(new CompositeHashFrame(child));
                } else {
                    frame.fold(child.getHash(chargeWork));
                }
            } catch (Exception failure) {
                if (chargeWork != null && failure instanceof RuntimeException) {
                    throw (RuntimeException) failure;
                }
                // Recover at the nearest SET still using semantic membership.
                while (!pending.isEmpty() && !pending.peek().canFallBack()) {
                    pending.pop();
                }
                if (pending.isEmpty()) {
                    if (failure instanceof RuntimeException) throw (RuntimeException) failure;
                    throw new IllegalStateException(failure);
                }
                System.err.println(new Date());
                failure.printStackTrace(System.err);
                CompositeHashFrame fallback = pending.peek();
                fallback.rawMembers = true;
                fallback.members = null;
            }
        }
    }

    private boolean isCompositeHash() {
        return type == DataType.TERM || type == DataType.INTERVAL || type == DataType.SET;
    }

    private static final class CompositeHashFrame {
        final Term term;
        int next;
        int orderedHash = 3;
        long sum;
        Iterator<ITerm> members;
        boolean rawMembers;

        CompositeHashFrame(Term term) {
            this.term = term;
        }

        boolean hasNext(Runnable chargeWork) throws Exception {
            if (term.type != DataType.SET) {
                return next < (term.type == DataType.TERM ? 1 : 2);
            }
            if (members == null) {
                List<ITerm> source = rawMembers ? (List<ITerm>) term.value : term.expandedSetMembers(chargeWork);
                members = source.iterator();
            }
            return members.hasNext();
        }

        Term nextChild() {
            switch (term.type) {
                case SET: return (Term) members.next();
                case TERM: return (Term) term.value;
                default: return (Term) ((List<ITerm>) term.value).get(next++);
            }
        }

        void fold(int childHash) {
            if (term.type == DataType.SET) {
                sum += childHash;
            } else {
                orderedHash = 47 * orderedHash + childHash;
                if (term.type == DataType.TERM) next++;
            }
        }

        int finish() {
            return term.type == DataType.SET ? 47 * 3 + (int) (sum ^ (sum >>> 32)) : orderedHash;
        }

        boolean canFallBack() {
            return term.type == DataType.SET && !rawMembers;
        }
    }

    /**
     * Compares generated candidate values under the expansion allowance.
     * Scalar payload scans are reserved before invoking the JDK operations.
     */
    public boolean equalsTo(Term to, Runnable chargeWork) {
        Deque<EqualityFrame> pending = new ArrayDeque<>();
        pending.push(new EqualityFrame(this, to));
        while (true) {
            EqualityFrame frame = pending.peek();
            try {
                if (frame.result == null) {
                    frame.advance(pending, chargeWork);
                    continue;
                }
            } catch (Exception failure) {
                if (chargeWork != null && failure instanceof RuntimeException) throw (RuntimeException) failure;
                while (!pending.isEmpty() && !pending.peek().matchingSet) pending.pop();
                if (pending.isEmpty()) {
                    if (failure instanceof RuntimeException) throw (RuntimeException) failure;
                    throw new IllegalStateException(failure);
                }
                System.err.println(new Date());
                failure.printStackTrace(System.err);
                frame = pending.peek();
                frame.result = false;
            }

            pending.pop();
            if (pending.isEmpty()) return frame.result;
            pending.peek().accept(frame.result);
        }
    }

    private static final class EqualityFrame {
        final Term left;
        final Term right;
        Boolean result;
        boolean started;
        boolean matchingSet;
        int next;
        int candidate;
        List<ITerm> leftMembers;
        List<ITerm> rightMembers;
        boolean[] matched;

        EqualityFrame(Term left, Term right) {
            this.left = left;
            this.right = right;
        }

        void advance(Deque<EqualityFrame> pending, Runnable chargeWork) throws Exception {
            if (!started) {
                started = true;
                if (right == null || left.type != right.getType()
                        || left.getHash(chargeWork) != right.getHash(chargeWork)) {
                    result = false;
                    return;
                }
                switch (left.type) {
                    case SET:
                        matchingSet = true;
                        leftMembers = left.expandedSetMembers(chargeWork);
                        rightMembers = right.expandedSetMembers(chargeWork);
                        if (leftMembers.size() != rightMembers.size()) {
                            result = false;
                            return;
                        }
                        matched = new boolean[rightMembers.size()];
                        break;
                    case TERM:
                        if (chargeWork != null) chargeWork.run();
                        pending.push(new EqualityFrame((Term) left.value, (Term) right.value));
                        return;
                    case INTERVAL:
                        if (chargeWork != null) chargePayload(2, chargeWork);
                        break;
                    default:
                        result = left.equalsScalar(right, chargeWork);
                        return;
                }
            }

            if (matchingSet) {
                if (next == leftMembers.size()) {
                    result = true;
                    return;
                }
                while (candidate < matched.length) {
                    if (chargeWork != null) chargeWork.run();
                    int index = candidate++;
                    if (!matched[index]) {
                        pending.push(new EqualityFrame((Term) leftMembers.get(next), (Term) rightMembers.get(index)));
                        return;
                    }
                }
                result = false;
            } else if (next == 2) {
                result = true;
            } else {
                int index = next++;
                pending.push(new EqualityFrame((Term) ((List<ITerm>) left.value).get(index),
                        (Term) ((List<ITerm>) right.value).get(index)));
            }
        }

        void accept(boolean equal) {
            if (matchingSet) {
                if (equal) {
                    matched[candidate - 1] = true;
                    next++;
                    candidate = 0;
                }
            } else if (!equal || left.type == DataType.TERM) {
                result = equal;
            }
        }
    }

    private long periodDuration(Runnable chargeWork) {
        String period = (String) value;
        if (chargeWork != null) chargePayload(period.length(), chargeWork);
        return Tools.intervalToTime(period);
    }

    private int scalarPayloadLength() {
        return type == DataType.BLOB ? ((byte[]) value).length : ((String) value).length();
    }

    private static void chargePayload(int length, Runnable chargeWork) {
        for (int i = 0; i < length; i++) {
            chargeWork.run();
        }
    }

    @Override
    public boolean equalsTo(Term to) {
        return equalsTo(to, null);
    }

    private boolean equalsScalar(Term to, Runnable chargeWork) {
        if (chargeWork != null && (type == DataType.BLOB || type == DataType.STRING) && value != to.value) {
            int length = scalarPayloadLength();
            if (length == to.scalarPayloadLength()) chargePayload(length, chargeWork);
        }
        switch (type) {
            case BLOB:
                return Arrays.equals((byte[]) value, (byte[]) to.getValue());
            case PERIOD:
                return periodDuration(chargeWork) == to.periodDuration(chargeWork);
            default:
                return value.equals(to.getValue());
        }
    }

    @Override
    public int hashCode() {
        int hash = 3;
        hash = 47 * hash + (int) (id ^ (id >>> 32));
        return hash;
    }

    @Override
    public boolean equals(Object t) {
        return t != null && t instanceof Term && ((Term) t).getId() == id;
    }

    @Override
    public Object getValue() {
        return value;
    }

    public ITerm getName(Mind mind) throws Exception {
        if (name == null) {
            name = mind.getTerms().get(nameId);
        }
        return name;
    }

    public void setName(ITerm name) {
        this.name = name;
        this.nameId = name.getId();
    }

    public long getNameId() {
        return nameId;
    }

    public int getIndex() {
        return index;
    }

    public void setIndex(int index) {
        this.index = index;
    }


    @Override
    public int compareTo(Object oo) {
        if (oo instanceof Term) {
            Term o = (Term) oo;

            if (o == null || value == null || type != o.getType()) {
                return -2;
            } else if (isCVariable() && o.isCVariable()) {
                return Integer.valueOf(index).compareTo(o.getIndex());
            } else if ((type == DataType.INTERVAL || type == DataType.SET) && value instanceof Collection) {
                if (o.getValue() instanceof Collection) {
                    if (((Collection) value).size() != ((Collection) o.getValue()).size()) {
                        return -2;
                    } else {
                        int c = 0;
                        Object[] a = ((Collection) value).toArray();
                        Object[] b = ((Collection) o.getValue()).toArray();
                        for (int i = 0; i < a.length; ++i) {
                            c = ((Comparable) a[i]).compareTo(b[i]);
                            if (c != 0) {
                                break;
                            }
                        }
                        return c;
                    }
                } else {
                    return -2;
                }
            } else if (value instanceof Number && o.getValue() instanceof Number) {
                double diff = Math.abs(((Number) value).doubleValue() - ((Number) o.getValue()).doubleValue());
                if (diff < FLT_EPSILON) {
                    return 0;
                } else {
                    return ((Comparable) value).compareTo(o.getValue());
                }
            } else if (type == DataType.BLOB) {
                return compareBytes((byte[]) value, (byte[]) o.getValue());
            } else {
                return ((Comparable) value).compareTo(o.getValue());
            }
        } else {
            return Integer.valueOf(index).compareTo(((TVariable) oo).getIndex());
        }
    }

    private int compareBytes(byte[] a, byte[] b) {
        int length = Math.min(a.length, b.length);
        for (int i = 0; i < length; ++i) {
            if ((a[i] & 0xFF) != (b[i] & 0xFF)) {
                return (a[i] & 0xFF) - (b[i] & 0xFF);
            }
        }
        if (a.length == b.length) {
            return 0;
        } else {
            return a.length - b.length;
        }
    }

    @Override
    public boolean isEmpty() {
        return value == null;
    }

    public void clear() {
        value = null;
        hash = 0;
    }

    @Override
    public Mind getMind() {
        return mind;
    }

    @Override
    public Term setMind(Mind mind) {
        this.mind = mind;
        return this;
    }

    @Override
    public boolean isDeleted(IMind mind) {
        return ((Mind) mind).isUnitDeleted(this);
    }

    @Override
    public void setDeleted(boolean on, Mind mind) {
        mind.setUnitDeleted(this, on);
        if (on) {
            mind.unlinkCVar(this);
        }
    }

    @Override
    public UnitType getUnitType() {
        return UnitType.TERM;
    }

    @Override
    public long getMindId() {
        return mindId;
    }

    @Override
    public void setMindId(long mindId) {
        this.mindId = mindId;
    }

    public long getRuleId() {
        return ruleId;
    }

    public boolean isDomini() {
        return domini;
    }

    public void setDomini(boolean domini) {
        this.domini = domini;
    }

    public ITerm getParent(Mind mind) {
        ITerm t = mind.getCvarParents().get(this);
        if (t == null && mind.getNext() != null) {
            return getParent((Mind) mind.getNext());
        } else {
            return t;
        }
    }

    public void setParent(ITerm parent) {
        mind.getCvarParents().put(this, parent);
    }

    /**
     * Historical unscoped lookup. New inference code must select a child by
     * target Rule through {@link #getChild(Mind, long)}.
     */
    @Deprecated
    public ITerm getChild(Mind mind) {
        ITerm t = mind.getCvarChilds().get(this);
        if (t == null && mind.getNext() != null) {
            return getChild((Mind) mind.getNext());
        } else {
            return t;
        }
    }

    /** Return this C-variable's canonical projection for one target Rule. */
    public ITerm getChild(Mind mind, long targetRuleId) {
        return mind.getCVarChild(this, targetRuleId);
    }

    public void setChild(ITerm child) {
        mind.getCvarChilds().put(this, child);
    }

    @Override
    public boolean isLoaded() {
        return true;
    }

    @Override
    public Map<String, Object> createMap(IMind mind) throws Exception {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put("mind_id", mindId);
        map.put("deleted", isDeleted(mind));
        map.put("type", type.name());
        map.put("value", value);
        map.put("hash", hash);
        map.put("index", index);
        map.put("name_id", nameId);
        map.put("rule_id", ruleId);

        if (nameId != -1) {
            map.put("name", getName((Mind) mind).getValue());
        }
        if (ruleId != -1) {
            map.put("rule", getRule((Mind) mind).getOrigin());
        }

        return map;
    }

    @Override
    public Term applyMap(Map<String, Object> map) throws Exception {
        id = Long.parseLong(map.get("id") + "");
        mindId = Long.parseLong(map.get("mind_id") + "");
        boolean deleted = Boolean.parseBoolean(map.get("deleted") + "");
        if (deleted) {
            setDeleted(true, mind);
        }
        type = DataType.valueOf(map.get("type") + "");
        construct(map.get("value"));
        index = Integer.parseInt(map.get("index") + "");
        nameId = Long.parseLong(map.get("name_id") + "");
        ruleId = Long.parseLong(map.get("rule_id") + "");
        name = null;
        rule = null;

        return this;
    }

    public long getParentId(Mind mind) {
        if (getParent(mind) == null) {
            return -1;
        } else {
            return getParent(mind).getId();
        }
    }
}
