/* MIT License. Copyright (c) 2026 Dmitry G. Quznetsov. */
package org.kanger.storage.dumb2;
import java.util.*;
import org.kanger.*;
import org.kanger.ContextProductionNativeBinding.Snapshot;
import org.kanger.interfaces.IMind;

/** Provider-owned read-only pending-child lease. Never reserves, settles or writes. */
final class ContextPendingProductionSnapshotSession implements AutoCloseable {
    static final class Result {
        final ContextUniversalFamilyInspection.Result inspection;
        final ContextUniversalFamilyAudit.Audit audit;
        private Result(ContextUniversalFamilyInspection.Result inspection,ContextUniversalFamilyAudit.Audit audit) {this.inspection=inspection;this.audit=audit;}
    }
    enum Engine { GROUND, UNIVERSAL, WITNESS }
    /** A detached diagnostic; no later native write may reuse it as authority. */
    static final class Decision {
        final Engine engine;
        final ContextGroundClauseFamily.Evaluation ground;
        final ContextProductionFamilyAssembly.Evaluation witness;
        final Result universal;
        private Decision(Engine engine,ContextGroundClauseFamily.Evaluation ground,ContextProductionFamilyAssembly.Evaluation witness,Result universal) {
            this.engine=engine;this.ground=ground;this.witness=witness;this.universal=universal;
        }
    }
    private final DB provider;
    private final Mind parent,child;
    private Mind retained;
    private ContextProductionInventory retainedInventory;
    private final IMind active;
    private final Thread owner=Thread.currentThread();
    private final int rows;
    private final RevisionRef source;
    private final List<ContextConnection> topology;
    private final ContextProductionInventory parentInventory,childInventory;
    private final List<ContextProductionInventory> foreign;
    private boolean closed;
    private boolean symbolicFamilyQualified;
    private ContextDependentSymbolicCacheSnapshot.Snapshot symbolicLocal;
    private List<ContextDependentSymbolicFamilyInspection.Member> symbolicMembers;
    private ContextDependentRuntimeInspection.Frame dependentRuntime;
    private ContextDependentRuntimeModelInspection.Result dependentRuntimeModels;
    private ContextDependentRuntimeExecution.Result dependentRuntimeExecution;
    private ContextDependentRuntimeBarrierInspection.Result dependentRuntimeBarrier;
    private ContextDependentRuntimeContinuationInspection.Result dependentRuntimeContinuation;
    private ContextDependentRuntimeIterationInspection.Result dependentRuntimeIteration;
    static ContextPendingProductionSnapshotSession open(DB db,Mind proposed,int rows) throws Exception {
        synchronized(db) {return new ContextPendingProductionSnapshotSession(db,proposed,rows);}
    }
    private ContextPendingProductionSnapshotSession(DB db,Mind proposed,int rows) throws Exception {
        if(rows<1 || rows>10000 || proposed==null || !(proposed.getNext() instanceof Mind)) throw new IllegalArgumentException("Bounded actual pending child required");
        provider=db;child=proposed;parent=(Mind)child.getNext();this.rows=rows;active=child.getUser().getCurrentMind();
        retained=parent.requirePendingValidationChild(child);
        requireOwner();source=new RevisionRef(db.getContextId(),db.getRevision());
        topology=Collections.unmodifiableList(new ArrayList<>(db.dmzTopology()));
        Set<UUID> ids=new HashSet<>();ids.add(source.getContextId());
        for(ContextConnection c:topology) if(!ids.add(c.getTarget().getContextId())) throw new IllegalStateException("Distinct initialized pending member contexts required");
        parentInventory=inventory(parent,rows);childInventory=inventory(child,rows);
        retainedInventory=retained==null?null:inventory(retained,rows);
        int remaining=rows-childInventory.rows.size();List<ContextProductionInventory> views=new ArrayList<>();
        for(ContextConnection c:topology) {ContextProductionInventory i=ContextProductionInventory.inspect(c.layer(),c.getTarget().getContextId(),c.getTarget().getRevision(),false,c.getInitialization(),remaining);remaining-=i.rows.size();views.add(i);}
        foreign=Collections.unmodifiableList(views);
        // Reuse the provider's qualified shared native runtime, not raw independent member cuts.
        db.productionExecutionTopology();requireCurrent();
    }
    private void requireOwner() throws Exception {
        if(closed || Thread.currentThread()!=owner || provider.isClosed() || provider.isReadOnly() || ((User)child.getUser()).getData()!=provider
                || child.getUser().getCurrentMind()!=active) throw new IllegalStateException("Active owning writable pending-child lease required");
        if(parent.requirePendingValidationChild(child)!=retained) throw new IllegalStateException("Pending validation ownership scope changed");
    }
    private ContextProductionInventory inventory(Mind mind,int limit) throws Exception {
        return ContextProductionInventory.inspect(mind,source.getContextId(),source.getRevision(),true,Collections.emptyList(),limit);
    }
    void requireCurrent() throws Exception {
        synchronized(provider) {
            requireOwner();
            if(symbolicFamilyQualified){
                ContextDependentSymbolicCacheSnapshot.requireUnrestrictedRuntime(parent);symbolicLocal.requireCurrent(child,childInventory);
                for(int n=0;n<topology.size();n++){ContextDependentSymbolicFamilyInspection.Member member=symbolicMembers.get(n);if(topology.get(n).layer()!=member.actual)throw new IllegalStateException("Qualified symbolic member runtime replaced");member.snapshot.requireCurrent(member.actual,foreign.get(n));}
            }
            if(retained!=null && !retainedInventory.fingerprint.equals(inventory(retained,rows).fingerprint)) throw new IllegalStateException("Retained rollback child inventory changed");
            List<ContextConnection> current=provider.dmzTopology();
            if(!source.getContextId().equals(provider.getContextId()) || source.getRevision()!=provider.getRevision() || !topology.equals(current)) throw new IllegalStateException("Pending physical source revision/topology changed");
            if(!parentInventory.fingerprint.equals(inventory(parent,rows).fingerprint) || !childInventory.fingerprint.equals(inventory(child,rows).fingerprint)) throw new IllegalStateException("Pending parent/child inventory changed");
            for(int n=0;n<topology.size();n++) {ContextConnection c=topology.get(n);
                if(c!=current.get(n)) throw new IllegalStateException("Pending initialized connection instance replaced");
                ContextProductionInventory old=foreign.get(n);
                if(!old.fingerprint.equals(ContextProductionInventory.inspect(c.layer(),old.context,old.revision,false,c.getInitialization(),old.rows.size()).fingerprint)) throw new IllegalStateException("Pending initialized foreign inventory changed");}
        }
    }
    /** Diagnostic only for independent direct pins under the live proposed-write lease. */
    List<ContextProductionCapture.Clause> inspectTerminalSetComposition(Runnable work) throws Exception {
        synchronized (provider) {
            requireCurrent();
            ContextTerminalSetFragment.requireLocalForwardCacheCoverage(child, childInventory, work);
            List<Mind> members = new ArrayList<>();
            for (int i = 0; i < topology.size(); i++) {
                work.run();
                ContextConnection pin = topology.get(i);
                if (pin.getTrustGroup() != null || pin.commune() != null)
                    throw new IllegalStateException("Independent pending members required for terminal set composition");
                Mind member = pin.layer();
                ContextTerminalSetFragment.requireLocalForwardCacheCoverage(member, foreign.get(i), work);
                members.add(member);
            }
            List<ContextProductionCapture.Clause> result = ContextTerminalSetFragment.findSourceAnchoredOppositions(
                    child, childInventory, members, foreign, work);
            requireCurrent();
            return result;
        }
    }

