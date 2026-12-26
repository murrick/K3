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

package org.kanger;
import org.kanger.enums.QueryPass;
import org.kanger.primitives.ArgumentsList;

import org.kanger.factory.RuleFactory;

import org.kanger.enums.ArgumentType;
import org.kanger.enums.DataType;
import org.kanger.enums.Enums;
import org.kanger.enums.LogMode;
import org.kanger.exception.RuntimeErrorException;
import org.kanger.interfaces.*;
import org.kanger.primitives.Cause;
import org.kanger.primitives.Hypothesis;
import org.kanger.primitives.Solve;
import org.kanger.primitives.TVariableSet;
import org.kanger.stores.LogStore;
import org.kanger.units.*;

import java.util.*;

/**
 * Исполнитель насыщения и оркестратор неподвижной точки KANGER для одного
 * {@link Mind}.
 *
 * <p><strong>Роль и владение.</strong> Каждый {@code Mind} создаёт собственный
 * {@code Linker}; экземпляр хранит ссылку на этот runtime-контекст и его
 * {@link LogStore}. Linker не владеет каноническими Rule, TValue, FValue или
 * Hypothesis и не является самостоятельной транзакцией. Он координирует их
 * фабрики, transient solve-state, вычисления и материализацию внутри уже
 * зарезервированного вызывающей стороной Mind.</p>
 *
 * <p><strong>Граница одного запуска.</strong> {@link #link(Rule, boolean)}
 * очищает query-local used/excluded/calculated/flood state, canonical
 * {@code ruleSolves}, производный tuple-index и статистику. Ускорители
 * {@code solveIndex}, {@code indexedSolveCounts}, {@code unarySolveKeys} и
 * {@code indexedSolves} содержат только ссылки на существующие {@link TSolve}
 * текущего запуска; они не являются semantic authority и не переживают новый
 * {@code link()}.</p>
 *
 * <p><strong>Активный Rule-set.</strong> Полное насыщение обходит все видимые
 * неудалённые Rule. Rule-scoped запуск начинает с переданного правила и
 * расширяет множество opposite-polarity native candidates, уже used Rules и
 * новых generated Rules текущей границы. Candidate indexes сокращают число
 * проверок, но итоговое сопоставление, hydration и semantic validation остаются
 * в Linker и Rule/Domain.</p>
 *
 * <p><strong>Порядок прохода.</strong> Каждый saturation pass дважды обходит
 * один и тот же Rule-set: сначала в строгом порядке убывания полного
 * {@code long Rule id}, затем в строгом порядке возрастания. Первый проход
 * распространяет факты в исторически установленном направлении, второй
 * замыкает обратные зависимости. Этот порядок является наблюдаемым инвариантом
 * алгоритма и не эквивалентен произвольной итерации {@link HashSet}.</p>
 *
 * <p><strong>Неподвижная точка.</strong> В начале каждого pass Linker сбрасывает
 * continuation signals {@code RuleFactory}, {@code TValueFactory},
 * {@code FValueFactory}, temporary hypothesis и final hypothesis. Следующий
 * pass выполняется только если хотя бы один из этих владельцев сообщил о
 * пережившем операцию эффекте. Signal не является самостоятельным результатом:
 * speculative mutation, откатанная локальным checkpoint, не должна оставлять
 * ложное требование продолжения.</p>
 *
 * <p><strong>Unification и checkpoints.</strong> {@code linkDomains()} для
 * каждого opposite-polarity candidate открывает парные локальные checkpoints
 * TValue/FValue. Новая подстановка или surviving ground used-state завершает
 * их commit; discarded substitutable/no-op match и failed candidate завершают
 * release. Вся пара должна быть закрыта в том же candidate-operation frame:
 * незакрытая рамка меняет смысл последующих nested commit/release и поэтому
 * является lifecycle defect, а не только retention.</p>
 *
 * <p><strong>Подстановки и совместимость.</strong> Переменные вращаются от
 * старших к младшим по их установленному порядку, а {@code isValidFor()}
 * проверяет совместимость текущей частичной подстановки с уже известными
 * {@code TSolve}. Это query-local join/filter; tuple-index ускоряет lookup, но
 * не создаёт решений и не отменяет каноническую проверку значений.</p>
 *
 * <p><strong>Побочные эффекты.</strong> Во время прохода Linker может создать
 * TValue/FValue, отметить Domain и Rule used/calculated/excluded, накопить
 * {@link Cause}, добавить TSolve, temporary/final hypotheses и classified
 * produced Domains. {@code linkDatabase()} выполняет retained legacy
 * branch-closure и только помечает materialization candidates;
 * {@code updateDatabase()} после завершения Rule-rotation применяет stamp,
 * довычисляет необходимые Function values и создаёт canonical stored Rule через
 * Domain/RuleFactory. Такое разделение препятствует изменению Rule-set внутри
 * незавершённого branch traversal.</p>
 *
 * <p><strong>Functions и system predicates.</strong> {@code calcFunctions()}
 * передаёт calculable occurrences в принадлежащий Mind {@code Calculator};
 * {@code checkSystem()} вычисляет algorithmic predicates, управляет calculated
 * marks и публикует полные transient solves. Linker не определяет binding mode
 * Function/UDF и не владеет canonical FValue identity — эти контракты остаются
 * у соответствующих фабрик и Calculator.</p>
 *
 * <p><strong>Ошибки и flood control.</strong> Ошибки одной terminal branch,
 * возникшие внутри domain/function/database evaluation, диагностируются в
 * {@code stderr} и делают результат этой branch ложным; владельцы локальных
 * checkpoints обязаны оставить state согласованным до выхода с исключением.
 * Превышение flood limit при вращении переменных выбрасывает
 * {@link RuntimeErrorException} наружу и не является частичным логическим
 * ответом.</p>
 *
 * <p><strong>Persistence и cleanup.</strong> Linker напрямую не открывает и не
 * обновляет storage. Durable publication проходит через factory/Domain paths,
 * а физический pack/cleanup выполняется владельцами Mind и фабрик. Сам Linker
 * сохраняет только runtime statistics и query-local acceleration structures,
 * которые переинициализируются на следующем запуске.</p>
 *
 * <p><strong>Concurrency и caller obligations.</strong> Mutable counters,
 * indexes, current substitutions и связанные Mind stores не делают Linker
 * independently thread-safe. Публичный query/transaction protocol должен
 * сериализовать работу через reservation/locking Mind и не вызывать один
 * экземпляр Linker конкурентно. Вызывающий код не должен менять Rule-set,
 * factory checkpoints или query-local solve maps во время насыщения и не должен
 * трактовать acceleration metadata либо statistics как часть логического
 * результата.</p>
 *
 * <p><strong>Замороженные границы.</strong> Исторический control flow
 * {@code linkDatabase()} и compatibility join {@code isValidFor()} являются
 * semantic kernels. Их переименование, декомпозиция или оптимизация допустимы
 * только после отдельного equivalence proof и regression gate; архитектурный
 * Javadoc сам по себе не разрешает такой рефакторинг.</p>
 *
 * @see Mind
 * @see Rule
 * @see Domain
 * @see TValue
 * @see FValue
 * @see LinkerStatistics
 */
public class Linker {

    private final transient Mind mind;
    private final LogStore log;

    private int solvedPasses = 0;
    private int dumpedPasses = 0;
    private int skippedPasses = 0;
    private final LinkerStatistics statistics = new LinkerStatistics();
    private int currentPass = 0;
    private final List<List<TValue>> pendingSetSolves = new ArrayList<>();

    /**
     * Query-local tuple index used only while Linker rotates substitutions.
     * TSolve is already transient execution state; the index stores references
     * to those existing tuples and is cleared at the start of every link().
     */
    private final Map<TVariableSet, Map<Long, Map<Long, List<TSolve>>>> solveIndex = new HashMap<>();
    private final Map<TVariableSet, Integer> indexedSolveCounts = new HashMap<>();
    private final Set<TVariableSet> unarySolveKeys = new HashSet<>();
    private final Set<TSolve> indexedSolves = Collections.newSetFromMap(
            new IdentityHashMap<TSolve, Boolean>());

    /**
     * Создаёт per-Mind исполнитель насыщения.
     *
     * <p>Экземпляр заимствует Mind и его LogStore, но не приобретает
     * самостоятельного transaction или storage ownership. Caller не должен
     * передавать один Linker другому Mind или запускать его конкурентно.</p>
     *
     * @param mind активный runtime-контекст, чьи фабрики и query-local stores
     *             используются во всех последующих вызовах
     */
    public Linker(Mind mind) {
        this.mind = mind;
        this.log = mind.getLog();
    }

    static int compareRuleIdsDescending(IRule left, IRule right) {
        return Long.compare(right.getId(), left.getId());
    }

    static int compareRuleIdsAscending(IRule left, IRule right) {
        return Long.compare(left.getId(), right.getId());
    }

    /**
     * Возвращает отделённый снимок диагностических счётчиков последнего
     * запуска Linker.
     *
     * <p>Снимок не является частью логического ответа, не владеет runtime
     * объектами Mind и не изменяется следующими проходами. Значения пригодны
     * для profiling/qualification, но не для управления семантикой запроса.</p>
     *
     * @return независимый snapshot текущей статистики
     */
    public LinkerStatistics snapshotStatistics() {
        return statistics.snapshot();
    }

