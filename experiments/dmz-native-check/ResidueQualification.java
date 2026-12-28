package org.kanger;

import java.util.LinkedHashSet;
import org.kanger.NativeOpinionPass.Fact;

/** Observe generated records on a live D floor without transporting their Cause. */
public final class ResidueQualification {
    public static void main(String[] args) throws Exception {
        String an = "!@x q(x) -> s(x); !@x s(x) -> u(x); !@x (c(x) && g(x)) -> ~s(x);";
        try (var pass = new NativeOpinionPass(new NativeOpinionPass.Space(an, ""),
                new NativeOpinionPass.Vocabulary(), System.out)) {
            pass.child(pass.base, d -> {
                var opening = pass.parseOpinion(d, "!q(1);");
                var started = pass.check(d, opening);
                if (!started.status().equals("ACCEPT") || started.next().size() != 3)
                    throw new AssertionError(started);
                pass.child(d, later -> {
                    var input = new LinkedHashSet<>(started.next());
                    input.addAll(pass.parseOpinion(later, "!c(1); !g(1);"));
                    pass.child(later, work -> {
                        var result = pass.check(work, input);
                        if (!result.status().equals("SEPARATED")) throw new AssertionError(result);
                        Fact u = result.residue().candidates().stream()
                                .filter(fact -> fact.source().equals("!u(1.0);")).findFirst().orElseThrow();
                        int included = 0;
                        var row = result.rows().stream().filter(r -> r.first().root().source().equals("!s(1.0);")).findFirst().orElseThrow();
                        for (var choice : java.util.List.of(row.first(), row.second())) {
                            var selected = new LinkedHashSet<>(result.residue().common());
                            selected.addAll(choice.members());
                            var residue = result.residue().distribute(selected, System.out);
                            System.out.println("LIVE-T3 " + choice.root() + " " + residue);
                            if (residue.contains(u)) included++;
                        }
                        if (included != 1) throw new AssertionError("live T3 u included in " + included);
                    });
                });
            });
        }
        System.out.println("LIVE-T3 PASS");
    }
}