    ContextProductionCapture.ExactAnswerObservation observeProposedAnswers(String query,
            Map<String, Integer> positions, Runnable work) throws Exception {
        synchronized (provider) {
            requireCurrent();
            ContextProductionCapture.ExactAnswerObservation answers =
                    ContextProductionCapture.observePendingExactAnswers(parent, child, query, positions, work);
            requireCurrent();
            return answers;
        }
    }

    List<ContextProductionCapture.Clause> groundProposedSetArgument(long ruleNumber, int branchIndex, String predicate,
            int argumentIndex, SemanticTermSnapshot target, Runnable work) throws Exception {
        synchronized (provider) {
            requireCurrent();
            List<ContextProductionCapture.Clause> clauses = ContextProductionCapture.groundPendingSetArgument(
                    parent, child, ruleNumber, branchIndex, predicate, argumentIndex, target, work);
            requireCurrent();
            return clauses;
        }
    }

    ContextProductionCapture.ExactAnswerObservation observeDirectMemberAnswers(ContextConnection pin, String query,
            Map<String, Integer> positions, Runnable work) throws Exception {
        synchronized (provider) {
            requireCurrent();
            if (topology.stream().noneMatch(connection -> connection == pin)
                    || pin.getTrustGroup() != null || pin.commune() != null)
                throw new IllegalStateException("Exact independent pending member required for answer observation");
            ContextProductionCapture.ExactAnswerObservation answers =
                    ContextProductionCapture.observeLocalExactAnswers(pin.layer(), query, positions, work);
            requireCurrent();
            return answers;
        }
    }

