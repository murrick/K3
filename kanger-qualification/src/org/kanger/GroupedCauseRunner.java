package org.kanger;

import java.util.*;
import org.kanger.compiler.Compiller;
import org.kanger.compiler.Parser;
import org.kanger.enums.QueryPass;
import org.kanger.enums.LibMode;
import org.kanger.units.Function;
import org.kanger.units.Operation;
import org.kanger.interfaces.*;
import org.kanger.units.Rule;

public final class GroupedCauseRunner {
    private static int checks;
    private static final String A="!@x a(x) -> p(x);", B="!@x b(x) -> p(x);";
    private static final String AB="!@x a(x) && b(x) -> p(x);", CD="!@x c(x) && d(x) -> p(x);";

    @SafeVarargs private static <T> Set<T> set(T... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    private static void require(boolean value,String what) {
        if (!value) throw new AssertionError(what);
        checks++;
    }

    private static Mind mind() throws Exception {
        User u=new User();
        Mind m=new Mind(u);
        u.setCurrentMind(m);
        return m;
    }

    private static Rule find(Mind mind,String pred) throws Exception {
        for (IRule r:mind.getRules())
            if (!r.isDeleted(mind)&&r.isGenerated()&&((Rule)r).getDomain().toString(mind).startsWith(pred))
                return (Rule)r;
        return null;
    }

    private static Set<Set<String>> groups(Mind mind, Rule r) throws Exception {
        Set<Set<String>> result=new HashSet<>();
        if(r==null) return result;
        for(ICause c:r.getCauses()) {
            require(c.getRule(mind)!=null && !c.getRule(mind).isDeleted(mind),"missing basis");
            Set<String> donors=new HashSet<>();
            for(IRule donor:c.getDonors(mind)) {
                require(donor!=null && !donor.isDeleted(mind),"missing donor from "+r.getOrigin());
                donors.add(donor.getOrigin());
            }
            result.add(donors);
        }
        require(result.size()==r.getCauses().size(),"extra duplicate groups");
        return result;
    }

    @SafeVarargs private static void expect(Mind m, Set<String>... expected) throws Exception {
        Rule p=find(m,"!p(");
        Set<Set<String>> actual=groups(m,p);
        require(actual.equals(new HashSet<>(Arrays.asList(expected))),"expected "+Arrays.toString(expected)+" got "+actual);
        require((p==null)==(expected.length==0),"unexpected p presence");
    }

    private static void load(Mind m, String expression) throws Exception {
        require(m.compile(expression,null,false),"compile rejected "+expression);
    }

    private static void command(Mind m,String expression) throws Exception {
        require(Boolean.TRUE.equals(m.query(expression,null,false)),"command rejected "+expression);
    }

    private static void collision() throws Exception {
        Mind m=mind();
        Compiller c=new Compiller(m);
        for(String s:new String[]{A,B,"!@x c(x) -> ~p(x);","!a(1);","!b(1);","!c(1);"})
            c.compileLine(Parser.parse(s.substring(1),1),true,s,false,new LinkedList<ITerm>());
        m.setQueryPass(QueryPass.CHECK);
        m.link(null,false);
        require(m.analyze(null,false),"expected native collision");
        expect(m,set("!a(1);"),set("!b(1);"));
        require(groups(m,find(m,"?p(")).equals(set(set("!c(1);"))),"negative production");
    }

    private static void persistence() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("grouped-cause-dumb2-");
        User user = new User();
        user.setDatabaseDir(dir.toString() + java.io.File.separator);
        org.kanger.storage.dumb2.DB db = new org.kanger.storage.dumb2.DB();
        db.init(user);
        Mind m = new Mind(user);
        user.setCurrentMind(m);
        m = (Mind) m.useStorage("grouped");
        user.setCurrentMind(m);
        try {
            load(m, "!@a $u rel(a,u); !@v rel(1,v) && gate(1) -> hit(v);"
                    + " !@v rel(2,v) && gate(2) -> hit(v);"
                    + " !gate(1); !gate(2); !@v hit(v) -> out(v);"
                    + A + B + "!a(1); !b(1);");
            persistentChain(m);
            long pId = find(m, "!p(").getId();
            m = (Mind) m.closeStorage();
            user.setCurrentMind(m);
            m = (Mind) m.useStorage("grouped");
            user.setCurrentMind(m);
            persistentChain(m);
            expect(m,set("!a(1);"),set("!b(1);"));
            require(find(m,"!p(").getId()==pId,"p id changed after reopen");
            command(m,"-gate(1);");
            require(count(m,"!hit(")==1 && count(m,"!out(")==1,"dependent retraction did not cascade");
            command(m,"!gate(1);");
            persistentChain(m);
            command(m,"-rule(0);");
            require(count(m,"!hit(")==0 && count(m,"!out(")==0,"quantified donor retraction did not cascade");

        } finally {
            if (m.isStorageUsed()) user.setCurrentMind(m.closeStorage());
        }
    }