    private void clearSolveIndex() {
        lastSolveVersion = Long.MIN_VALUE;
        solveIndex.clear();
        indexedSolveCounts.clear();
        unarySolveKeys.clear();
        indexedSolves.clear();
    }

    private void indexSolve(TSolve solve) throws Exception {
        if (solve == null || !indexedSolves.add(solve)) {
            return;
        }

        TVariableSet key = new TVariableSet(solve, mind);
        if (solve.size() == 1) {
            unarySolveKeys.add(key);
        }

        Map<Long, Map<Long, List<TSolve>>> byVariable = solveIndex.get(key);
        if (byVariable == null) {
            byVariable = new HashMap<>();
            solveIndex.put(key, byVariable);
        }

        for (TValue value : solve.getSolve()) {
            long variableId = value.getTVarId();
            Map<Long, List<TSolve>> byValue = byVariable.get(variableId);
            if (byValue == null) {
                byValue = new HashMap<>();
                byVariable.put(variableId, byValue);
            }

            List<TSolve> candidates = byValue.get(value.getId());
            if (candidates == null) {
                candidates = new ArrayList<>();
                byValue.put(value.getId(), candidates);
            }
            candidates.add(solve);
        }
    }

    private static final ThreadLocal<long[]> solveScanProfile = new ThreadLocal<>();

    /** Diagnostic counters only: calls, groups, new list slots, unchanged calls, completed calls. */
    public static long[] experimentalSolveScanProfile() {
        long[] counts = solveScanProfile.get();
        return counts == null ? new long[5] : counts.clone();
    }

    private long lastSolveVersion = Long.MIN_VALUE;

    private void synchronizeSolveIndex() throws Exception {
        long version = mind.ruleSolvesVersion();
        if (org.kanger.OptimizationOptions.enabled(mind, "versionedSolveSync")
                && !mind.ruleSolvesExposed() && version == lastSolveVersion) {
            if (Boolean.getBoolean("kanger.experiment.verifySolveSync")) {
                Map<TVariableSet, Integer> before = new HashMap<>(indexedSolveCounts);
                int indexedBefore = indexedSolves.size();
                synchronizeSolveIndexReference();
                if (!before.equals(indexedSolveCounts) || indexedBefore != indexedSolves.size())
                    throw new AssertionError("Reference sync changed index during proposed skip");
            }
            return;
        }
        synchronizeSolveIndexReference();
        lastSolveVersion = version;
    }

    private void synchronizeSolveIndexReference() throws Exception {
        long[] counts = null;
        if (Boolean.getBoolean("kanger.experiment.profileSolveScans")) {
            counts = solveScanProfile.get();
            if (counts == null) { counts = new long[5]; solveScanProfile.set(counts); }
            counts[0]++;
        }
        long added = 0;
        for (Map.Entry<TVariableSet, List<TSolve>> entry : mind.ruleSolvesInternal().entrySet()) {
            if (counts != null) counts[1]++;
            int indexed = indexedSolveCounts.containsKey(entry.getKey())
                    ? indexedSolveCounts.get(entry.getKey()) : 0;
            List<TSolve> solves = entry.getValue();
            for (int i = indexed; i < solves.size(); ++i) {
                if (counts != null) { counts[2]++; added++; }
                indexSolve(solves.get(i));
            }
            indexedSolveCounts.put(entry.getKey(), solves.size());
        }
        if (counts != null) { counts[4]++; if (added == 0) counts[3]++; }
    }

    private List<TSolve> getSolveCandidates(TVariableSet key,
                                            TVariable variable,
                                            TValue value) {
        if (value == null) {
            return Collections.emptyList();
        }
        Map<Long, Map<Long, List<TSolve>>> byVariable = solveIndex.get(key);
        if (byVariable == null) {
            return Collections.emptyList();
        }
        Map<Long, List<TSolve>> byValue = byVariable.get(variable.getId());
        if (byValue == null) {
            return Collections.emptyList();
        }
        List<TSolve> candidates = byValue.get(value.getId());
        return candidates == null ? Collections.<TSolve>emptyList() : candidates;
    }

    private static final class DeferredSolveCandidate {
        private final long operationId;
        private final Object[] substitution;

        private DeferredSolveCandidate(long operationId, Object[] substitution) {
            this.operationId = operationId;
            this.substitution = substitution;
        }
    }

    private static final class DomainKey {
        private final long predicateId;
        private final boolean antc;

        private DomainKey(long predicateId, boolean antc) {
            this.predicateId = predicateId;
            this.antc = antc;
        }

        @Override
        public boolean equals(Object value) {
            if (this == value) {
                return true;
            }
            if (!(value instanceof DomainKey)) {
                return false;
            }
            DomainKey other = (DomainKey) value;
            return predicateId == other.predicateId && antc == other.antc;
        }

        @Override
        public int hashCode() {
            int result = Long.valueOf(predicateId).hashCode();
            return 31 * result + (antc ? 1 : 0);
        }
    }

    private Map<DomainKey, List<IRule>> buildDomainIndex(Collection<IRule> ruleList) throws Exception {
        Map<DomainKey, List<IRule>> index = new HashMap<>();
        for (IRule candidate : ruleList) {
            Set<DomainKey> indexedKeys = new HashSet<>();
            for (List<Domain> branch : ((Rule) candidate).getTree()) {
                for (Domain domain : branch) {
                    DomainKey key = new DomainKey(domain.getPredicateId(), domain.isAntc());
                    if (indexedKeys.add(key)) {
                        List<IRule> bucket = index.get(key);
                        if (bucket == null) {
                            bucket = new ArrayList<>();
                            index.put(key, bucket);
                        }
                        bucket.add(candidate);
                    }
                }
            }
        }
        return index;
    }

