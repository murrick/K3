package org.kanger;
import org.kanger.interfaces.*;
import org.kanger.units.*;
public final class DonorEdgeProbe {
 public static void main(String[] args) throws Exception {
 for(String source:args){
  System.out.println("FIXTURE "+source);
  User u = new User(); Mind m=new Mind(u);u.setCurrentMind(m);
  try(TerminalSupportCapture trace=TerminalSupportCapture.begin(m)) {
   System.out.println("accepted="+m.compile(source,null,false));
   for(TerminalSupportCapture.Application a:trace.applicationSnapshot()){
    System.out.println("APPLICATION "+a.conclusion+" "+a.ruleOrigin);
    for(TerminalSupportCapture.Binding b:a.bindings)
     System.out.println("  BIND "+b.name+"="+b.rendering);
    for(TerminalSupportCapture.Support s:a.supports)System.out.println("  DONOR "+s.donor);
   }
   for(IRule r:m.getRules()) if(r.isGenerated()&&!r.isDeleted(m)){
    System.out.println("GENERATED "+((Rule)r).getDomain().toString(m)+" CAUSE="+r.getCauses().size());
    for(ICause c:r.getCauses())System.out.println("  CAUSE "+c.getRule(m).getOrigin()+" "+((org.kanger.primitives.Cause)c).getDonor().toString(m));
   }
  }
 }
 }
}