    private static long count(Mind mind, String prefix) throws Exception {
        long count = 0;
        for (IRule r : mind.getRules())
            if (!r.isDeleted(mind) && r.isGenerated() && ((Rule)r).getDomain().toString(mind).startsWith(prefix)) count++;
        return count;
    }

    private static void persistentChain(Mind mind) throws Exception {
        require(count(mind,"!hit(")==2 && count(mind,"!out(")==2,"missing instantiated chain");
        for (IRule r:mind.getRules()) if (!r.isDeleted(mind)&&r.isGenerated()
                && ((Rule)r).getDomain().toString(mind).startsWith("!hit(")) {
            Set<Set<String>> expected=groups(mind,(Rule)r);
            require(expected.equals(set(set("!@a $u rel(a,u);","!gate(1);")))
                    || expected.equals(set(set("!@a $u rel(a,u);","!gate(2);"))),"wrong mixed group: "+expected);
        }
    }

    private static void define(Mind mind, String name, double value) throws Exception {
        Operation op = new Operation(LibMode.FUNCTION, name, 1, (IReactor<Function>) fn -> {
            Mind context = fn.getMind();
            ITerm expected = context.getTerms().add(value);
            IArgument result = fn.getArguments().get(fn.getRange());
            if (result.isEmpty(context)) return fn.setParameter(fn.getRange(), expected) ? 1 : 0;
            return result.getValue(context).getId() == expected.getId() ? 2 : 0;
        });
        op.getParams().add("x");
        op.getParams().add(name);
        op.getScripts().add(name + " = " + value + ";");
        mind.getLibrary().add(op);
    }

    private static void guards() throws Exception {
        Mind m=mind();
        define(m,"f",1);
        define(m,"g",1);
        load(m,"!@x ((r(x) && f(x) = 1) || (r(x) && g(x) = 1)) -> p(1); !r(1);");
        expect(m,set("!r(1);"));

        m=mind();
        define(m,"f",1);
        command(m,"!@x source(x) -> output(f(x));");
        command(m,"!source(1);");
        require(find(m,"!output(1.0)")!=null,"missing initial UDF product");
        define(m,"f",2);
        require(find(m,"!output(1.0)")!=null,"unexpected eager UDF recomputation");
        command(m,"?");
        require(find(m,"!output(1.0)")==null,"stale UDF product after CHECK");
        require(Boolean.TRUE.equals(m.query("?output(2);",null,false)),"new UDF query result");
        require(m.query("?output(1);",null,false)==null,"old UDF query result");
    }