    private Collection<IRule> selectDomainCandidates(List<Domain> tree,
                                                       Map<DomainKey, List<IRule>> index) throws Exception {
        if (tree.size() != 1) {
            return Collections.emptyList();
        }
        Domain slave = tree.get(0);
        List<IRule> candidates = index.get(
                new DomainKey(slave.getPredicateId(), !slave.isAntc()));
        if (candidates == null || candidates.isEmpty()) {
            return Collections.emptyList();
        }

        List<IRule> resolved = mind.getRules().findByResolvedDomain(
                slave, !slave.isAntc());
        if (resolved.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> allowedIds = new HashSet<>();
        for (IRule candidate : resolved) {
            allowedIds.add(candidate.getId());
        }
        List<IRule> filtered = new ArrayList<>();
        for (IRule candidate : candidates) {
            if (allowedIds.contains(candidate.getId())) {
                filtered.add(candidate);
            }
        }
        return filtered;
    }

    private void addOppositeNatives(Set<IRule> ruleSet,
                                    IRule source,
                                    Set<DomainKey> expanded,
                                    boolean positional) throws Exception {
        for (List<Domain> branch : ((Rule) source).getTree()) {
            for (Domain domain : branch) {
                DomainKey candidateKey = new DomainKey(
                        domain.getPredicateId(), !domain.isAntc());
                if (expanded.add(candidateKey)) {
                    if (positional) {
                        ruleSet.addAll(mind.getRules().findByDomain(
                                domain, candidateKey.antc));
                    } else {
                        ruleSet.addAll(mind.getRules().findByDomain(
                                candidateKey.predicateId, candidateKey.antc));
                    }
                }
            }
        }
    }

    /**
     * An assertion can enable a clause whose other donors have never been
     * used in this invocation. Follow opposite literals through every reached
     * rule. Positional filtering belongs to matching, after rotation.
     */
    private void expandAssertionRules(Set<IRule> rules, Set<IRule> frontier) throws Exception {
        Set<DomainKey> expanded = new HashSet<>();
        rules.addAll(frontier);
        Deque<IRule> pending = new ArrayDeque<>(frontier);
        frontier.clear();
        while (!pending.isEmpty()) {
            IRule source = pending.removeFirst();
            for (List<Domain> branch : ((Rule) source).getTree()) {
                for (Domain literal : branch) {
                    DomainKey opposite = new DomainKey(literal.getPredicateId(), !literal.isAntc());
                    if (expanded.add(opposite)) {
                        for (IRule candidate : mind.getRules().findByDomain(opposite.predicateId, opposite.antc)) {
                            if (rules.add(candidate)) pending.addLast(candidate);
                        }
                    }
                }
            }
        }
    }

    /**
     * Выполняет насыщение принадлежащего экземпляру Mind до неподвижной точки.
     *
     * <p>Перед первым pass очищаются query-local used/excluded/calculated,
     * flood, TSolve-index и statistics state. При {@code rule == null}
     * обходятся все видимые неудалённые Rule. Ненулевой seed ограничивает
     * начальный набор переданным Rule и транзитивно добавляемыми
     * opposite-polarity, already-used и новыми generated кандидатами.</p>
     *
     * <p>Метод координирует Rule/TValue/FValue actions, функции, системные
     * предикаты, hypotheses и отложенную materialization. Он не открывает
     * отдельную пользовательскую транзакцию: caller обязан вызвать его внутри
     * корректно зарезервированного Mind workflow. Исключение, включая flood
     * control, не означает частичный логический результат.</p>
     *
     * @param rule seed Rule для локализованного насыщения или {@code null}
     *             для полного видимого Rule-set
     * @param logging {@code true}, если pass/timing и semantic events должны
     *                публиковаться в LogStore Mind
     * @throws Exception при ошибке unification, вычисления, materialization
     *                   или превышении flood limit
     */
    // Alongside the native exclusion stamp, retain the Rule that actually closed it.
    private final Map<Domain, Map<ArgumentsList, Set<Long>>> exclusionDonors = new HashMap<>();
    private final Map<Domain, Set<Cause>> concreteExclusionCauses = new HashMap<>();
    private final Map<Domain, Set<PartialLinkSubstitution.Match>> partialExclusions = new HashMap<>();
    // Activation belongs to this Linker invocation. Only the ordinary rotation
    // and classification of the receiving rule can establish a consequence.
    private final Set<Domain> scopedDemands = new HashSet<>();
    private boolean scopedDemandChanged;
    private final Map<Rule, List<Rule>> partiallyClosedBranches = new LinkedHashMap<>();

    Map<Rule, List<Rule>> partiallyClosedBranches() {
        return partiallyClosedBranches;
    }

    public void link(Rule rule, boolean logging) throws Exception {
        partialExclusions.clear();
        concreteExclusionCauses.clear();
        exclusionDonors.clear();
        scopedDemands.clear();
        partiallyClosedBranches.clear();

        mind.getExcludedDomains().clear();
        mind.getUsedDomains().clear();
        mind.getCalculatedDomains().clear();
        mind.getUsedRules().clear();
        mind.getFloodControl().clear();

        mind.ruleSolvesInternal().clear(); // clearSolveIndex resets this invocation's version baseline.
        pendingSetSolves.clear();
        clearSolveIndex();

        int passCounter = 0;

        solvedPasses = 0;
        dumpedPasses = 0;
        skippedPasses = 0;
        statistics.reset();
        currentPass = 0;

        final Map<IRule, Set<Cause>> causes = new HashMap<>();

        Rule top = mind.getRules().getTop();
        long topId = top == null ? -1 : top.getId();
        boolean seededAssertion = rule != null && mind.getQueryPass() == QueryPass.ACCEPT;
        Set<IRule> assertionRules = new HashSet<>();
        Set<IRule> assertionFrontier = seededAssertion ? new LinkedHashSet<>() : null;
        if (seededAssertion) assertionFrontier.add(rule);

        do {

            scopedDemandChanged = false;
            ++passCounter;
            currentPass = passCounter;
            statistics.incrementPasses();
            if (logging) {
                log.add(LogMode.ANALYZER, String.format("---------- LINKER PASS %03d ---------------", passCounter));
            }

            mind.getRules().dropAction();
            mind.getTValues().dropAction();
            mind.getFValues().dropAction();
            mind.getHypothesis().dropAction();
            mind.getTempHypothesis().dropAction();

            Set<IRule> ruleSet = new HashSet<>();
            if (rule != null) {

                for (List<Domain> list : rule.getTree()) {
                    for (Domain d : list) {
                        if ("rule(1)".equals(d.getPredicate(mind).toString(mind)) && d.get(0).getType() == ArgumentType.TVARIABLE) {
                            for (IRule r : mind.getRules()) {
                                if (!r.isDeleted(mind) && r.getId() < d.getRuleId()) {
                                    TValue s = null;
                                    TVariable t = (TVariable) d.get(0).getObject(mind);
                                    ITerm tm = mind.getTerms().add(r.getId());
                                    s = mind.getTValues().find(t, tm);
                                    if (s == null) {
                                        s = mind.getTValues().add(t, tm);
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (seededAssertion) {
                expandAssertionRules(assertionRules, assertionFrontier);
                ruleSet = assertionRules;
            } else if (rule != null) {
                Set<DomainKey> expanded = new HashSet<>();
                ruleSet.add(rule);
                addOppositeNatives(ruleSet, rule, expanded, true);
                for (IRule r : mind.getRules()) {
                    if (!r.isDeleted(mind)) {
                        if (((Rule) r).isUsed(mind)) {
                            ruleSet.add(r);
                            addOppositeNatives(ruleSet, r, expanded, false);
                        } else if (mind.getRules().isGenerated(r) && r.getId() > topId) {
                            ruleSet.add(r);
                            addOppositeNatives(ruleSet, r, expanded, false);
                        }
                    }
                }
            } else {
                for (IRule r : mind.getRules()) {
                    if (!r.isDeleted(mind)) {
                        ruleSet.add(r);
                    }
                }
            }

            List<IRule> leftList = new ArrayList<>();
            List<IRule> ruleList = new ArrayList<>();

            leftList.addAll(ruleSet);
            Collections.sort(leftList, new Comparator<IRule>() {
                @Override
                public int compare(IRule o1, IRule o2) {
                    return compareRuleIdsDescending(o1, o2);
                }
            });
            ruleList.addAll(ruleSet);
            Collections.sort(ruleList, new Comparator<IRule>() {
                @Override
                public int compare(IRule o1, IRule o2) {
                    return compareRuleIdsAscending(o1, o2);
                }
            });


            rotator(leftList, causes, logging, assertionFrontier);
            rotator(ruleList, causes, logging, assertionFrontier);
            if (seededAssertion) assertionFrontier.removeAll(assertionRules);

        } while (scopedDemandChanged
                || seededAssertion && !assertionFrontier.isEmpty()
                || mind.getRules().isAction()
                || mind.getTValues().isAction()
                || mind.getFValues().isAction()
                || mind.getTempHypothesis().isAction()
                || mind.getHypothesis().isAction()
        );

        if (logging) {
            log.add(LogMode.TIMING, String.format("* LINKER Solved passes: %03d", solvedPasses));
            log.add(LogMode.TIMING, String.format("* LINKER Dumped passes: %03d", dumpedPasses));
            log.add(LogMode.TIMING, String.format("* LINKER Skipped passes: %03d", skippedPasses));
        }
    }

    private boolean rotator(final Collection<IRule> ruleList, final Map<IRule, Set<Cause>> causes, final boolean logging,
                            Set<IRule> assertionFrontier) throws Exception {

        boolean used = false;
        final Map<DomainKey, List<IRule>> domainIndex = buildDomainIndex(ruleList);

        for (IRule r : ruleList) {

            statistics.incrementRuleVisits();
            mind.getProducedDomains().clear();
            partialProductions.clear();
            mind.getDomainSolves().clear();
            mind.getDomainCauses().clear();

            final SortedSet<TVariable> tvars = new TreeSet<>();
            for (List<Domain> tree : ((Rule) r).getTree()) {
                for (Domain d : tree) {
                    tvars.addAll(d.getArguments().getTVariables(mind));
                }
            }

            boolean wasUsed = ((Rule) r).isUsed(mind);

            for (List<Domain> tree : ((Rule) r).getTree()) {

                statistics.incrementBranchVisits();
                final List<Domain> t = tree;

                rotateVariables(tvars, tvars, new IReactor() {
                    @Override
                    public Object run(Object o) throws Exception {
                        statistics.incrementTerminalRotations();
                        boolean result = false;
                        for (Domain domain : t) {
                            for (Function function : domain.getArguments().getFunctions(mind)) {
                                if (function.getBinding() == org.kanger.enums.FunctionBinding.INFRASTRUCTURE
                                        && "_set".equals(function.getName(mind).getValue())
                                        && function.isCalculable() && function.isEmpty(mind)) {
                                    function.clear();
                                    result |= mind.getCalculator().calculate(function, logging);
                                }
                            }
                        }
                        if (linkDomains(t, selectDomainCandidates(t, domainIndex), causes, logging)) {
                            result = true;
                        }
                        statistics.incrementFunctionEvaluations();
                        if (calcFunctions(t, causes, logging)) {
                            result = true;
                        }
                        if (t.stream().anyMatch(scopedDemands::contains)) {
                            for (Domain literal : t) seedScopedDemand(literal, null, domainIndex);
                        }
                        statistics.incrementDatabaseEvaluations();
                        if (linkDatabase(t, causes, tvars, domainIndex, logging)) {
                            result = true;
                        }

                        return result;
                    }
                });
                for (List<TValue> tuple : pendingSetSolves) mind.addTSolve(tuple);
                pendingSetSolves.clear();
            }

            updateDatabase(logging, assertionFrontier);
            if (!wasUsed && ((Rule) r).isUsed(mind)) {
                used = true;
            }
        }

        return used;
    }

    private boolean rotateVariables(final SortedSet<TVariable> tvars, final SortedSet<TVariable> base, final IReactor runnable) throws Exception {
        final boolean[] result = new boolean[]{false, false};
        if (tvars.isEmpty()) {
            result[0] = (boolean) runnable.run(tvars);
        } else {
            final TVariable t = tvars.last();

            if (t.getFloodCounter() > mind.getFloodControlLimit()) {
                throw new RuntimeErrorException("Flood limit exceeded (" + mind.getFloodControlLimit() + ")");
            }
            mind.getTValues().forEach(t, new IReactor() {
                @Override
                public Object run(Object o) throws Exception {
                    result[1] = true;
                    t.setCurrent((TValue) o);
                    if (isValidFor(base.tailSet(t))) {
                        if (rotateVariables(tvars.headSet(t), base, runnable)) {
                            result[0] = true;
                        }
                    }
                    return true;
                }
            });

            if (!result[1]) {
                if (rotateVariables(tvars.headSet(t), base, runnable)) {
                    result[0] = true;
                }
            }
        }
        return result[0];
    }

    /**
     * Проверяет, совместима ли текущая частичная подстановка с уже
     * зарегистрированными TSolve.
     *
     * <p>{@code tail} является непустым suffix вращаемых TVariable; первая
     * переменная уже имеет current TValue. Для каждого TVariableSet,
     * содержащего её, метод требует существования хотя бы одного TSolve,
     * совместимого со всеми уже назначенными переменными из suffix. Unary
     * tuple не добавляет межпеременного ограничения. Если релевантных
     * TVariableSet нет, частичная подстановка допустима.</p>
     *
     * <p>Это query-local join/filter, а не создание TValue/TSolve и не
     * доказательство Rule. Tuple index только ускоряет поиск и синхронно
     * достраивается из authoritative {@code mind.getRuleSolves()}.</p>
     *
     * @param tail непустой упорядоченный suffix переменных с установленными
     *             current bindings для уже вращаемой части
     * @return {@code true}, если ограничений нет или найден совместимый
     *         зарегистрированный tuple; иначе {@code false}
     * @throws Exception если current binding или tuple metadata не могут
     *                   быть разрешены в текущем Mind
     */
    private boolean isValidFor(SortedSet<TVariable> tail) throws Exception {
        synchronizeSolveIndex();
        final TVariable t = tail.first();
        boolean found = false;
        boolean result = false;
        if (tail.size() > 1) {
            for (TVariableSet key : mind.ruleSolvesInternal().keySet()) {
                if (key.contains(t)) {
                    found = true;
                    boolean success = unarySolveKeys.contains(key);
                    if (!success) {
                        for (TSolve s : getSolveCandidates(key, t, t.getCurrent())) {
                            if (s.size() > 1) {
                                boolean complete = true;
                                for (TVariable x : tail) {
                                    if (x.getId() != t.getId()) {
                                        if (s.containsTVar(x)) {
                                            if (!s.containsTValue(x.getCurrent())) {
                                                complete = false;
                                                break;
                                            }
                                        }
                                    }
                                }
                                if (complete) {
                                    success = true;
                                    break;
                                }
                            } else {
                                success = true;
                                break;
                            }
                        }
                    }
                    if (success) {
                        result = true;
                        break;
                    }
                }
            }
        }
        return !found || result;
    }

    private boolean linkDomains(List<Domain> treeSlave, Collection<IRule> ruleList, Map<IRule, Set<Cause>> causes, boolean logging) throws Exception {

        Map<Solve, List<DeferredSolveCandidate>> variants = new HashMap<>();
        boolean result = false;

        if (treeSlave.size() == 1) {
            for (Domain slave : treeSlave) {
                for (IRule rule : ruleList) {
                    statistics.incrementCandidateRuleVisits();
                    for (List<Domain> treeMaster : ((Rule) rule).getTree()) {
                        for (Domain master : treeMaster) {
                            statistics.incrementDomainPairs();
                            if (master.getPredicateId() == slave.getPredicateId() && master.isAntc() != slave.isAntc()) {
                                if (DmzTerminalRestriction.deniesQueryPair(mind, master, slave)) continue;
                                boolean assertions = mind.qualifiesAssertions();
                                PartialLinkSubstitution.Match forward = assertions || master.isQuery(mind)
                                        ? PartialLinkSubstitution.match(mind, master, slave) : null;
                                PartialLinkSubstitution.Match backward = assertions || slave.isQuery(mind)
                                        ? PartialLinkSubstitution.match(mind, slave, master) : null;
                                markExcluded(master, forward);
                                markExcluded(slave, backward);
                                if (forward != null && forward.carriesDependency()
                                        || backward != null && backward.carriesDependency()) continue;
                                long operationId = statistics.incrementUnificationAttempts(
                                        currentPass == 1, rule.isQuery(), mind.getRules().isGenerated(rule));
                                int operationEffects = 0;
                                TValue[] substMaster = new TValue[master.getRange()];
                                TValue[] substSlave = new TValue[slave.getRange()];

                                for (int i = 0; i < master.getRange(); ++i) {
                                    result |= seedSetMembers(master.get(i), slave.get(i));
                                    result |= seedSetMembers(slave.get(i), master.get(i));
                                }

                                mind.getTValues().mark();
                                mind.getFValues().mark();

                                boolean success = true;
                                boolean applied = false;

                                // Отсечение несовпадений по константам

                                boolean blockRight = false;
                                boolean blockLeft = false;

                                for (int i = 0; i < master.getRange(); ++i) {
                                    if (master.get(i).getType() == ArgumentType.TVARIABLE) {
                                    } else if (slave.get(i).isEmpty(mind) || master.get(i).isEmpty(mind)) {
                                    } else if (master.get(i).getValue(mind).getId() == slave.get(i).getValue(mind).getId()) {
                                    } else {
                                        blockRight = true;
                                    }
                                }

                                for (int i = 0; i < slave.getRange(); ++i) {
                                    if (slave.get(i).getType() == ArgumentType.TVARIABLE) {
                                    } else if (slave.get(i).isEmpty(mind) || master.get(i).isEmpty(mind)) {
                                    } else if (master.get(i).getValue(mind).getId() == slave.get(i).getValue(mind).getId()) {
                                    } else {
                                        blockLeft = true;
                                    }
                                }

                                if (!blockRight && !blockLeft
                                        && mind.getCausalFrontierCapture() != null) {
                                    mind.getCausalFrontierCapture().observePair(
                                            mind, slave, master, treeMaster);
                                }

                                if (!blockRight && !blockLeft) {
                                    TValue[] nestedMaster = matchingSetValues(master, slave);
                                    TValue[] nestedSlave = matchingSetValues(slave, master);
                                    if (nestedMaster.length > 0)
                                        operationEffects |= markExcluded(true, nestedMaster, master, slave,
                                                causes, null, operationId, logging);
                                    if (nestedSlave.length > 0)
                                        operationEffects |= markExcluded(true, nestedSlave, slave, master,
                                                causes, null, operationId, logging);
                                }

                                if (success) {
                                    for (int i = 0; i < slave.getRange(); ++i) {

                                        // Подстановка снизу вверх
                                        if (!blockRight) {
                                            if (master.get(i).getType() == ArgumentType.TVARIABLE /*&& master.get(i).isEmpty(mind)*/) {
                                                if (!slave.get(i).isEmpty(mind)) {
                                                    Term tm = (Term) slave.get(i).getValue(mind);
                                                    TVariable t = (TVariable) master.get(i).getObject(mind);
                                                    TValue s = null;
                                                    if (tm.isCVariable() && tm.getParentId(mind) == -1 && slave.getRuleId() == tm.getRuleId() && !tm.isDomini() /*&& tm.getRight().isSubstitutable()*/ /*&& tm.getSlaves().contains(t.getId())*/) {
                                                        Term tn = (Term) tm.getChild(mind, master.getRuleId());
                                                        if (tn == null) {
                                                            tn = (Term) mind.getTerms().createCVar(master.getRule(), tm.getName(mind), tm);
                                                        }
                                                        tm = tn;
                                                    } else {
                                                        s = mind.getTValues().find(t, tm);
                                                    }
                                                    if (s == null) {
                                                        s = mind.getTValues().add(t, tm);
                                                        statistics.incrementNewTValues();
                                                        operationEffects |= LinkerStatistics.EFFECT_NEW_TVALUE;
                                                        result = true;
                                                    }
                                                    substMaster[i] = s;
                                                    slave.setUsed(mind);
                                                    master.setUsed(mind);
                                                    applied = true;

                                                }
                                            }
                                        }

                                        // Подстановка сверху вниз
                                        if (!blockLeft) {
                                            if (slave.get(i).getType() == ArgumentType.TVARIABLE && slave.get(i).isEmpty(mind)) {
                                                if (!master.get(i).isEmpty(mind)) {

                                                    Term tm = (Term) master.get(i).getValue(mind);
                                                    TVariable t = (TVariable) slave.get(i).getObject(mind);
                                                    TValue s = null;
                                                    if (tm.isCVariable() && tm.getParentId(mind) == -1 && master.getRuleId() == tm.getRuleId() && !tm.isDomini() /*&& tm.getRight().isSubstitutable()*/ /*&& tm.getSlaves().contains(t.getId())*/) {
                                                        Term tn = (Term) tm.getChild(mind, slave.getRuleId());
                                                        if (tn == null) {
                                                            tn = (Term) mind.getTerms().createCVar(slave.getRule(), tm.getName(mind), tm);
                                                        }
                                                        tm = tn;
                                                    } else {
                                                        s = mind.getTValues().find(t, tm);
                                                    }

                                                    if (s == null) {
                                                        s = mind.getTValues().add(t, tm);
                                                        statistics.incrementNewTValues();
                                                        operationEffects |= LinkerStatistics.EFFECT_NEW_TVALUE;
                                                        result = true;
                                                    }

                                                    substSlave[i] = s;
                                                    master.setUsed(mind);
                                                    slave.setUsed(mind);
                                                    applied = true;

                                                }
                                            }
                                        }

                                        if (!applied) {
                                            substMaster[i] = null;
                                            substSlave[i] = null;
                                        }

                                    }
                                }

                                if (success) {
                                    if (result) {
                                        ++solvedPasses;
                                        mind.getTValues().commit();
                                        mind.getFValues().commit();
                                    } else if (!master.isSubstitutable() && !slave.isSubstitutable()) {
                                        ++solvedPasses;
                                        operationEffects |= LinkerStatistics.EFFECT_USED_ONLY;
                                        master.setUsed(mind);
                                        slave.setUsed(mind);
                                        mind.getTValues().commit();
                                        mind.getFValues().commit();
                                    } else {
                                        ++dumpedPasses;
                                        mind.getTValues().release();
                                        mind.getFValues().release();
                                    }
                                    operationEffects |= markExcluded(result, substMaster, master, slave, causes, variants, operationId, logging);
                                    operationEffects |= markExcluded(result, substSlave, slave, master, causes, variants, operationId, logging);

                                    ((Rule) master.getRule()).setUsed(mind);
                                    ((Rule) slave.getRule()).setUsed(mind);
                                } else {
                                    ++skippedPasses;
                                    mind.getTValues().release();
                                    mind.getFValues().release();
                                }
                                statistics.recordOperationEffectMask(operationEffects);
                            }
                        }
                    }
                }
            }

            for (Map.Entry<Solve, List<DeferredSolveCandidate>> variantsList : variants.entrySet()) {
                for (DeferredSolveCandidate candidate : variantsList.getValue()) {
                    Object[] subst = candidate.substitution;
                    List<TValue> list = new ArrayList<>();
                    for (Object x : subst) {
                        if (x == null) {
                        } else if (x instanceof TValue) {
                            list.add((TValue) x);
                        }
                    }
                    SemanticEffectTelemetry.recordDeferredContribution(
                            list, candidate.operationId);
                    mind.addTSolve(list);
                }
            }

        }
        return result;
    }

    /** Capture a tuple only after the entire predicate matches ordinary evidence. */
    private TValue[] matchingSetValues(Domain pattern, Domain evidence) throws Exception {
        List<TValue> values = new ArrayList<>();
        for (int i = 0; i < pattern.getRange(); ++i) {
            ITerm left = pattern.get(i).getValue(mind);
            ITerm right = evidence.get(i).getValue(mind);
            if (left == null || right == null || left.getId() != right.getId())
                return new TValue[0];
            if (pattern.get(i).getType() != ArgumentType.FUNCTION) continue;
            Function function = (Function) pattern.get(i).getObject(mind);
            if (function.getBinding() != org.kanger.enums.FunctionBinding.INFRASTRUCTURE
                    || !"_set".equals(function.getName(mind).getValue())) continue;
            for (TVariable variable : function.getArguments().getTVariables(mind)) {
                TValue current = variable.getCurrent();
                if (current == null || !SemanticTermSnapshot.isOrdinaryValue(current.getValue(mind)))
                    return new TValue[0];
                if (!values.contains(current)) values.add(current);
            }
        }
        return values.toArray(new TValue[values.size()]);
    }

    /** SET positions are unordered: each variable can initially take any member. */
    private boolean seedSetMembers(org.kanger.interfaces.IArgument pattern,
            org.kanger.interfaces.IArgument evidence) throws Exception {
        if (pattern.getType() != ArgumentType.FUNCTION) return false;
        Function function = (Function) pattern.getObject(mind);
        if (function.getBinding() != org.kanger.enums.FunctionBinding.INFRASTRUCTURE
                || !"_set".equals(function.getName(mind).getValue())) return false;
        ITerm value = evidence.getValue(mind);
        if (value == null || value.getType() != DataType.SET
                || !SemanticTermSnapshot.isOrdinaryValue(value)) return false;
        boolean changed = false;
        for (int i = 0; i < function.getRange(); ++i) {
            org.kanger.interfaces.IArgument member = function.getArguments().get(i);
            if (member.getType() != ArgumentType.TVARIABLE) continue;
            TVariable variable = (TVariable) member.getObject(mind);
            for (ITerm candidate : ((Term) value).semanticMembers()) {
                if (mind.getTValues().find(variable, candidate) == null) {
                    mind.getTValues().add(variable, candidate);
                    statistics.incrementNewTValues();
                    changed = true;
                }
            }
        }
        return changed;
    }

    private void markExcluded(Domain receiver, PartialLinkSubstitution.Match match) {
        if (match != null) {
            partialExclusions.computeIfAbsent(receiver, ignored -> new LinkedHashSet<>()).add(match);
        }
    }

    static final class BranchApplication {
        final PartialLinkSubstitution substitution;
        final List<PartialLinkSubstitution.Match> supports;

        BranchApplication(PartialLinkSubstitution substitution,
                List<PartialLinkSubstitution.Match> supports) {
            this.substitution = substitution;
            this.supports = new ArrayList<>(supports);
        }

        boolean usesDependentWitness() {
            return supports.stream().anyMatch(PartialLinkSubstitution.Match::carriesDependency);
        }
    }

    private final Map<Domain, Map<List<ITerm>, BranchApplication>> partialProductions = new HashMap<>();

    private BranchApplication joinPartialBranch(List<Domain> tree, int next, Domain residual,
            PartialLinkSubstitution bindings, List<PartialLinkSubstitution.Match> supports,
            int[] budget) throws Exception {
        if (next == tree.size()) {
            // CHECK keeps the historical closure route for ordinary matches.
            if (residual == null && mind.getQueryPass() == QueryPass.CHECK
                    && supports.stream().noneMatch(PartialLinkSubstitution.Match::usesScopedWitness)) return null;
            if (residual == null && tree.get(0).isQuery(mind)
                    && supports.stream().noneMatch(PartialLinkSubstitution.Match::carriesDependency)) return null;
            return bindings.confirmsWitnesses() ? new BranchApplication(bindings, supports) : null;
        }
        Domain literal = tree.get(next);
        if (literal == residual)
            return joinPartialBranch(tree, next + 1, residual, bindings, supports, budget);
        Set<PartialLinkSubstitution.Match> matches = partialExclusions.get(literal);
        if (matches == null) return null;
        for (PartialLinkSubstitution.Match match : matches) {
            if (match.donor.isDeleted(mind)) continue;
            if (--budget[0] < 0) throw new RuntimeErrorException(
                    "Partial substitution limit exceeded before assertion qualification");
            PartialLinkSubstitution candidate = new PartialLinkSubstitution(bindings);
            if (!match.apply(candidate)) continue;
            supports.add(match);
            BranchApplication application =
                    joinPartialBranch(tree, next + 1, residual, candidate, supports, budget);
            supports.remove(supports.size() - 1);
            if (application != null) return application;
        }
        return null;
    }

    private boolean classifyPartialBranch(List<Domain> tree, Set<TVariable> variables, Map<DomainKey, List<IRule>> domainIndex) throws Exception {
        if (tree.isEmpty()) return false;
        Rule receiver = (Rule) tree.get(0).getRule();
        if (!mind.qualifiesAssertions() && !receiver.isQuery()) return false;
        if (mind.getQueryPass() == QueryPass.CHECK && tree.stream()
                .flatMap(literal -> partialExclusions.getOrDefault(literal, java.util.Collections.emptySet()).stream())
                .noneMatch(PartialLinkSubstitution.Match::usesScopedWitness)) return false;
        PartialLinkSubstitution bindings = new PartialLinkSubstitution(mind);
        for (Domain literal : tree) if (!bindings.useRotation(mind, literal)) return false;
        int[] budget = {4096};
        List<PartialLinkSubstitution.Match> supports = new ArrayList<>();
        BranchApplication closed = joinPartialBranch(tree, 0, null, bindings, supports, budget);
        if (closed != null && (!receiver.isQuery() || closed.usesDependentWitness())) {
            List<Rule> donors = new ArrayList<>();
            for (PartialLinkSubstitution.Match support : closed.supports) donors.add(support.donor);
            partiallyClosedBranches.putIfAbsent(receiver, donors);
            return false;
        }

        if (receiver.isQuery()) return false;
        boolean produced = false;
        for (Domain head : tree) {
            if (!head.isAntc() || head.isSystem(mind) || head.isCalculated(mind)) continue;
            boolean plain = true;
            for (IArgument argument : head.getArguments()) {
                if (argument.getType() == ArgumentType.TERM) {
                    ITerm term = argument.getValue(mind);
                    if (term == null || term.isCVariable()) plain = false;
                } else if (argument.getType() != ArgumentType.TVARIABLE) {
                    plain = false;
                }
            }
            if (!plain) continue;
            BranchApplication application = joinPartialBranch(tree, 0, head, bindings, supports, budget);
            if (application == null || !application.usesDependentWitness()) {
                seedScopedDemands(tree, head, bindings, budget, domainIndex);
                continue;
            }
            List<TVariable> headVariables = head.getArguments().getTVariables(mind);
            List<Object> resolved = new ArrayList<>();
            for (TVariable variable : headVariables) {
                Object value = application.substitution.materializable(mind, variable);
                if (value == null) break;
                resolved.add(value);
            }
            if (resolved.size() != headVariables.size()) continue;
            List<ITerm> stamp = new ArrayList<>();
            for (Object value : resolved) {
                stamp.add(value instanceof CanonicalCVarInstance
                        ? ((CanonicalCVarInstance) value).intern(mind) : (ITerm) value);
            }
            ArgumentsList applied = new ArgumentsList();
            for (IArgument argument : head.getArguments()) {
                ITerm value = argument.getType() == ArgumentType.TERM ? argument.getValue(mind)
                        : stamp.get(headVariables.indexOf(argument.getObject(mind)));
                applied.add(new org.kanger.primitives.Argument(value));
            }
            List<Long> donors = new ArrayList<>();
            for (PartialLinkSubstitution.Match support : application.supports)
                donors.add(support.donor.getId());
            recordLogicalCause(head, applied, donors);
            if (head.isStored(applied, mind)) continue;
            Map<List<ITerm>, BranchApplication> byStamp =
                    partialProductions.computeIfAbsent(head, ignored -> new HashMap<>());
            if (byStamp.putIfAbsent(stamp, application) != null) continue;
            List<ITerm> previous = new ArrayList<>();
            List<TValue> solve = new ArrayList<>();
            for (int i = 0; i < headVariables.size(); i++) {
                TVariable variable = headVariables.get(i).setMind(mind);
                previous.add(variable.getValue());
                variable.setValue(stamp.get(i));
                solve.add(variable.getCurrent());
            }
            try {
                head.setProduced(mind);
                head.setSolves(solve, mind);
                produced = true;
            } finally {
                for (int i = 0; i < headVariables.size(); i++) {
                    headVariables.get(i).setValue(previous.get(i));
                }
            }
        }
        return produced;
    }

    /**
     * A proved premise can resolve the witness before the remaining premises
     * have materialized. Send its concrete arguments to the ordinary rotator.
     */
    private void seedScopedDemands(List<Domain> tree, Domain head, PartialLinkSubstitution rotation,
            int[] budget, Map<DomainKey, List<IRule>> domainIndex) throws Exception {
        for (Domain supported : tree) {
            if (supported == head) continue;
            for (PartialLinkSubstitution.Match match : partialExclusions.getOrDefault(supported,
                    Collections.emptySet())) {
                if (!match.carriesDependency() || match.donor.isDeleted(mind)) continue;
                if (--budget[0] < 0) throw new RuntimeErrorException(
                        "Partial substitution limit exceeded before assertion qualification");
                PartialLinkSubstitution binding = new PartialLinkSubstitution(rotation);
                if (!match.apply(binding) || !binding.confirmsWitnesses()) continue;
                for (Domain demand : tree) {
                    if (demand == head || demand == supported) continue;
                    seedScopedDemand(demand, binding, domainIndex);
                }
            }
        }
    }

    private void seedScopedDemand(Domain demand, PartialLinkSubstitution binding,
            Map<DomainKey, List<IRule>> domainIndex) throws Exception {
        if (demand.isSystem(mind) || demand.isCalculated(mind)) return;
        List<IRule> rules = domainIndex.get(new DomainKey(demand.getPredicateId(), !demand.isAntc()));
        if (rules == null) return;
        List<Object> stamp = new ArrayList<>();
        boolean scoped = false;
        for (IArgument argument : demand.getArguments()) {
            Object value;
            if (argument.getType() == ArgumentType.TVARIABLE) {
                value = binding == null ? argument.getValue(mind)
                        : binding.materializable(mind, (TVariable) argument.getObject(mind));
            } else if (argument.getType() == ArgumentType.TERM) {
                value = argument.getValue(mind);
            } else {
                return;
            }
            if (value == null || value instanceof ITerm && ((ITerm) value).isCVariable()
                    && !CanonicalCVarInstance.isCarrier((ITerm) value)) return;
            scoped |= value instanceof CanonicalCVarInstance
                    || value instanceof ITerm && CanonicalCVarInstance.isCarrier((ITerm) value);
            stamp.add(value);
        }
        if (!scoped) return;
        for (IRule candidate : rules) {
            if (candidate.isDeleted(mind) || candidate.isQuery() || mind.getRules().isGenerated(candidate)) continue;
            for (List<Domain> branch : ((Rule) candidate).getTree()) {
                if (branch.size() == 1) continue;
                for (Domain literal : branch) {
                    if (literal.getPredicateId() != demand.getPredicateId() || literal.isAntc() == demand.isAntc()) continue;
                    Map<TVariable, ITerm> seed = new LinkedHashMap<>();
                    boolean compatible = true;
                    for (int i = 0; i < stamp.size(); ++i) {
                        Object value = stamp.get(i);
                        ITerm term = value instanceof CanonicalCVarInstance
                                ? ((CanonicalCVarInstance) value).intern(mind) : (ITerm) value;
                        IArgument argument = literal.get(i);
                        if (argument.getType() == ArgumentType.TVARIABLE) {
                            ITerm prior = seed.putIfAbsent((TVariable) argument.getObject(mind), term);
                            if (prior != null && prior.getId() != term.getId()) compatible = false;
                        } else if (argument.getType() != ArgumentType.TERM
                                || argument.getValue(mind).getId() != term.getId()) compatible = false;
                        if (!compatible) break;
                    }
                    if (!compatible) continue;
                    scopedDemandChanged |= scopedDemands.add(literal);
                    for (Map.Entry<TVariable, ITerm> entry : seed.entrySet()) {
                        if (mind.getTValues().find(entry.getKey(), entry.getValue()) == null)
                            mind.getTValues().add(entry.getKey(), entry.getValue());
                    }
                }
            }
        }
    }

    private int markExcluded(boolean result, TValue[] subst, Domain master, Domain slave, Map<IRule, Set<Cause>> causes, Map<Solve, List<DeferredSolveCandidate>> variants, long operationId, boolean logging) throws Exception {
        IRule r = null;
        boolean occurrs = false;
        int effects = 0;


        List<TValue> list = new ArrayList<>();
        for (int i = 0; i < subst.length; ++i) {
            if (subst[i] != null) {
                if (subst[i] instanceof Collection) {
                    list.addAll((Collection<TValue>) subst[i]);
                } else {
                    list.add(subst[i]);
                }
            }
        }
        for (TValue v : list) {
            r = v.getTVar(mind).getRule(mind);
            if (logging && result) {
                log.add(LogMode.ANALYZER, "Closed: " + v.toString(mind));
            }
            occurrs = true;
        }

        // Exact concrete matches close a literal without binding a variable.
        if (r == null && !master.isSubstitutable() && !slave.isSubstitutable()
                && !master.isAbstractive() && !slave.isAbstractive()
                && master.isComplete() && slave.isComplete()
                && master.equalsBase(slave)) {
            r = master.getRule();
            occurrs = true;
        }

        if (r != null) {

            if (occurrs) {
                TerminalSupportCapture.recordMatch(mind, master, slave, list, result);
                Cause s = new Cause(master, slave, mind);
                Set<Cause> matches = list.isEmpty()
                        ? concreteExclusionCauses.computeIfAbsent(master, ignored -> new HashSet<>())
                        : causes.computeIfAbsent(r, ignored -> new HashSet<>());
                if (matches.add(s)) effects |= LinkerStatistics.EFFECT_NEW_CAUSE;
                Rule donor = (Rule) slave.getRule();
                if (slave.isComplete() && !donor.isQuery() && PartialLinkSubstitution.isAssertedUnit(donor, slave)) {
                    exclusionDonors.computeIfAbsent(master, ignored -> new HashMap<>())
                            .computeIfAbsent(s.getDonor().getArguments(), ignored -> new LinkedHashSet<>())
                            .add(donor.getId());
                }
            }

            master.setExcluded(slave.getArguments(), mind);
            if (!list.isEmpty()) {
                if (variants == null) {
                    // Enumerate every SET permutation before these tuples constrain rotations.
                    pendingSetSolves.add(new ArrayList<TValue>(list));
                } else {
                    if (!variants.containsKey(master)) variants.put(master, new ArrayList<>());
                    variants.get(master).add(new DeferredSolveCandidate(operationId, subst));
                }
                effects |= LinkerStatistics.EFFECT_DEFERRED_SOLVE_CANDIDATE;
            }

            if (occurrs && result && logging) {
                mind.pushDebugLevel();
                mind.setDebugLevel(mind.getDebugLevel() & ~(Enums.DEBUG_OPTION_VALUES | Enums.DEBUG_OPTION_STATUS));
                log.add(LogMode.ANALYZER, "From right: " + r); //master.getRight());
                log.add(LogMode.ANALYZER, "\tAcceptor: " + master);
                mind.popDebugLevel();
                log.add(LogMode.ANALYZER, "\tDonor   : " + slave);
                log.add(LogMode.ANALYZER, "-------------------------------------------");
            }
        }
        return effects;
    }


    /** Preserve the existing admission test separately from provenance registration. */
    private boolean hasBranchCauses(Domain head, Map<IRule, Set<Cause>> causes,
            Set<Domain> excluded) throws Exception {
        for (Domain premise : excluded) {
            if (premise.equals(head)) continue;
            Set<Cause> matches = concreteExclusionCauses.get(premise);
            if (matches != null && !matches.isEmpty()) return true;
        }
        Set<Cause> matches = causes.get(head.getRule());
        if (matches != null)
            for (Cause cause : matches)
                if (head.getOverlaps(cause.getDonor().getArguments()) > 0) return true;
        return false;
    }

    /** Consume the closed literals of this rotation before their arguments change. */
    private void recordBranchCause(Domain head, Set<Domain> excluded) throws Exception {
        RuleFactory rules = (RuleFactory) mind.getRules();
        Set<Set<Long>> groups = Collections.singleton(Collections.emptySet());
        for (Domain premise : excluded) {
            if (premise.equals(head)) continue;
            Map<ArgumentsList, Set<Long>> matches = exclusionDonors.get(premise);
            if (matches == null) return;
            Set<Long> donors = new LinkedHashSet<>();
            for (Map.Entry<ArgumentsList, Set<Long>> match : matches.entrySet()) {
                if (!premise.getArguments().equalsBase(mind, match.getKey())) continue;
                for (long id : match.getValue()) {
                    IRule donor = rules.get(id);
                    if (donor != null && !donor.isDeleted(mind)) donors.add(id);
                }
            }
            if (donors.isEmpty()) return;
            Set<Set<Long>> alternatives = new LinkedHashSet<>();
            for (Set<Long> group : groups) {
                for (long donor : donors) {
                    Set<Long> joint = new LinkedHashSet<>(group);
                    joint.add(donor);
                    alternatives.add(joint);
                }
            }
            groups = alternatives;
        }
        ArgumentsList arguments = head.getArguments().convertBase(mind);
        for (Set<Long> group : groups) {
            if (!group.isEmpty()) recordLogicalCause(head, arguments, group);
        }
    }

    private void recordLogicalCause(Domain head, ArgumentsList arguments, Collection<Long> donors) throws Exception {
        if (donors.isEmpty()) return;
        Cause cause = Cause.joint(head.getRuleId(), donors);
        RuleFactory rules = (RuleFactory) mind.getRules();
        IRule existing = rules.find(new Solve(head.getPredicate(mind), head.isAntc(), arguments));
        if (existing != null && !existing.isDeleted(mind)) {
            if (rules.isGenerated(existing) && !existing.getCauses().contains(cause))
                rules.editInference(existing).getCauses().add(cause);
        } else {
            head.addCause(arguments, cause, mind);
        }
    }

    /**
     * Классифицирует terminal branch и регистрирует её отложенный
     * семантический эффект.
     *
     * <p>Историческое имя не обозначает физический database I/O. После
     * {@link #checkSystem(List, boolean)} метод собирает текущий solve,
     * разделяет Domains на stored, calculated, excluded, assumed и обычные
     * candidates, после чего либо отмечает ровно выводимый Domain как
     * produced, либо добавляет альтернативные temporary hypotheses.
     * Canonical Rule создаётся позже в {@code updateDatabase()}, после
     * завершения branch traversal.</p>
     *
     * <p>Возвращаемое значение сообщает только о новом produced-domain
     * эффекте, который требует продолжения saturation. Создание одной
     * hypothesis само по себе не превращает результат в {@code true}; её
     * собственный action signal учитывается владельцем store. Метод может
     * изменять produced domains, causes, solves, calculated/used marks,
     * temporary hypotheses и diagnostic log.</p>
     *
     * @param tree terminal conjunction текущей Rule branch
     * @param causes накопленные provenance-связи по Rule
     * @param tvars переменные Rule, из current bindings которых строится
     *              solve для materialized результата
     * @param logging {@code true} для публикации classification/provenance
     *                событий в LogStore
     * @return {@code true}, если зарегистрирован новый produced Domain;
     *         иначе {@code false}
     * @throws Exception при ошибке разрешения Domain, system predicate,
     *                   provenance или hypothesis state
     */
    private boolean linkDatabase(List<Domain> tree, Map<IRule, Set<Cause>> causes, Set<TVariable> tvars, Map<DomainKey, List<IRule>> domainIndex, boolean logging) throws Exception {

        boolean result = false;
        boolean occurs = false;

        if (checkSystem(tree, logging)) {

            List<TValue> solve = new ArrayList<>();
            for (TVariable t : tvars) {
                if (!t.isEmpty()) {
                    solve.add(t.getCurrent());
                }
            }

            Set<Domain> excluded = new HashSet<>();
            Set<Domain> calculated = new HashSet<>();
            Set<Domain> candidates = new HashSet<>();
            Set<Domain> assumed = new HashSet<>();
            Set<Domain> stored = new HashSet<>();

            for (Domain d : tree) {

                for (Domain master : mind.getDomains().getWaiters()) {
                    if (master.getPredicateId() == d.getPredicateId() && master.isAntc() != d.isAntc() && d.isComplete()) {
                        boolean success = true;
                        for (int i = 0; i < d.getRange(); ++i) {
                            if (master.get(i).getType() == ArgumentType.TVARIABLE) {
                            } else if (master.get(i).getValue(mind) != null
                                    && master.get(i).getValue(mind).getId() == d.get(i).getValue(mind).getId()) {
                            } else {
                                success = false;
                                break;
                            }
                        }
                        if (success) {
                            assumed.add(d);
                        }
                    }
                }


            }

            for (Domain d : tree) {
                if ("rule(1)".equals(d.getPredicate(mind).toString(mind)) && !d.get(0).isEmpty(mind) && d.get(0).getValue(mind).getType() == DataType.NUMERIC) {
                    d.setProduced(mind);
                    log.add(LogMode.STORAGE, "DB assumed record (r): " + d);
                    occurs = true;
                } else if (d.isCalculated(mind)) {
                    calculated.add(d);
                } else if (d.isSystem(mind) || !d.isComplete()) {
                    excluded.clear();
                    candidates.clear();
                    break;
                } else if (d.isExcluded(mind)) {
                    excluded.add(d);
                } else {
                    candidates.add(d);
                }
                if (d.isStored(mind)) {
                    stored.add(d);
                }
            }

            result |= classifyPartialBranch(tree, tvars, domainIndex);

            if (candidates.size() == 1) {
                for (Domain d : candidates) {
                    if (DmzTerminalRestriction.denies(mind, d, tree)) continue;
                    TerminalSupportCapture.record(mind, d, causes.get(d.getRule()));
                    TerminalSupportCapture.recordApplication(mind, d, tree, tvars);
                    occurs = true;
                    boolean storedHead = d.isStored(mind);
                    if (storedHead) recordBranchCause(d, excluded);
                    if (!storedHead && (hasBranchCauses(d, causes, excluded) || !calculated.isEmpty() || !excluded.isEmpty())) {
                        boolean term = false;
                        boolean abst = false;
                        for (IArgument a : d.getArguments()) {
                            if (a.getValue(mind).isCVariable() && !((Term) a.getValue(mind)).isDomini()) {
                                abst = true;
                            } else {
                                term = true;
                            }
                        }
                        boolean skip = !term && abst && !GeneratedCVarMaterializer.qualifiesPrimaryWitnesses(d, mind);
                        if (!skip) {
                            recordBranchCause(d, excluded);
                            result = true;
                            d.setProduced(mind);
                            d.setSolves(solve, mind);
                            if (logging) {
                                log.add(LogMode.STORAGE, "DB assumed record: " + d);
                                logCauses(LogMode.STORAGE, d);
                            }
                        }
                    }
                }
            } else if (!excluded.isEmpty() && candidates.isEmpty() && stored.isEmpty()) {
                occurs = true;
                for (Domain d : excluded) {
                    if (DmzTerminalRestriction.denies(mind, d, tree)) continue;
                    // Opposite stored conclusions can close every literal before a
                    // recursive production is materialized. Retain its qualified
                    // application while bindings and excluded premises are live.
                    TerminalSupportCapture.recordApplication(mind, d, tree, tvars);
                    if (hasBranchCauses(d, causes, excluded)) recordBranchCause(d, excluded);
                    if (!d.isStored(mind) && hasBranchCauses(d, causes, excluded)) {
                        result = true;
                        d.setProduced(mind);
                        d.setSolves(solve, mind);
                        if (logging) {
                            log.add(LogMode.STORAGE, "DB assumed record (x): " + d);
                            logCauses(LogMode.STORAGE, d);
                        }
                    }
                }
            }

            if (!calculated.isEmpty() && candidates.isEmpty() /*&& tree.size() - excluded.size() == calculated.size()*/) {
                occurs = true;
                for (Domain d : calculated) {
                    recordBranchCause(d, excluded);
                    if (!d.isStored(mind)) {
                        result = true;
                        d.setProduced(mind);
                        d.setSolves(solve, mind);
                        if (logging) {
                            log.add(LogMode.STORAGE, "DB assumed record (c): " + d);
                            logCauses(LogMode.STORAGE, d);
                        }
                    }
                }
            }

            if (!occurs && !assumed.isEmpty() && tree.size() > 1) {
                candidates.clear();
                excluded.clear();
                for (Domain d : tree) {
                    if (d.isComplete() && !d.isCalculated(mind) && !d.isSystem(mind) && !assumed.contains(d)) {
                        occurs = true;
                        if (!d.isExcluded(mind)) {
                            candidates.add(d);
                        } else {
                            excluded.add(d);
                        }
                    }
                }
                if (candidates.size() == 1 && !excluded.isEmpty()) {
                    Domain d = candidates.toArray(new Domain[]{})[0];
                    if (hasBranchCauses(d, causes, excluded)) recordBranchCause(d, excluded);
                    if (!d.isStored(mind) && hasBranchCauses(d, causes, excluded)) {
                        occurs = true;
                        result = true;
                        d.setProduced(mind);
                        d.setSolves(solve, mind);
                        if (logging) {
                            log.add(LogMode.STORAGE, "DB assumed record (a): " + d);
                            logCauses(LogMode.STORAGE, d);
                        }
                    }
                }
            }

            if (!occurs && candidates.size() > 1) {
                for (Domain d : candidates) {
                    if (!d.isStored(mind) && d.isComplete() && !d.isUsed(mind)) {

                        if (!mind.includeAbstractiveHypothesis()) {
                            for (IArgument a : d.getArguments()) {
                                if (a.getValue(mind).isCVariable()) {
                                    d = null;
                                    break;
                                }
                            }
                        }

                        if (d != null) {
                            Hypothesis tmp = new Hypothesis(d, mind);
//                            IRule rx = mind.getRules().find(tmp);
                            if (mind.getTempHypothesis().find(tmp) == null /*&& (rx == null || rx.isDeleted(mind))*/) {
                                mind.getTempHypothesis().add(tmp);
                                if (logging) {
                                    log.add(LogMode.ANALYZER, "Hypothesis alternate assumed: " + tmp.toString(mind));
                                }
                            }
                        }
                    }
                }
            }

            if (result) {
                if (logging) {
                    log.add(LogMode.STORAGE, "-------------------------------------------");
                }
            }
        }
        return result;
    }

    private void logCauses(LogMode mode, Domain d) throws Exception {
        boolean ruleShowed = false;
        if (d.getCauses(mind) != null) {
            for (ICause c : d.getCauses(mind)) {
                if (!ruleShowed) {
                    log.add(mode, "\tFrom rule: " + c.getRule(mind));
                    ruleShowed = true;
                }
                for (IRule donor : c.getDonors(mind))
                    if (donor != null) log.add(mode, "\t\tUsing: " + donor.getOrigin());
            }
        }
    }

    private boolean updateDatabase(boolean logging, Set<IRule> assertionFrontier) throws Exception {
        boolean result = false;
        for (Map.Entry<Domain, List<List<ITerm>>> e : mind.getProducedDomains().entrySet()) {
            Domain d = e.getKey();
            for (List<ITerm> args : e.getValue()) {
                result = true;
                d.getArguments().applyStamp(mind, args);
                for (int i = 0; i < d.getRange(); ++i) {
                    if (d.getArguments().get(i).getType() == ArgumentType.FUNCTION
                            && ((Function) d.getArguments().get(i).getObject(mind)).isCalculable()
                            && ((Function) d.getArguments().get(i).getObject(mind)).isEmpty(mind)) {
                        ((Function) d.getArguments().get(i).getObject(mind)).clear();
                        mind.getCalculator().calculate((Function) d.getArguments().get(i).getObject(mind), logging);
                    }
                }
                if (d.isComplete()) {

                    IRule x = d.createStored(mind);
                    if (assertionFrontier != null && mind.getRules().isGenerated(x)) assertionFrontier.add(x);
                    Map<List<ITerm>, BranchApplication> byStamp = partialProductions.get(d);
                    BranchApplication application = byStamp == null ? null : byStamp.get(args);
                    if (application != null && logging) {
                        StringBuilder origins = new StringBuilder();
                        for (PartialLinkSubstitution.Match support : application.supports) {
                            if (origins.length() > 0) origins.append(" + ");
                            origins.append(support.donor.getOrigin());
                        }
                        log.add(LogMode.STORAGE, "Partial application: " + origins + " => " + x);
                    }
                    if (d.isUsed(mind)) {
                        ((Rule) x).getDomain().setUsed(mind);
                    }
                    if (logging) {
                        log.add(LogMode.STORAGE, "DB add record: " + d + " -> " + x);
                    }

                    if (d.isCalculated(mind)) {
                        ((Rule) x).getDomain().setCalculated(mind);
                    }
                    Set<ICause> newCauses = d.getCauses(mind);
                    if (!x.getCauses().containsAll(newCauses)) {
                        x = ((RuleFactory) mind.getRules()).editInference(x);
                        x.getCauses().addAll(newCauses);
                    }
                    if (d.getSolves(mind) != null) {
                        x = ((RuleFactory) mind.getRules()).editInference(x);
                        ((Rule) x).getSolves().clear();
                        ((Rule) x).getSolves().addAll(d.getSolves(mind));
                    }
                    TerminalSupportCapture.recordStored(mind, d, x);
                }
            }
        }

        if (result && logging) {
            log.add(LogMode.ANALYZER, "-------------------------------------------");
        }
        return result;
    }


    /**
     * Вычисляет пустые calculable Function occurrences в переданных Domains.
     *
     * <p>Каждое подходящее вхождение очищается и передаётся Calculator
     * текущего Mind. Canonical FValue identity, UDF binding и invalidation
     * остаются обязанностью Calculator/FunctionFactory/FValueFactory. Метод
     * не выполняет отдельный saturation pass и не использует параметр
     * {@code causes}; параметр сохранён в исторической сигнатуре.</p>
     *
     * @param master Domains текущей branch
     * @param causes исторический параметр provenance; методом не изменяется
     * @param logging {@code true} для публикации вычислительных событий
     * @return {@code true}, если хотя бы одно вычисление создало новый
     *         surviving result
     * @throws Exception при ошибке разрешения или выполнения функции
     */
    public boolean calcFunctions(List<Domain> master, Map<IRule, Set<Cause>> causes, boolean logging) throws Exception {
        boolean result = false;

        for (Domain d : master) {
            for (Function f : d.getArguments().getFunctions(mind)) {
                if (f.isCalculable() && f.isEmpty(mind)) {
                    f.clear();
                    if (mind.getCalculator().calculate(f, logging)) {
                        result = true;
                    }
                }
            }
        }

        if (result && logging) {
            log.add(LogMode.ANALYZER, "-------------------------------------------");
        }
        return result;
    }

    /**
     * Выполняет системные предикаты branch и определяет, блокируют ли они
     * дальнейшую классификацию.
     *
     * <p>Успешные complete system Domains получают calculated mark. Если
     * любой системный предикат противоречит своей polarity либо после
     * частичного успеха остаётся невычисленный system Domain, все marks
     * текущей попытки снимаются и branch блокируется. Полные наборы current
     * TValue публикуются как TSolve только после согласованного успеха всей
     * системной части.</p>
     *
     * <p>{@code true} означает отсутствие доказанного блока, а не
     * обязательную вычисленность каждого ещё неполного предиката.</p>
     *
     * @param tree terminal conjunction, содержащая обычные и/или системные
     *             Domains
     * @param logging сохранённый orchestration flag; непосредственный вывод
     *                этим методом не производится
     * @return {@code false}, если системная часть отвергает branch;
     *         иначе {@code true}
     * @throws Exception при ошибке выполнения системного предиката или
     *                   регистрации TSolve
     */
    public boolean checkSystem(List<Domain> tree, boolean logging) throws Exception {
        boolean block = false;
        boolean success = false;
        List<List<TValue>> solves = new ArrayList<>();
        for (Domain d : tree) {
            if (d.isSystem(mind)) {

                int res = d.execSystem(mind);
                for (IArgument a : d.getArguments()) {
                    if (a.isEmpty(mind)) {
                        res = -2;
                        break;
                    }
                }

                if (res == 0) {
                    if (d.isAntc()) {
                        d.setCalculated(mind);
                        success = true;
                    } else {
                        block = true;
                    }
                } else if (res == 1) {
                    if (!d.isAntc()) {
                        d.setCalculated(mind);
                        success = true;
                    } else {
                        block = true;
                    }
                }
                if (!block & d.isComplete()) {
                    List<TValue> list = new ArrayList<>();
                    for (TVariable t : d.getArguments().getTVariables(mind)) {
                        list.add(t.getCurrent());
                    }
                    if (!list.isEmpty()) {
                        solves.add(list);
                    }
                }
            }
        }

        if (success && !block) {
            for (Domain d : tree) {
                if (d.isSystem(mind) && !d.isCalculated(mind)) {
                    block = true;
                }
            }
            if (block) {
                for (Domain d : tree) {
                    if (d.isCalculated(mind)) {
                        d.unCalculated(mind);
                    }
                }
            } else if (!solves.isEmpty()) {
                for (List<TValue> list : solves) {
                    mind.addTSolve(list);
                }
            }
        }

        return !block;
    }
}