    void requireBaseline(ContextProductionSnapshotSession.Inventory baseline,List<ContextConnection> connections) throws Exception {
        requireNativeBaseline(baseline.x,baseline.foreign,connections);
    }
    void requireNativeBaseline(ContextProductionInventory parent,List<ContextProductionInventory> members,List<ContextConnection> connections) throws Exception {
        synchronized(provider) {
            requireCurrent();
            if(!parentInventory.fingerprint.equals(parent.fingerprint) || foreign.size()!=members.size() || topology.size()!=connections.size())
                throw new IllegalStateException("Native write baseline changed before native validation");
            for(int i=0;i<foreign.size();i++) if(topology.get(i)!=connections.get(i) || !foreign.get(i).fingerprint.equals(members.get(i).fingerprint))
                throw new IllegalStateException("Native write initialized cut changed before native validation");
        }
    }
    private List<Snapshot> bindForeign(int work,int events) throws Exception {
        List<Snapshot> members=new ArrayList<>();
        for(int n=0;n<topology.size();n++) {
            ContextProductionNativeBinding.Result f=ContextProductionNativeBinding.bind(topology.get(n).layer(),foreign.get(n),work,events);
            if(!f.bound)throw new IllegalStateException("Pending foreign binding incomplete: "+f.reason);
            members.add(f.snapshot);
        }
        Map<String,List<Snapshot>> groups=new LinkedHashMap<>();
        for(int n=0;n<topology.size();n++)if(topology.get(n).getTrustGroup()!=null)
            groups.computeIfAbsent(topology.get(n).getTrustGroup(),k->new ArrayList<>()).add(members.get(n));
        Set<String> emitted=new HashSet<>();List<Snapshot> cuts=new ArrayList<>();
        for(int n=0;n<topology.size();n++) {
            String group=topology.get(n).getTrustGroup();
            if(group==null)cuts.add(members.get(n));
            else if(emitted.add(group))cuts.add(ContextProductionNativeBinding.trusted(group,groups.get(group),work));
        }
        return cuts;
    }
    /** Check original member inventories against the provider's qualified execution cuts, not routing aliases. */
    private void requireNativeCuts(List<Snapshot> cuts) throws Exception {
        Map<UUID,ContextProductionInventory> expected=new LinkedHashMap<>();Map<UUID,ContextConnection> connections=new LinkedHashMap<>();
        for(int i=0;i<topology.size();++i){expected.put(topology.get(i).getTarget().getContextId(),foreign.get(i));connections.put(topology.get(i).getTarget().getContextId(),topology.get(i));}
        Set<UUID> seen=new HashSet<>();for(Snapshot cut:cuts)for(Snapshot member:(cut.trustedGroup==null?Collections.singletonList(cut):cut.members)) {
            ContextConnection c=connections.get(member.inventory.context);
            if(c==null||member.inventory!=expected.get(member.inventory.context)||!seen.add(member.inventory.context)||!Objects.equals(c.getTrustGroup(),cut.trustedGroup))throw new IllegalStateException("Different actual initialized native member/cut manifest");
        }
        if(!seen.equals(expected.keySet()))throw new IllegalStateException("Incomplete native member inventory");
        List<ContextConnection> execution=provider.productionExecutionTopology();Set<UUID> routed=new HashSet<>();
        for(ContextConnection c:execution) {
            List<ContextConnection> members=c.commune()==null?Collections.singletonList(c):c.commune().members();
            for(ContextConnection member:members) {
                ContextConnection actual=connections.get(member.getTarget().getContextId());
                // Commune cache intentionally reuses equivalent pinned knowledge across recertified connections.
                if(actual==null||!routed.add(member.getTarget().getContextId())||!actual.getTargetLocation().equals(member.getTargetLocation())||!actual.getTarget().equals(member.getTarget())||!actual.getInitialization().equals(member.getInitialization())||!actual.getCertificate().getSemanticVersion().equals(member.getCertificate().getSemanticVersion())||!Objects.equals(c.getTrustGroup(),actual.getTrustGroup())||!Objects.equals(c.getTrustGroup(),member.getTrustGroup()))throw new IllegalStateException("Different qualified native runtime member/pin mapping");
            }
        }
        if(!routed.equals(expected.keySet()))throw new IllegalStateException("Incomplete qualified native runtime mapping");
    }
    /** Bind a diagnostic rule occurrence to the persisted parent or an exact direct pin. */
    void requireOriginalProducer(RevisionRef revision, long nativeRule, String origin) throws Exception {
        synchronized (provider) {
            requireCurrent();
            if (source.equals(revision)) {
                requireOriginalProducer(parentInventory, nativeRule, origin);
                return;
            }
            for (int i = 0; i < topology.size(); i++) {
                ContextConnection connection = topology.get(i);
                if (connection.getTarget().equals(revision)
                        && connection.getTrustGroup() == null && connection.getInitialization().isEmpty()) {
                    requireOriginalProducer(foreign.get(i), nativeRule, origin);
                    return;
                }
            }
            throw new IllegalStateException("Expected the pending parent revision or an uninitialized direct pin");
        }
    }

    private static void requireOriginalProducer(ContextProductionInventory inventory, long nativeRule, String origin) {
        for (ContextProductionInventory.Row row : inventory.primary) {
            if (row.nativeRule == nativeRule && !row.query && origin != null && origin.equals(row.origin)) {
                return;
            }
        }
        throw new IllegalStateException("Original producer does not match the leased rule occurrence");
    }

    /** Bind a concrete diagnostic premise to the sole original added by this live child. */
    void requireSinglePrimaryAppend(String statement) throws Exception {
        synchronized (provider) {
            requireCurrent();
            Map<Long, ContextProductionInventory.Row> originals = new LinkedHashMap<>();
            for (ContextProductionInventory.Row row : parentInventory.primary) {
                originals.put(row.nativeRule, row);
            }
            int additions = 0;
            for (ContextProductionInventory.Row row : childInventory.primary) {
                ContextProductionInventory.Row old = originals.remove(row.nativeRule);
                if (old == null) {
                    if (statement == null || !statement.equals(row.origin)) {
                        throw new IllegalStateException("Different pending original assertion");
                    }
                    additions++;
                } else if (!Objects.equals(old.origin, row.origin) || !old.nativeDigest.equals(row.nativeDigest)) {
                    throw new IllegalStateException("Pending append changed an existing original");
                }
            }
            if (!originals.isEmpty() || additions != 1) {
                throw new IllegalStateException("Exactly one preserved-original append required");
            }
        }
    }