    public static void main(String[] args) throws Exception {
        for (boolean reverse:new boolean[]{false,true}) for (boolean facts:new boolean[]{false,true}) {
            Mind m=mind();
            load(m,(reverse?B+A:A+B)+(facts?"!b(1); !a(1);":"!a(1); !b(1);"));
            expect(m,set("!a(1);"),set("!b(1);"));
            m=mind();
            load(m,(reverse?CD+AB:AB+CD)+(facts?"!d(1); !c(1); !b(1); !a(1);":"!a(1); !b(1); !c(1); !d(1);"));
            expect(m,set("!a(1);","!b(1);"),set("!c(1);","!d(1);"));
        }
        collision();
        Mind m=mind();
        load(m,AB+"!a(1); !b(1);");
        expect(m,set("!a(1);","!b(1);"));
        m=mind();
        load(m,"!@x @y a(x,y) -> p(x); !a(1,2); !a(1,3);");
        expect(m,set("!a(1,2);"),set("!a(1,3);"));
        m=mind();
        load(m,"!@x @y a(x,y) && b(x,y) -> p(x); !a(1,2); !b(1,2); !a(1,3); !b(1,3);");
        expect(m,set("!a(1,2);","!b(1,2);"),set("!a(1,3);","!b(1,3);"));
        command(m,"-a(1,2);");
        expect(m,set("!a(1,3);","!b(1,3);"));
        command(m,"-b(1,3);");
        expect(m);
        command(m,"!a(1,2);");
        expect(m,set("!a(1,2);","!b(1,2);"));
        m=mind();
        load(m,A+B+"!a(1);");
        long canonical=find(m,"!p(").getId();
        command(m,"!b(1);");
        expect(m,set("!a(1);"),set("!b(1);"));
        require(find(m,"!p(").getId()==canonical,"canonical result duplicated");
        for (int i=0;i<3;i++) {
            command(m,"?");
            expect(m,set("!a(1);"),set("!b(1);"));
        }
        command(m,"-a(1);");
        expect(m,set("!b(1);"));
        command(m,"-b(1);");
        expect(m);
        command(m,"!a(1);");
        expect(m,set("!a(1);"));
        Mind rollback=new Mind(m);
        ((User)m.getUser()).setCurrentMind(rollback);
        command(rollback,"!b(1);");
        expect(rollback,set("!a(1);"),set("!b(1);"));
        m.release(rollback);
        ((User)m.getUser()).setCurrentMind(m);
        expect(m,set("!a(1);"));
        Mind commit=new Mind(m);
        ((User)m.getUser()).setCurrentMind(commit);
        command(commit,"!b(1);");
        require(m.commit(commit),"commit failed");
        ((User)m.getUser()).setCurrentMind(m);
        expect(m,set("!a(1);"),set("!b(1);"));
        m=mind();
        load(m,"!@a $u rel(a,u); !@v rel(1,v) -> hit(v); !@v hit(v) -> out(v);");
        Rule hit=find(m,"!hit("), out=find(m,"!out(");
        require(hit!=null&&out!=null,"missing dependent chain");
        hit.packCauses(m);
        out.packCauses(m);
        require(groups(m,hit).equals(set(set("!@a $u rel(a,u);"))),"quantified donor");
        require(groups(m,out).equals(set(set(hit.getOrigin()))),"dependent intermediate");
        require(ContextProofProjection.solution(m,out).causes.get(0).causes.size()==1,"missing projected chain");
        m=mind();
        load(m,"!a(1) -> p(2); !a(1);");
        require(groups(m,find(m,"!p(")).equals(set(set("!a(1);"))),"ground donor");
        m=mind();
        load(m,"!@x (r(x,2) || r(1,x)) -> p(1); !r(1,2);");
        expect(m,set("!r(1,2);"));
        m=mind();
        load(m,"!@x seed(x) -> p(x); !@x p(x) -> q(x); !@x q(x) -> p(x); !seed(1);");
        require(find(m,"!p(")!=null && find(m,"!q(")!=null,"cyclic fixture");
        require(ContextProofProjection.solution(m,find(m,"!p(")).causes.size()==2,"cycle projection");
        command(m,"-seed(1);");
        require(find(m,"!p(")==null && find(m,"!q(")==null,"cycle survived its last external donor");
        guards();
        persistence();
        System.out.println("GROUPED_CAUSE_PASS checks="+checks);
    }
}
