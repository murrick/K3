"""Trace only the already accepted partial application in the witness fixture."""
import pathlib
import sys

file = pathlib.Path(sys.argv[1])
text = file.read_text()
needle = """                head.setProduced(mind);
                head.setSolves(solve, mind);
                produced = true;"""
assert text.count(needle) == 1
trace = """
                for (PartialLinkSubstitution.Match support : application.supports) {
                    Rule donor = support.donor;
                    Domain domain = donor.getDomain();
                    if (!"rel".equals(domain.getPredicate(mind).getName(mind))) continue;
                    Solve raw = new Solve(domain.getPredicate(mind), domain.isAntc(), domain.getArguments());
                    Solve base = new Solve(domain.getPredicate(mind), domain.isAntc(), domain.getArguments().convertBase(mind));
                    Domain premise = null;
                    for (Domain literal : tree)
                        if (literal.getPredicateId() == domain.getPredicateId()) premise = literal;
                    ArgumentsList groundArgs = new ArgumentsList();
                    groundArgs.add(new org.kanger.primitives.Argument(premise.get(0).getValue(mind)));
                    groundArgs.add(new org.kanger.primitives.Argument(stamp.get(0)));
                    Solve ground = new Solve(domain.getPredicate(mind), domain.isAntc(), groundArgs);
                    System.out.println("TRACE ACTUAL #" + donor.getId() + " stored=" + donor.isStored()
                            + " rule-ref=" + (mind.getRules().get(donor.getId()) != null));
                    for (Solve representation : java.util.Arrays.asList(raw, base, ground)) {
                        Cause trial = new Cause();
                        trial.setPersistentState(head.getRuleId(), representation);
                        IRule resolvedDonor = trial.getDonor(mind);
                        System.out.println("TRACE SOLVE " + representation.toString(mind)
                                + " resolved=" + (resolvedDonor == null ? "null" : resolvedDonor.getId()));
                        Rule detached = ((Rule) head.getRule()).copyInferenceView(mind);
                        detached.getCauses().clear();
                        detached.getCauses().add(trial);
                        detached.packCauses(mind);
                        System.out.println("TRACE CLEANUP edges-after=" + detached.getCauses().size());
                    }
                }
"""
file.write_text(text.replace(needle, needle + trace))