    /** Fresh proof of the actual append and all independent physical members under this live lease. */
    int requireSymbolicFamily(String statement) throws Exception {
        synchronized(provider) {
            requireCurrent();
            try {
                requireSinglePrimaryAppend(statement);
                ContextDependentSymbolicCacheSnapshot.Result local=ContextDependentSymbolicCacheSnapshot.capture(child,childInventory);
                if(local.status!=ContextDependentSymbolicCacheSnapshot.Status.BOUND)throw new IllegalStateException("Pending local symbolic proof incomplete: "+local.reason);
                List<ContextDependentSymbolicFamilyInspection.Member> members=new ArrayList<>();
                Map<UUID,ContextProductionInventory> inventories=new HashMap<>();inventories.put(childInventory.context,childInventory);
                for(int n=0;n<topology.size();n++){
                    ContextConnection connection=topology.get(n);
                    if(connection.getTrustGroup()!=null||connection.commune()!=null)throw new IllegalStateException("Pending symbolic qualification requires independent direct members");
                    Mind actual=connection.layer();ContextProductionInventory inventory=foreign.get(n);
                    ContextDependentSymbolicCacheSnapshot.Result warm=ContextDependentSymbolicCacheSnapshot.capture(actual,inventory);
                    if(warm.status!=ContextDependentSymbolicCacheSnapshot.Status.BOUND)throw new IllegalStateException("Pending foreign symbolic proof incomplete: "+warm.reason);
                    ContextConnection cold=new ContextConnection(connection.getTargetLocation(),connection.getTarget(),connection.getCertificate(),connection.getInitialization(),null);
                    try{
                        Mind replay=cold.layer();ContextProductionInventory coldInventory=ContextProductionInventory.inspect(replay,inventory.context,inventory.revision,false,cold.getInitialization(),rows);
                        ContextDependentSymbolicCacheSnapshot.Result proof=ContextDependentSymbolicCacheSnapshot.capture(replay,coldInventory);
                        if(proof.status!=ContextDependentSymbolicCacheSnapshot.Status.BOUND)throw new IllegalStateException("Pending cold member proof incomplete: "+proof.reason);
                        ContextDependentSymbolicCacheEquivalence.verify(actual,warm.snapshot,replay,proof.snapshot);
                    }finally{cold.closeLayer();}
                    members.add(new ContextDependentSymbolicFamilyInspection.Member(actual,warm.snapshot));inventories.put(inventory.context,inventory);
                }
                ContextDependentModelSearchInspection.Result result=ContextDependentSymbolicFamilyInspection.inspect(child,local.snapshot,members);
                requireCurrent();ContextDependentFamilyOutcome.requireModelled(result,provider.symbolicFamilyNames(),inventories);symbolicLocal=local.snapshot;symbolicMembers=Collections.unmodifiableList(new ArrayList<>(members));symbolicFamilyQualified=true;return childInventory.generated.size();
            }finally{requireCurrent();}
        }
    }
    /** Read-only dependent proof of this actual local child, not family qualification or writer authority.
     * All existing parent/retained/physical-member guards remain strict. Arena substitutions do not mutate the child. */
    ContextDependentReplayInspection.Result inspectDependentLocal(ContextDependentReplayInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();
            if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Dependent diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();
                return ContextDependentReplayInspection.inspect(child,childInventory,request);
            } finally {requireCurrent();}
        }
    }
    /** Typed productions stay in a private owned candidate; no write/full-family eligibility is returned. */
    ContextDependentProductionInspection.Result inspectDependentProductions(ContextDependentProductionInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Production diagnostic rows must match owning lease");
            try {provider.productionExecutionTopology();return ContextDependentProductionInspection.inspect(child,childInventory,request);}
            finally {requireCurrent();}
        }
    }
    /** Capture only original knowledge plus a checked recipe; generated units are rebuilt after reopen. */
    ContextDependentProductionReplay.Saved captureDependentProductions(ContextDependentProductionInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Production replay rows must match owning lease");
            try {provider.productionExecutionTopology();return ContextDependentProductionReplay.capture(child,childInventory,request);}
            finally {requireCurrent();}
        }
    }
    /** Every independent target separately; all actual physical TRUST members form one cut. */
    ContextDependentCutInspection.Result inspectDependentCuts(ContextDependentCutInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentCutInspection.inspect(new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** Explicit synchronous dependent recipes under the unchanged owning lease. */
    ContextDependentRoundInspection.Result inspectDependentRounds(ContextDependentRoundInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentRoundInspection.inspect(new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** Exhaustive supported residual applications over one frozen finite input barrier. */
    ContextDependentRoundInspection.Discovery discoverDependentRound(ContextDependentRoundInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentRoundInspection.discoverNext(new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** Automatic bounded residual-unit iteration under the unchanged owning lease. */
    ContextDependentIterationInspection.Result iterateDependentRounds(ContextDependentIterationInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentIterationInspection.inspect(new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** Bind exact incoming native append to checked base/proposed dependent cycles and causal Sources. */
    ContextDependentCandidateInspection.Result inspectDependentCandidate(ContextDependentCandidateInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentCandidateInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** One fresh actual append with separate base/proposed original and frozen-final model audits. */
    ContextDependentCandidateModelInspection.Result inspectDependentCandidateModels(ContextDependentCandidateModelInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentCandidateModelInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** Prepare a provider-owned typed product overlay; never publish model guesses or native Terms. */
    ContextDependentRuntimeInspection.Result prepareDependentRuntime(ContextDependentRuntimeInspection.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.qualification.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentRuntimeInspection.Result result=ContextDependentRuntimeInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();dependentRuntime=result.frame;return result;
            } catch(Exception failure){dependentRuntime=null;throw failure;}
        }
    }
    /** Fresh projection and direct indexed-runtime truth audit, under this actual owning lease. */
    ContextDependentRuntimeModelInspection.Result prepareDependentRuntimeModels(ContextDependentRuntimeModelInspection.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.projection.qualification.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentRuntimeModelInspection.Result result=ContextDependentRuntimeModelInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();dependentRuntime=result.frame;if(result.status==ContextDependentRuntimeModelInspection.Status.RUNTIME_MODELLED_PENDING)dependentRuntimeModels=result;return result;
            } catch(Exception failure){dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;throw failure;}
        }
    }
    /** Fresh checked runtime plus explicit native residual execution; outputs remain local proof data. */
    ContextDependentRuntimeExecution.Result prepareDependentRuntimeExecution(ContextDependentRuntimeExecution.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.preparation.projection.qualification.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentRuntimeExecution.Result result=ContextDependentRuntimeExecution.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();if(result.status==ContextDependentRuntimeExecution.Status.EXECUTED_PENDING){dependentRuntimeExecution=result;dependentRuntimeModels=result.preparation;dependentRuntime=result.preparation.frame;}return result;
            } catch(Exception failure){dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;throw failure;}
        }
    }
    /** Complete fresh execution plus producing/receiving replay and receiving model audits. */
    ContextDependentRuntimeBarrierInspection.Result prepareDependentRuntimeBarrier(ContextDependentRuntimeBarrierInspection.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.execution.preparation.projection.qualification.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentRuntimeBarrierInspection.Result result=ContextDependentRuntimeBarrierInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();if(result.status==ContextDependentRuntimeBarrierInspection.Status.RECEIVED_PENDING)dependentRuntimeBarrier=result;return result;
            } catch(Exception failure){dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;throw failure;}
        }
    }
    /** Fresh received-family runtime plus a second complete producing/receiving execution cycle. */
    ContextDependentRuntimeContinuationInspection.Result prepareDependentRuntimeContinuation(ContextDependentRuntimeContinuationInspection.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.first.execution.preparation.projection.qualification.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentRuntimeContinuationInspection.Result result=ContextDependentRuntimeContinuationInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();if(result.status==ContextDependentRuntimeContinuationInspection.Status.CONTINUED_PENDING)dependentRuntimeContinuation=result;return result;
            } catch(Exception failure){dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;throw failure;}
        }
    }
    ContextDependentRuntimeIterationInspection.Result prepareDependentRuntimeIteration(ContextDependentRuntimeIterationInspection.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.preparation.projection.qualification.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentRuntimeIterationInspection.Result result=ContextDependentRuntimeIterationInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();if(result.status==ContextDependentRuntimeIterationInspection.Status.STABLE_PENDING)dependentRuntimeIteration=result;return result;
            } catch(Exception failure){dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;throw failure;}
        }
    }
    ContextDependentConstructedIterationInspection.Result prepareDependentConstructedIteration(ContextDependentConstructedIterationInspection.Request request) throws Exception {
        synchronized(provider) {
            requireOwner();dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;requireCurrent();if(request==null||request.startup.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                ContextDependentConstructedIterationInspection.Result result=ContextDependentConstructedIterationInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
                requireCurrent();if(result.status==ContextDependentConstructedIterationInspection.Status.STABLE_PENDING)dependentRuntimeIteration=result.iteration;return result;
            } catch(Exception failure){dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;throw failure;}
        }
    }
    ContextDependentRuntimeIterationInspection.Result dependentRuntimeIteration(UUID epoch)throws Exception{
        synchronized(provider){requireCurrent();if(dependentRuntimeIteration==null||epoch==null||!epoch.equals(dependentRuntimeIteration.epoch))throw new IllegalStateException("Exact current owned runtime iteration epoch required");return dependentRuntimeIteration;}
    }
    ContextDependentRuntimeContinuationInspection.Result dependentRuntimeContinuation(UUID epoch)throws Exception{
        synchronized(provider){requireCurrent();if(dependentRuntimeContinuation==null||epoch==null||!epoch.equals(dependentRuntimeContinuation.epoch))throw new IllegalStateException("Exact current owned continuation epoch required");return dependentRuntimeContinuation;}
    }
    ContextDependentRuntimeBarrierInspection.Result dependentRuntimeBarrier(UUID epoch)throws Exception{
        synchronized(provider){requireCurrent();if(dependentRuntimeBarrier==null||epoch==null||!epoch.equals(dependentRuntimeBarrier.epoch))throw new IllegalStateException("Exact current owned receiving-barrier epoch required");return dependentRuntimeBarrier;}
    }
    ContextDependentRuntimeExecution.Result dependentRuntimeExecution(UUID id)throws Exception{
        synchronized(provider){requireCurrent();if(dependentRuntimeExecution==null||dependentRuntimeModels!=dependentRuntimeExecution.preparation||dependentRuntimeModels.frame!=dependentRuntime||id==null||!dependentRuntime.id.equals(id))throw new IllegalStateException("Exact current executed owning runtime required");return dependentRuntimeExecution;}
    }
    /** Only a fresh successful runtime truth preparation supplies this live audit. */
    ContextDependentRuntimeModelInspection.Result dependentRuntimeModels(UUID id)throws Exception{
        synchronized(provider){requireCurrent();if(dependentRuntimeModels==null||dependentRuntimeModels.frame!=dependentRuntime||id==null||!dependentRuntime.id.equals(id))throw new IllegalStateException("Exact current model-audited owning runtime required");return dependentRuntimeModels;}
    }
    /** Current owned frame only; detached frame ids are not reusable after replacement/close/mutation. */
    ContextDependentRuntimeInspection.Frame dependentRuntime(UUID id)throws Exception {
        synchronized(provider){requireCurrent();if(dependentRuntime==null||id==null||!dependentRuntime.id.equals(id))throw new IllegalStateException("Exact current owning runtime frame required");return dependentRuntime;}
    }
    /** Supplied all-value model audit over fresh original and actual frozen-carrier state. */
    ContextDependentModelInspection.Result inspectDependentModels(ContextDependentModelInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentModelInspection.inspect(new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    ContextDependentModelSearchInspection.Result inspectDependentModelSearch(ContextDependentModelSearchInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentModelSearchInspection.inspect(new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    ContextDependentConstructedStartupInspection.Result inspectDependentConstructedStartup(ContextDependentConstructedStartupInspection.Request request) throws Exception {
        synchronized(provider) {
            requireCurrent();if(request==null||request.append.iteration.policy.rows!=rows)throw new IllegalArgumentException("Cut diagnostic rows must match owning lease");
            try {
                provider.productionExecutionTopology();List<ContextDependentCutInspection.Cut> cuts=new ArrayList<>();Map<String,List<ContextDependentCutInspection.Member>> groups=new LinkedHashMap<>();
                for(int i=0;i<topology.size();i++){ContextConnection connection=topology.get(i);ContextDependentCutInspection.Member member=new ContextDependentCutInspection.Member(connection.layer(),foreign.get(i));String group=connection.getTrustGroup();if(group==null)cuts.add(new ContextDependentCutInspection.Cut(null,Collections.singletonList(member)));else groups.computeIfAbsent(group,k->new ArrayList<>()).add(member);}
                for(Map.Entry<String,List<ContextDependentCutInspection.Member>> group:groups.entrySet())cuts.add(new ContextDependentCutInspection.Cut(group.getKey(),group.getValue()));
                return ContextDependentConstructedStartupInspection.inspect(new ContextDependentCutInspection.Member(parent,parentInventory),new ContextDependentCutInspection.Member(child,childInventory),cuts,request);
            }finally{requireCurrent();}
        }
    }
    /** Read-only ACTUAL prepared child, including whole batches; never stage/append it again. */
    ContextNativeBranchInspection.Result inspectNative(ContextNativeCandidateInspection.Limits limits) throws Exception {
        synchronized(provider) {
            requireCurrent();if(limits==null||limits.rows!=rows)throw new IllegalArgumentException("Native pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,limits.preparation,limits.events);
                if(!x.bound)throw new IllegalStateException("Pending native whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(limits.preparation,limits.events);requireNativeCuts(cuts);
                return ContextNativeBranchInspection.inspect(x.snapshot,cuts,limits);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Sealed fresh native refusal gate; SCOPED_READY still requires full-family eligibility. */
    ContextNativePendingGuard.Result qualifyNative(ContextNativeCandidateInspection.Limits limits) throws Exception {
        synchronized(provider) {
            requireCurrent();if(limits==null||limits.rows!=rows)throw new IllegalArgumentException("Native pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,limits.preparation,limits.events);
                if(!x.bound)throw new IllegalStateException("Pending native binding incomplete: "+x.reason);
                cuts=bindForeign(limits.preparation,limits.events);requireNativeCuts(cuts);
                return ContextNativePendingGuard.inspect(x.snapshot,cuts,limits);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Actual whole signed child under unchanged pending/retained/native-cut currentness guards. */
    ContextSignedBranchInspection.Result inspectSigned(ContextSignedCandidateInspection.Limits limits) throws Exception {
        synchronized(provider) {
            requireCurrent();if(limits==null||limits.rows!=rows)throw new IllegalArgumentException("Signed pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,limits.preparation,limits.events);
                if(!x.bound)throw new IllegalStateException("Pending signed whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(limits.preparation,limits.events);requireNativeCuts(cuts);
                return ContextSignedBranchInspection.inspect(x.snapshot,cuts,limits);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Actual whole signed child under unchanged pending/retained/native-cut currentness guards. */
    ContextSignedPendingGuard.Result qualifySigned(ContextSignedCandidateInspection.Limits limits) throws Exception {
        synchronized(provider) {
            requireCurrent();if(limits==null||limits.rows!=rows)throw new IllegalArgumentException("Signed pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,limits.preparation,limits.events);
                if(!x.bound)throw new IllegalStateException("Pending signed whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(limits.preparation,limits.events);requireNativeCuts(cuts);
                return ContextSignedPendingGuard.inspect(x.snapshot,cuts,limits);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Fresh actual original+final model diagnostic; historical receipts are NEVER inputs. */
    ContextSignedModelInspection.Result inspectSignedModel(List<SemanticTermSnapshot> basis,ContextSignedModelInspection.Limits limits) throws Exception {
        synchronized(provider) {
            requireCurrent();if(limits==null||limits.nativeLimits.rows!=rows)throw new IllegalArgumentException("Model pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextSignedCandidateInspection.Limits nativeLimits=limits.nativeLimits;
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,nativeLimits.preparation,nativeLimits.events);
                if(!x.bound)throw new IllegalStateException("Pending model whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(nativeLimits.preparation,nativeLimits.events);requireNativeCuts(cuts);
                return ContextSignedModelInspection.inspect(x.snapshot,cuts,basis,limits);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Fresh bounded unary-model qualification; historical receipts are NEVER inputs. */
    ContextSignedModelGuard.Result qualifySignedModel(List<SemanticTermSnapshot> basis,ContextSignedModelInspection.Limits limits) throws Exception {
        synchronized(provider) {
            requireCurrent();if(limits==null||limits.nativeLimits.rows!=rows)throw new IllegalArgumentException("Model pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextSignedCandidateInspection.Limits nativeLimits=limits.nativeLimits;
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,nativeLimits.preparation,nativeLimits.events);
                if(!x.bound)throw new IllegalStateException("Pending model whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(nativeLimits.preparation,nativeLimits.events);requireNativeCuts(cuts);
                return ContextSignedModelGuard.inspect(x.snapshot,cuts,basis,limits);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Fresh bounded unary-model qualification; historical receipts are NEVER inputs. */
    ContextSignedModelGuard.Result qualifyAutomaticSignedModel(ContextSignedModelInspection.Automatic automatic) throws Exception {
        synchronized(provider) {
            ContextSignedModelInspection.Limits limits=automatic==null?null:automatic.model;
            requireCurrent();if(limits==null||limits.nativeLimits.rows!=rows)throw new IllegalArgumentException("Model pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextSignedCandidateInspection.Limits nativeLimits=limits.nativeLimits;
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,nativeLimits.preparation,nativeLimits.events);
                if(!x.bound)throw new IllegalStateException("Pending model whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(nativeLimits.preparation,nativeLimits.events);requireNativeCuts(cuts);
                return ContextSignedModelGuard.inspectAutomatic(x.snapshot,cuts,automatic);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    /** Fresh bounded unary-model qualification; historical receipts are NEVER inputs. */
    ContextSignedModelInspection.Result inspectAutomaticSignedModel(ContextSignedModelInspection.Automatic automatic) throws Exception {
        synchronized(provider) {
            ContextSignedModelInspection.Limits limits=automatic==null?null:automatic.model;
            requireCurrent();if(limits==null||limits.nativeLimits.rows!=rows)throw new IllegalArgumentException("Model pending row bound must match owning lease");
            List<Snapshot> cuts=null;
            try {
                ContextSignedCandidateInspection.Limits nativeLimits=limits.nativeLimits;
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,nativeLimits.preparation,nativeLimits.events);
                if(!x.bound)throw new IllegalStateException("Pending model whole-X binding incomplete: "+x.reason);
                cuts=bindForeign(nativeLimits.preparation,nativeLimits.events);requireNativeCuts(cuts);
                return ContextSignedModelInspection.inspectAutomatic(x.snapshot,cuts,automatic);
            } finally {requireCurrent();if(cuts!=null)requireNativeCuts(cuts);}
        }
    }
    ContextProductionFamilyAssembly.Evaluation inspectWitness(int rounds,int depth,int work,int events) throws Exception {
        synchronized(provider) {
            requireCurrent();
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,work,events);
                if(!x.bound) throw new IllegalStateException("Pending witness X binding incomplete: "+x.reason);
                List<Snapshot> bound=bindForeign(work,events);
                ContextProductionFamilyAssembly.Result family=ContextProductionFamilyAssembly.assemble(x.snapshot,bound,work);
                if(!family.assembled) throw new IllegalStateException("Pending witness family incomplete: "+family.reason);
                return family.artifact.evaluate(rounds,depth,work,events);
            } finally {requireCurrent();}
        }
    }
    ContextGroundClauseFamily.Evaluation inspectGround(int rounds,int local,int depth,int work,int events,int probes,int models) throws Exception {
        return inspectGround(rounds,local,depth,work,events,probes,models,ContextOrdinaryResidualRounds.LedgerLimits.DEFAULT);
    }
    ContextGroundClauseFamily.Evaluation inspectGround(int rounds,int local,int depth,int work,int events,int probes,int models,ContextOrdinaryResidualRounds.LedgerLimits ledgerLimits) throws Exception {
        if(ledgerLimits==null) throw new IllegalArgumentException("Explicit ground ledger limits required");
        synchronized(provider) {
            requireCurrent();
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,work,events);
                if(!x.bound) throw new IllegalStateException("Pending ground X binding incomplete: "+x.reason);
                List<Snapshot> bound=bindForeign(work,events);
                return ContextGroundClauseFamily.evaluate(x.snapshot,bound,rounds,local,depth,work,events,probes,models,ledgerLimits);
            } finally {requireCurrent();}
        }
    }
    Result inspect(int rounds,int local,int depth,int instances,int models,int preparation,int events,int work,int auditWork) throws Exception {
        if(rounds<1 || local<1 || depth<0 || instances<1 || models<1 || preparation<1 || events<1 || work<1 || auditWork<1) throw new IllegalArgumentException("Bounded pending inspection required");
        synchronized(provider) {
            requireCurrent();
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,preparation,events);
                if(!x.bound) throw new IllegalStateException("Pending X binding incomplete: "+x.reason);
                List<Snapshot> bound=bindForeign(preparation,events);
                ContextUniversalFamilyInspection.Result result=ContextUniversalFamilyInspection.inspect(x.snapshot,bound,rounds,local,depth,instances,models,work);
                ContextUniversalFamilyAudit.Audit checked=ContextUniversalFamilyAudit.audit(result,x.snapshot,bound,depth,instances,auditWork);
                return new Result(result,checked);
            } finally {requireCurrent();}
        }
    }
    Decision inspectAutomatic(int rounds,int local,int depth,int instances,int models,int preparation,int events,int work,int audit,int probes) throws Exception {
        if(rounds<1 || local<1 || depth<0 || instances<1 || models<1 || preparation<1 || events<1 || work<1 || audit<1 || probes<1)
            throw new IllegalArgumentException("Bounded automatic pending qualification required");
        synchronized(provider) {
            requireCurrent();
            try {
                ContextProductionNativeBinding.Result x=ContextProductionNativeBinding.bind(child,childInventory,preparation,events);
                if(!x.bound) throw new IllegalStateException("Pending X binding incomplete: "+x.reason);
                List<Snapshot> bound=bindForeign(preparation,events);
                return inspectBoundFamily(x.snapshot,bound,rounds,local,depth,instances,models,events,work,audit,probes);
            } finally {requireCurrent();}
        }
    }
    static Decision inspectBoundFamily(Snapshot source,List<Snapshot> bound,int rounds,int local,
            int depth,int instances,int models,int events,int work,int audit,int probes) throws Exception {
        List<Snapshot> complete=new ArrayList<>(bound);complete.add(source);
        boolean witnesses=false,variables=false;int remaining=work;
        for(Snapshot snapshot:complete) for(ContextProductionNativeBinding.Entry entry:snapshot.primary) {
            if(--remaining<0) throw new IllegalStateException("Pending engine selection work limit");
            witnesses|=entry.kind==ContextProductionNativeBinding.Kind.WITNESS_BUNDLE;
            for(ContextProductionCapture.Clause clause:entry.clauses) {
                if(--remaining<0) throw new IllegalStateException("Pending engine selection work limit");
                variables|=!clause.variables.isEmpty();
            }
        }
        if(witnesses) {
            ContextProductionFamilyAssembly.Result family=ContextProductionFamilyAssembly.assemble(source,bound,work);
            if(!family.assembled) throw new IllegalStateException("Pending witness family incomplete: "+family.reason);
            return new Decision(Engine.WITNESS,null,family.artifact.evaluate(rounds,depth,work,events),null);
        }
        if(!variables) return new Decision(Engine.GROUND,ContextGroundClauseFamily.evaluate(source,bound,rounds,local,depth,work,events,probes,models),null,null);
        ContextUniversalFamilyInspection.Result inspected=ContextUniversalFamilyInspection.inspect(source,bound,rounds,local,depth,instances,models,work);
        ContextUniversalFamilyAudit.Audit checked=ContextUniversalFamilyAudit.audit(inspected,source,bound,depth,instances,audit);
        return new Decision(Engine.UNIVERSAL,null,null,new Result(inspected,checked));
    }

    @Override public void close() {synchronized(provider) {dependentRuntime=null;dependentRuntimeModels=null;dependentRuntimeExecution=null;dependentRuntimeBarrier=null;dependentRuntimeContinuation=null;dependentRuntimeIteration=null;closed=true;}}
}
