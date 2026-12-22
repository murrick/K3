"""Add read-only tracing immediately after ordinary production registration."""
import pathlib
import sys

file = pathlib.Path(sys.argv[1])
text = file.read_text()
needle = """                            d.setSolves(solve, mind);
                            if (logging) {
                                log.add(LogMode.STORAGE, "DB assumed record: " + d);"""
assert text.count(needle) == 1
trace = """                            d.setSolves(solve, mind);
                            Rule tracedRule = (Rule) d.getRule();
                            List<String> tracedDonors = new ArrayList<>();
                            for (ICause cause : d.getCauses(mind))
                                tracedDonors.add(((Cause) cause).getDonor().toString(mind));
                            List<String> tracedBindings = new ArrayList<>();
                            for (TValue binding : solve)
                                tracedBindings.add(binding.toString(mind));
                            int tracedBranch = -1;
                            for (int i = 0; i < tracedRule.getTree().size(); i++) {
                                if (tracedRule.getTree().get(i) == tree) tracedBranch = i;
                            }
                            System.out.println("REGISTER rule=#" + tracedRule.getId()
                                    + " branch=" + tracedBranch + " binding=" + tracedBindings
                                    + " donors=" + tracedDonors + " conclusion=" + d.toString(mind));
                            if (logging) {
                                log.add(LogMode.STORAGE, "DB assumed record: " + d);"""
file.write_text(text.replace(needle, trace))
