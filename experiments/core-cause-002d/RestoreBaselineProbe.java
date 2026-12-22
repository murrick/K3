package org.kanger;
import org.kanger.interfaces.*;
import org.kanger.units.Rule;
public final class RestoreBaselineProbe {
 public static void main(String[] args) throws Exception {
    User u=new User(); u.setDatabaseDir(java.nio.file.Files.createTempDirectory("cause-baseline-").toString()+"/");
    new org.kanger.storage.dumb2.DB().init(u);
    Mind m=new Mind(u);u.setCurrentMind(m);
    m=(Mind)m.useStorage("grouped");u.setCurrentMind(m);
    System.out.println("compile="+m.compile("!@a $u rel(a,u); !@v rel(1,v) && gate(1) -> hit(v);"
        +" !@v rel(2,v) && gate(2) -> hit(v); !gate(1); !gate(2); !@v hit(v) -> out(v);",null,false));
    m=(Mind)m.closeStorage();u.setCurrentMind(m);
    m=(Mind)m.useStorage("grouped");u.setCurrentMind(m);
    for(String query:new String[]{"-gate(1);","!gate(1);","-rule(0);","!@a $u rel(a,u);"}) {
      System.out.println(query+" "+m.query(query,null,false));
      for(IRule r:m.getRules())
        if(r.isGenerated()&&!r.isDeleted(m))
          System.out.println("id="+r.getId()+" origin="+r.getOrigin()+" domain="+((Rule)r).getDomain().toString(m));
    }
 }
}
