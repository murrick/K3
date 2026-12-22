/*
 * MIT License
 *
 * Copyright (c) 2021 Dmitry G. Quznetsov
 */
package org.kanger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.kanger.command.CommandHelpRenderer;
import org.kanger.command.CommandIntent;
import org.kanger.command.CommandInvocation;
import org.kanger.command.CommandRegistry;
import org.kanger.command.SortKey;
import org.kanger.enums.Enums;
import org.kanger.enums.LogMode;
import org.kanger.interfaces.ICause;
import org.kanger.interfaces.IHypothesis;
import org.kanger.interfaces.ILogEntry;
import org.kanger.interfaces.IMind;
import org.kanger.interfaces.IPredicate;
import org.kanger.interfaces.IReactor;
import org.kanger.interfaces.IRule;
import org.kanger.interfaces.ITerm;
import org.kanger.interfaces.IUser;
import org.kanger.interfaces.internal.IContextFederation;
import org.kanger.primitives.Cause;
import org.kanger.primitives.Hypothesis;
import org.kanger.units.Predicate;
import org.kanger.units.Rule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Owns canonical intents that are no longer executed through the legacy
 * QueryProcessor transport.
 *
 * <p>This boundary sits inside {@link WorkspaceStateReactor}, so canonical
 * results receive the same authoritative workspace projection as legacy
 * operations. Existing lifecycle/stop-loss reactors remain below it for every
 * compatibility operation still translated by the ingress adapter.</p>
 *
 * <p>Converged command families delegate semantic state transitions to
 * {@link CanonicalCommandProcessor}. The remaining bindings in this class are
 * narrow read/projection adapters over existing Core capabilities.</p>
 */
final class CanonicalCommandRuntimeReactor implements IReactor<JSONObject> {

    private final IReactor<JSONObject> delegate;
    private final CommandHelpRenderer helpRenderer;
    private final CanonicalCommandProcessor commandProcessor;

    CanonicalCommandRuntimeReactor(IReactor<JSONObject> delegate) {
        this(delegate, new CommandHelpRenderer(), new CanonicalCommandProcessor());
    }

    CanonicalCommandRuntimeReactor(IReactor<JSONObject> delegate,
                                   CommandHelpRenderer helpRenderer) {
        this(delegate, helpRenderer, new CanonicalCommandProcessor());
    }

    CanonicalCommandRuntimeReactor(IReactor<JSONObject> delegate,
                                   CommandHelpRenderer helpRenderer,
                                   CanonicalCommandProcessor commandProcessor) {
        if (delegate == null || helpRenderer == null || commandProcessor == null) {
            throw new IllegalArgumentException(
                    "delegate, helpRenderer and commandProcessor must not be null");
        }
        this.delegate = delegate;
        this.helpRenderer = helpRenderer;
        this.commandProcessor = commandProcessor;
    }

    @Override
    public Object run(JSONObject packet) throws Exception {
        if (!CanonicalCommandIngressReactor.CANONICAL_CONTEXT.equalsIgnoreCase(
                CanonicalCommandIngressReactor.context(packet))) {
            return delegate.run(packet);
        }

        CommandInvocation invocation = CanonicalCommandIngressReactor.invocation(packet);
        if (invocation == null || invocation.isCoreLanguage()) {
            return error("canonical_invocation_missing",
                    "Canonical invocation metadata is missing");
        }

        IUser user = requireUser(packet);
        if (user == null) {
            return error("authentication_required", "User not logged in");
        }
        if (user.getCurrentMind() == null) {
            user.setCurrentMind(new Mind(user));
        }
        IMind mind = user.getCurrentMind();

        JSONObject result;
        switch (invocation.getIntent()) {
            case STATUS:
            case OPTIONS:
            case TIMEZONE:
            case TX_STATUS:
            case TX_START:
            case TX_COMMIT:
            case TX_ROLLBACK:
            case TX_SQUASH:
            case STORAGE_STATUS:
            case STORAGE_USE:
            case STORAGE_CLOSE:
            case STORAGE_DROP:
            case STORAGE_REINDEX:
            case CTX_OPINIONS:
            case CTX_VALUES:
            case CTX_SOLVES:
            case CTX_WHEN:
            case CTX_STATUS:
            case CTX_RULES:
            case CTX_FORK:
            case CTX_PUBLISH:
            case CTX_CONNECT:
            case CTX_DISCONNECT:
            case CTX_SWITCH:
            case CTX_VERSION:
            case CTX_EXPLAIN:
            case CTX_ISOLATED_QUERY:
                result = executeShared(invocation, user);
                break;
            case HELP:
                result = ok()
                        .put("description", helpRenderer.render())
                        .put("dialogue_help", structuredHelp());
                break;
            case RULE_LEVEL:
                result = ruleLevels(packet, mind);
                break;
            case RULE_COMMENT_GET:
                result = ruleComment(mind, invocation, false);
                break;
            case RULE_COMMENT_SET:
                result = ruleComment(mind, invocation, true);
                break;
            case BASE_STATUS:
                result = baseStatus(mind);
                break;
            case RULE_TREE:
                result = baseTree(mind,number(invocation,"id"),false);
                break;
            case RULE_BASE:
                List<JSONObject> baseRules=new ArrayList<JSONObject>();
                for(IRule rule:mind.getRules())if(!rule.isDeleted(mind) && rule.isStored())
                    baseRules.add(new JSONObject(((Rule)rule).createMap(mind)));
                result=ok().put("size",baseRules.size()).put("list",baseRules);
                break;
            case BASE_TREE:
                result = baseTree(mind, number(invocation, "statementId"));
                break;
            case VALUES_ORDER:
                result = valuesOrder(mind, invocation);
                break;
            case SOLUTION_SHOW:
                result = solution(mind, number(invocation, "id"), false);
                break;
            case SOLUTION_TREE:
                result = solution(mind, number(invocation, "id"), true);
                break;
            case WHEN_ACCEPT:
                result = whenAccept(mind, number(invocation, "index"));
                break;
            default:
                result = new JSONObject()
                        .put("result", "error")
                        .put("code", "canonical_intent_not_bound")
                        .put("intent", invocation.getIntent().name())
                        .put("description", "Canonical intent has no runtime binding");
                break;
        }
        return decorate(result, user.getCurrentMind());
    }

    private JSONObject executeShared(CommandInvocation invocation,
                                     IUser user) throws Exception {
        CanonicalCommandProcessor.Result outcome =
                commandProcessor.execute(invocation, user);
        if (!outcome.isHandled()) {
            return error("canonical_intent_not_bound",
                    "Canonical intent has no shared semantic binding");
        }
        JSONObject result = outcome.isSuccess()
                ? ok()
                : new JSONObject().put("result", "error");
        if (!outcome.getDescription().isEmpty()) {
            result.put("description", outcome.getDescription());
        }
        if (invocation.getIntent() == CommandIntent.STATUS) {
            result.put("status", statusSnapshot(
                    CanonicalStatusSnapshot.capture(user, outcome.getMind())));
        }
        CanonicalCommandProcessor.Rejection rejection = outcome.getRejection();
        if (rejection != null) {
            if ("publication_confirmation_required".equals(rejection.getCode())) {
                result.put("result", "confirmation_required")
                        .put(CanonicalCommandIngressReactor.CONFIRMATION_FIELD, new JSONObject()
                                .put("schema", 1).put("prompt", outcome.getDescription()));
            }
            result.put("code", rejection.getCode())
                    .put("reason", rejection.getReason());
            JSONObject detail = new JSONObject()
                    .put("schema", 1)
                    .put("kind", rejection.getCode())
                    .put("target_level", rejection.getTargetLevel())
                    .put("storage", rejection.getStorage() == null
                            ? JSONObject.NULL : rejection.getStorage());
            JSONArray collisions = new JSONArray();
            for (CanonicalCommandProcessor.CollisionWitness witness
                    : rejection.getCollisions()) {
                collisions.put(new JSONObject()
                        .put("left", witness.getLeft())
                        .put("right", witness.getRight()));
            }
            detail.put("collisions", collisions);
            JSONArray actions = new JSONArray();
            for (CanonicalCommandProcessor.ResolutionAction action
                    : rejection.getActions()) {
                JSONObject one = new JSONObject()
                        .put("id", action.getId())
                        .put("description", action.getDescription());
                if (action.getCommand() != null) {
                    one.put("command", action.getCommand());
                }
                actions.put(one);
            }
            detail.put("actions", actions);
            result.put("rejection", detail);
        }
        CanonicalCommandProcessor.TransactionStatus transaction =
                outcome.getTransactionStatus();
        if (transaction != null) {
            result.put("transaction_status", transactionStatus(transaction));
        }
        CanonicalCommandProcessor.StorageStatus storage =
                outcome.getStorageStatus();
        if (storage != null) {
            JSONArray names = new JSONArray();
            for (String name : storage.getNames()) {
                names.put(name);
            }
            result.put("size", names.length())
                    .put("list", names)
                    .put("storage", new JSONObject()
                            .put("schema", 1)
                            .put("used", storage.isUsed())
                            .put("current", storage.isUsed()
                                    ? storage.getCurrent() : JSONObject.NULL)
                            .put("names", names));
            if (storage.isUsed()) {
                result.put("name", storage.getCurrent());
            }
        }
        IContextFederation.Snapshot federation =
                outcome.getFederationSnapshot();
        if (federation != null) {
            result.put("context_federation",
                    federationSnapshot(federation));
        }
        if(outcome.getDmzResult()!=null) {
            org.kanger.interfaces.DmzSourcesQuery.Result saved=outcome.getDmzResult();
            JSONArray opinions=new JSONArray();
            java.util.List<Integer> selected=org.kanger.DmzOpinionSelection.select(saved,
                    (String)invocation.getArgument("locator"),(Long)invocation.getArgument("number"));
            int ordinal=0;
            for(Integer number:selected) {
                org.kanger.interfaces.DmzSourcesQuery.ViewOpinion opinion=saved.viewOpinions.get(number-1);
                JSONObject row=new JSONObject().put("number",invocation.getArgument("number")==null?++ordinal:invocation.getArgument("number"))
                        .put("value",opinion.value==null?JSONObject.NULL:opinion.value);
                if(Boolean.TRUE.equals(invocation.getArgument("tree")))row.put("proofs",savedProofs(opinion.proofs));
                opinions.put(row);
            }
            result.put("dmz_opinions",opinions);
        }
        if (outcome.getContextOpinions() != null)
            result.put("context_opinions", contextOpinions(outcome.getContextOpinions(), invocation.getIntent()));
        if(outcome.getContextRules()!=null) {
            result.put("context_rules", contextRules(outcome.getContextRules()));
        }
        IContextFederation.VersionHistory contextVersion =
                outcome.getContextVersionHistory();
        if (contextVersion != null) {
            result.put(
                    "context_version",
                    contextVersion(contextVersion));
        }

        IContextFederation.ExplainResult contextExplain =
                outcome.getContextExplainResult();
        if (contextExplain != null) {
            result.put(
                    "context_explain",
                    contextExplain(contextExplain));
        }

        IContextFederation.QueryResult federationQuery =
                outcome.getFederationQueryResult();
        if (federationQuery != null) {
            if (invocation.getIntent()
                    == CommandIntent.CTX_ISOLATED_QUERY) {
                result.put(
                        "context_query",
                        contextQuery(
                                federationQuery,
                                String.valueOf(
                                        invocation.getArgument(
                                                "locator"))));
            } else {
                result.put("federation_query",
                        federationQuery(federationQuery));
            }
        }
        return result;
    }

    static JSONObject contextOpinions(Map<String, IContextFederation.Opinion> sources, CommandIntent intent) {
        JSONObject opinions = new JSONObject();
        for (IContextFederation.Opinion opinion : sources.values()) {
            JSONObject view = new JSONObject().put("locator", opinion.getLocator())
                    .put("context_id", opinion.getSource().getContextId().toString())
                    .put("revision", opinion.getSource().getRevision()).put("working", opinion.isWorking())
                    .put("isolated", true).put("configured_by_x", opinion.isConfigured())
                    .put("commune", opinion.getSource().getCommune()==null ? JSONObject.NULL : opinion.getSource().getCommune())
                    .put("commune_members", communeMembers(opinion.getSource().getCommuneMembers()))
                    .put("truth", opinion.getResult().getResultTruth().name());
            if (intent == CommandIntent.CTX_OPINIONS || intent == CommandIntent.CTX_SOLVES) {
                JSONArray solutions = new JSONArray();
                for (IContextFederation.RuleRow solution : opinion.getSolutions()) solutions.put(new JSONObject()
                        .put("id", solution.id).put("statement", solution.statement).put("causes", opinionCauses(solution.causes)));
                view.put("solutions", solutions);
            }
            if (intent == CommandIntent.CTX_OPINIONS || intent == CommandIntent.CTX_VALUES) {
                JSONArray values = new JSONArray();
                for (IContextFederation.ValueRow row : opinion.getResult().getValues()) values.put(new JSONObject(row.getBindings()));
                view.put("values", values);
            }
            if (intent == CommandIntent.CTX_OPINIONS || intent == CommandIntent.CTX_WHEN) {
                JSONArray hypotheses = new JSONArray();
                for (IContextFederation.ProvisionalHypothesis hypothesis : opinion.getResult().getProvisionalHypotheses())
                    hypotheses.put(hypothesis.getStatement());
                view.put("hypotheses", hypotheses);
            }
            opinions.put(opinion.getLocator(), view);
        }
        return opinions;
    }


    private static JSONArray opinionCauses(List<IContextFederation.ProofCause> causes) {
        JSONArray result = new JSONArray();
        for (IContextFederation.ProofCause cause : causes) result.put(new JSONObject()
                .put("commune", cause.commune == null ? JSONObject.NULL : cause.commune)
                .put("commune_members", communeMembers(cause.communeMembers))
                .put("configured_by_x", cause.configuredByX)
                .put("context_id", cause.contextSource == null ? JSONObject.NULL : cause.contextSource.getContextId().toString())
                .put("context_revision", cause.contextSource == null ? JSONObject.NULL : cause.contextSource.getRevision())
                .put("rule_id", cause.ruleId).put("rule", cause.ruleStatement)
                .put("donor_id", cause.donorId == null ? JSONObject.NULL : cause.donorId)
                .put("donor", cause.donorStatement).put("cycle", cause.cycle)
                .put("hypothesis", cause.hypothesis)
                .put("required_for", cause.requiredFor == null ? JSONObject.NULL : cause.requiredFor)
                .put("hypothesis_context_id", cause.hypothesisSource == null ? JSONObject.NULL : cause.hypothesisSource.getContextId().toString())
                .put("hypothesis_revision", cause.hypothesisSource == null ? JSONObject.NULL : cause.hypothesisSource.getRevision())
                .put("causes", opinionCauses(cause.causes)));
        return result;
    }

    private JSONArray contextRules(java.util.List<IContextFederation.RuleBlock> views) {
            JSONArray blocks=new JSONArray();
            for(IContextFederation.RuleBlock block:views) {
                JSONArray rules=new JSONArray();
                for(IContextFederation.RuleRow row:block.rules) rules.put(new JSONObject()
                        .put("id",row.id).put("statement",row.statement).put("generated",row.generated)
                        .put("comment",row.comment).put("tree",new JSONArray(row.tree)));
                blocks.put(new JSONObject().put("locator",block.locator).put("context_id",block.revision.getContextId().toString())
                        .put("revision",block.revision.getRevision()).put("working",block.working).put("configured_by_x",block.configured)
                        .put("commune",block.revision.getCommune()==null ? JSONObject.NULL : block.revision.getCommune())
                        .put("commune_members",communeMembers(block.revision.getCommuneMembers())).put("rules",rules));
            }
            return blocks;
    }

    private static JSONArray communeMembers(List<IContextFederation.Revision> members) {
        JSONArray result = new JSONArray();
        for (IContextFederation.Revision member : members) result.put(new JSONObject()
                .put("context_id", member.getContextId().toString()).put("revision", member.getRevision()));
        return result;
    }

    static JSONObject federationSnapshot(
            IContextFederation.Snapshot snapshot) {
        JSONArray notices=new JSONArray();
        for(IContextFederation.DependencyNotice notice:snapshot.getDependencyNotices()) notices.put(new JSONObject()
                .put("owner_locator",notice.owner.getLocator()).put("owner_context_id",notice.owner.getContextId().toString())
                .put("owner_revision",notice.owner.getRevision()).put("locator",notice.dependency.getLocator())
                .put("context_id",notice.dependency.getContextId().toString()).put("declared_revision",notice.dependency.getRevision())
                .put("status",notice.getStatus()).put("connected_revision",notice.actualRevision==null?JSONObject.NULL:notice.actualRevision));
        JSONArray published=new JSONArray();
        for(IContextFederation.Connection c:snapshot.getPublishedConnections()) published.put(new JSONObject()
                .put("locator",c.getLocator()).put("context_id",c.getTargetContextId().toString()).put("pinned_revision",c.getPinnedRevision()).put("initialization", new JSONArray(c.getInitialization())).put("trust_group", c.getTrustGroup()==null?JSONObject.NULL:c.getTrustGroup()));
        JSONArray connections = new JSONArray();
        for (IContextFederation.Connection connection
                : snapshot.getConnections()) {
            connections.put(new JSONObject()
                    .put("locator", connection.getLocator())
                    .put("context_id",
                            connection.getTargetContextId().toString())
                    .put("pinned_revision",
                            connection.getPinnedRevision())
                    .put("current_revision",
                            connection.getCurrentRevision())
                    .put("newer_revision",
                            connection.hasNewerRevision())
                    .put("pin_policy",
                            connection.getPinPolicy().name())
                    .put("compatibility",
                            connection.getCompatibilityStatus().name())
                    .put("initialization", new JSONArray(connection.getInitialization()))
                    .put("trust_group", connection.getTrustGroup()==null?JSONObject.NULL:connection.getTrustGroup())
                    .put("configured_by_x", !connection.getInitialization().isEmpty())
                    .put("semantic_version",
                            connection.getSemanticVersion()));
        }
        return new JSONObject()
                .put("schema", 1)
                .put("source_context_id",
                        snapshot.getSourceContextId().toString())
                .put("source_revision",
                        snapshot.getSourceRevision())
                .put("connections", connections)
                .put("published_connections",published)
                .put("working_changes",snapshot.hasWorkingChanges())
                .put("dependency_recommendations",notices);
    }

    private JSONArray causalSteps(IContextFederation.Snapshot snapshot, IContextFederation.QueryResult continuation) {
        JSONArray steps = new JSONArray();
        for (IContextFederation.CausalStep step : continuation.getCausalSteps()) {
            JSONArray values = new JSONArray();
            for (IContextFederation.ValueRow row : step.getValues()) values.put(new JSONObject(row.getBindings()));
            JSONArray supplied = new JSONArray();
            for (IContextFederation.EvidenceInjection fact : step.getSuppliedEvidence()) {
                supplied.put(new JSONObject().put("statement", fact.getStatement())
                        .put("supports", explainSources(snapshot, fact.getSupports())));
            }
            JSONArray demands = new JSONArray();
            for (IContextFederation.CausalDemand demand : step.getDemands()) {
                demands.put(new JSONObject().put("parent_query", demand.getParentQuery())
                        .put("child_query", demand.getChildQuery())
                        .put("parent_to_child", new JSONArray(demand.getParentToChild())));
            }
            steps.put(new JSONObject().put("wave", step.getWave()).put("root_query", step.getRootQuery())
                    .put("query", step.getQuery()).put("truth", step.getTruth().name())
                    .put("target", explainSources(snapshot, java.util.Collections.singletonList(step.getTarget())).getJSONObject(0))
                    .put("values", values).put("supplied_evidence", supplied).put("demands", demands));
        }
        return steps;
    }

    private JSONObject contextExplain(
            IContextFederation.ExplainResult explain) {
        IContextFederation.Snapshot snapshot =
                explain.getContext();

        JSONArray pins = new JSONArray();
        for (IContextFederation.Connection connection
                : snapshot.getConnections()) {
            pins.put(
                    new JSONObject()
                            .put("locator",
                                    connection.getLocator())
                            .put("revision",
                                    connection.getPinnedRevision()));
        }

        JSONArray passes = new JSONArray();
        for (IContextFederation.ExplainPass pass
                : explain.getPasses()) {
            IContextFederation.QueryResult continuation =
                    pass.getContinuation();

            JSONArray observations = new JSONArray();
            for (IContextFederation.FrontierObservation observation
                    : continuation.getObservations()) {
                observations.put(
                        new JSONObject()
                                .put("wave",
                                        observation.getWave())
                                .put("query",
                                        observation.getQuerySource())
                                .put("truth",
                                        observation.getTruth().name())
                                .put("true_sources",
                                        explainSources(
                                                snapshot,
                                                observation.getTrueSources()))
                                .put("false_sources",
                                        explainSources(
                                                snapshot,
                                                observation.getFalseSources()))
                                .put("unknown_sources",
                                        explainSources(
                                                snapshot,
                                                observation.getUnknownSources())));
            }

            JSONArray injections = new JSONArray();
            for (IContextFederation.EvidenceInjection injection
                    : continuation.getEvidenceInjections()) {
                JSONObject substitutions =
                        new JSONObject();
                for (Map.Entry<String, String> binding
                        : injection.getSubstitutions()
                                .entrySet()) {
                    substitutions.put(
                            binding.getKey(),
                            binding.getValue());
                }
                injections.put(
                        new JSONObject()
                                .put("statement",
                                        injection.getStatement())
                                .put("substitutions",
                                        substitutions)
                                .put("supports",
                                        explainSources(
                                                snapshot,
                                                injection.getSupports())));
            }

            passes.put(
                    new JSONObject()
                            .put("polarity",
                                    pass.getPolarity().name())
                            .put("resolved",
                                    continuation.isResolved())
                            .put("waves",
                                    continuation.getWaves())
                            .put("evidence_count",
                                    continuation.getEvidenceCount())
                            .put("observations",
                                    observations)
                            .put("injections",
                                    injections)
                            .put("causal_steps", causalSteps(snapshot, continuation)));
        }

        JSONArray values = new JSONArray();
        for (IContextFederation.ValueRow row
                : explain.getValues()) {
            JSONObject bindings = new JSONObject();
            for (Map.Entry<String, String> binding
                    : row.getBindings().entrySet()) {
                bindings.put(
                        binding.getKey(),
                        binding.getValue());
            }
            values.put(bindings);
        }

        JSONArray solutions = new JSONArray();
        for (String solution : explain.getSolutions()) {
            solutions.put(solution);
        }

        return new JSONObject()
                .put("schema", 1)
                .put("source",
                        new JSONObject()
                                .put("locator",
                                        snapshot.getSourceLocator())
                                .put("revision",
                                        snapshot.getSourceRevision()))
                .put("pins", pins)
                .put("local_truth",
                        explain.getLocalTruth().name())
                .put("passes", passes)
                .put("final_truth",
                        explain.getFinalTruth().name())
                .put("values", values)
                .put("solutions", solutions);
    }

    private JSONArray explainSources(
            IContextFederation.Snapshot snapshot,
            java.util.List<IContextFederation.Revision> revisions) {
        JSONArray result = new JSONArray();
        for (IContextFederation.Revision revision
                : revisions) {
            result.put(
                    new JSONObject()
                            .put("locator",
                                    explainLocator(
                                            snapshot,
                                            revision.getContextId()))
                            .put("revision",
                                    revision.getRevision()));
        }
        return result;
    }

    private String explainLocator(
            IContextFederation.Snapshot snapshot,
            java.util.UUID contextId) {
        if (snapshot.getSourceContextId()
                .equals(contextId)) {
            return snapshot.getSourceLocator();
        }
        for (IContextFederation.Connection connection
                : snapshot.getConnections()) {
            if (connection.getTargetContextId()
                    .equals(contextId)) {
                return connection.getLocator();
            }
        }
        return "<unknown-context>";
    }

    private JSONObject contextVersion(
            IContextFederation.VersionHistory history) {
        JSONArray revisions = new JSONArray();
        for (IContextFederation.RevisionVersion revision
                : history.getRevisions()) {
            JSONObject row = new JSONObject()
                    .put("revision",
                            revision.getRevision())
                    .put("description",
                            revision.getDescription())
                    .put("current",
                            revision.getRevision()
                                    == history.getCurrentRevision());
            if (history.hasPinnedRevision()) {
                row.put(
                        "pinned",
                        revision.getRevision()
                                == history.getPinnedRevision());
            } else {
                row.put("pinned", false);
            }
            revisions.put(row);
        }

        JSONObject result = new JSONObject()
                .put("schema", 1)
                .put("locator", history.getLocator())
                .put("context_id",
                        history.getContextId().toString())
                .put("current_revision",
                        history.getCurrentRevision())
                .put("revisions", revisions);
        if (history.hasPinnedRevision()) {
            result.put(
                    "pinned_revision",
                    history.getPinnedRevision());
        }
        return result;
    }

    private JSONObject contextQuery(
            IContextFederation.QueryResult query,
            String locator) {
        JSONArray values = new JSONArray();
        for (IContextFederation.ValueRow row
                : query.getValues()) {
            JSONObject one = new JSONObject();
            for (Map.Entry<String, String> binding
                    : row.getBindings().entrySet()) {
                one.put(
                        binding.getKey(),
                        binding.getValue());
            }
            values.put(one);
        }

        JSONArray hypotheses = new JSONArray();
        for (IContextFederation.ProvisionalHypothesis hypothesis
                : query.getProvisionalHypotheses()) {
            hypotheses.put(new JSONObject()
                    .put("source", revision(hypothesis.getSource()))
                    .put("statement", hypothesis.getStatement()));
        }

        return new JSONObject()
                .put("schema", 1)
                .put("locator", locator)
                .put("resolved", query.isResolved())
                .put("truth", query.getResultTruth().name())
                .put("values", values)
                .put("provisional_hypotheses", hypotheses);
    }

    private JSONObject federationQuery(
            IContextFederation.QueryResult query) {
        JSONArray observations = new JSONArray();
        for (IContextFederation.FrontierObservation observation
                : query.getObservations()) {
            observations.put(new JSONObject()
                    .put("wave", observation.getWave())
                    .put("query", observation.getQuerySource())
                    .put("truth", observation.getTruth().name())
                    .put("true_sources",
                            revisions(observation.getTrueSources()))
                    .put("false_sources",
                            revisions(observation.getFalseSources()))
                    .put("unknown_sources",
                            revisions(observation.getUnknownSources())));
        }

        JSONArray hypotheses = new JSONArray();
        for (IContextFederation.ProvisionalHypothesis hypothesis
                : query.getProvisionalHypotheses()) {
            hypotheses.put(new JSONObject()
                    .put("source", revision(hypothesis.getSource()))
                    .put("statement", hypothesis.getStatement()));
        }

        return new JSONObject()
                .put("schema", 1)
                .put("resolved", query.isResolved())
                .put("waves", query.getWaves())
                .put("evidence_count", query.getEvidenceCount())
                .put("observations", observations)
                .put("provisional_hypotheses", hypotheses);
    }

    private JSONArray revisions(
            List<IContextFederation.Revision> revisions) {
        JSONArray result = new JSONArray();
        for (IContextFederation.Revision revision : revisions) {
            result.put(revision(revision));
        }
        return result;
    }

    private JSONObject revision(
            IContextFederation.Revision revision) {
        return new JSONObject()
                .put("context_id",
                        revision.getContextId().toString())
                .put("revision", revision.getRevision())
                .put("commune", revision.getCommune()==null?JSONObject.NULL:revision.getCommune())
                .put("commune_members", communeMembers(revision.getCommuneMembers()));
    }

    private JSONObject statusSnapshot(CanonicalStatusSnapshot snapshot) {
        JSONObject transaction = new JSONObject()
                .put("level", snapshot.getTransactionLevel())
                .put("compatibility", snapshot.getTransactionCompatibility())
                .put("quiescent", snapshot.isTransactionQuiescent())
                .put("current_pending_children",
                        snapshot.getTransactionCurrentPendingChildCount())
                .put("root_pending_children",
                        snapshot.getTransactionRootPendingChildCount());
        JSONObject levels = new JSONObject()
                .put("current", snapshot.getTransactionLevel())
                .put("mind", snapshot.getMindId())
                .put("root_mind", snapshot.getRootMindId());
        JSONObject core = new JSONObject()
                .put("transaction", transaction)
                .put("levels", levels)
                .put("objects", new JSONObject().put("count", JSONObject.NULL));

        JSONObject storage = new JSONObject()
                .put("current", snapshot.isStorageUsed()
                        ? snapshot.getStorage() : JSONObject.NULL)
                .put("state", snapshot.isStorageUsed() ? "open" : "closed")
                .put("backend", nullable(snapshot.getStorageBackend()))
                .put("bases", metric(snapshot.getStorageBaseCount()))
                .put("records", metric(snapshot.getStorageRecordCount()))
                .put("physical_bytes", metric(snapshot.getStoragePhysicalSizeBytes()))
                .put("wal_pending_bases",
                        metric(snapshot.getStoragePendingRecoveryBaseCount()))
                .put("cache_used_bytes", metric(snapshot.getStorageCacheUsedBytes()))
                .put("cache_max_bytes", metric(snapshot.getStorageCacheMaxBytes()))
                .put("cache_entries", metric(snapshot.getStorageCachedEntryCount()))
                .put("cache_hits", metric(snapshot.getStorageCacheHits()))
                .put("cache_misses", metric(snapshot.getStorageCacheMisses()))
                .put("cache_evictions", metric(snapshot.getStorageCacheEvictions()));

        JSONObject session = new JSONObject()
                .put("user", snapshot.getUserId())
                .put("mind", snapshot.getMindId())
                .put("timezone", nullable(snapshot.getTimeZone()))
                .put("user_dir", nullable(snapshot.getUserDir()))
                .put("database_dir", nullable(snapshot.getDatabaseDir()))
                .put("sources_dir", nullable(snapshot.getSourceDir()));

        JSONObject runtime = new JSONObject()
                .put("version", nullable(snapshot.getKangerVersion()))
                .put("source_branch", nullable(snapshot.getSourceBranch()))
                .put("build_date", nullable(snapshot.getBuildDate()))
                .put("java", nullable(snapshot.getJavaVersion()))
                .put("jvm", nullable(snapshot.getJvmName()))
                .put("uptime_ms", metric(snapshot.getUptimeMillis()))
                .put("heap", new JSONObject()
                        .put("used_bytes", metric(snapshot.getHeapUsedBytes()))
                        .put("committed_bytes",
                                metric(snapshot.getHeapCommittedBytes()))
                        .put("max_bytes", metric(snapshot.getHeapMaxBytes())))
                .put("os", nullable(snapshot.getOsName()))
                .put("arch", nullable(snapshot.getOsArch()));

        return new JSONObject()
                .put("schema", 1)
                .put("core", core)
                .put("storage", storage)
                .put("session", session)
                .put("runtime", runtime);
    }

    private Object nullable(String value) {
        return value == null || value.isEmpty() ? JSONObject.NULL : value;
    }

    private Object metric(long value) {
        return value < 0L ? JSONObject.NULL : Long.valueOf(value);
    }

    private JSONObject transactionStatus(
            CanonicalCommandProcessor.TransactionStatus status) {
        JSONArray levels = new JSONArray();
        for (CanonicalCommandProcessor.TransactionLevelStatus level
                : status.getLevels()) {
            JSONArray collisions = new JSONArray();
            for (CanonicalCommandProcessor.CollisionWitness witness
                    : level.getCollisions()) {
                collisions.put(new JSONObject()
                        .put("left", witness.getLeft())
                        .put("right", witness.getRight()));
            }
            levels.put(new JSONObject()
                    .put("level", level.getLevel())
                    .put("id", level.getId())
                    .put("current", level.isCurrent())
                    .put("compatibility", level.getCompatibility())
                    .put("storage", level.getStorage() == null
                            ? JSONObject.NULL : level.getStorage())
                    .put("collisions", collisions));
        }
        return new JSONObject()
                .put("schema", 1)
                .put("current_level", status.getCurrentLevel())
                .put("storage", status.getStorage() == null
                        ? JSONObject.NULL : status.getStorage())
                .put("levels", levels);
    }

    private JSONObject structuredHelp() {
        JSONArray sections = new JSONArray();
        for (Map.Entry<String, List<CommandRegistry.Definition>> entry
                : helpRenderer.sections().entrySet()) {
            JSONArray commands = new JSONArray();
            for (CommandRegistry.Definition definition : entry.getValue()) {
                JSONArray familySpellings = new JSONArray();
                for (String spelling : definition.getFamilySpellings()) {
                    familySpellings.put(spelling);
                }
                JSONArray aliases = new JSONArray();
                for (String alias : definition.getAliases()) {
                    aliases.put(alias);
                }
                commands.put(new JSONObject()
                        .put("syntax", definition.getSyntax())
                        .put("family_spellings", familySpellings)
                        .put("aliases", aliases)
                        .put("summary", definition.getSummary()));
            }
            sections.put(new JSONObject()
                    .put("name", entry.getKey())
                    .put("commands", commands));
        }
        return new JSONObject()
                .put("schema", 1)
                .put("sections", sections);
    }

    private JSONObject ruleLevels(JSONObject packet, IMind mind) throws Exception {
        JSONObject sourceParameters = SessionSerializingReactor.parameters(packet);
        String token = sourceParameters.optString("token", "");
        JSONArray levels = new JSONArray();
        int total = 0;

        for (long level = mind.getTransactionLevel(); level >= 0; --level) {
            JSONObject parameters = new JSONObject()
                    .put("token", token)
                    .put("rules", "")
                    .put("level", level);
            JSONObject query = new JSONObject().put("body", new JSONObject()
                    .put("context", "query")
                    .put("parameters", parameters));

            Object raw = delegate.run(query);
            if (!(raw instanceof JSONObject)) {
                return error("rule_level_projection_invalid",
                        "Qualified rule level projection did not return JSON");
            }
            JSONObject projected = (JSONObject) raw;
            if (!"OK".equalsIgnoreCase(projected.optString("result", ""))) {
                return projected;
            }

            JSONArray list = projected.optJSONArray("list");
            if (list == null) {
                list = new JSONArray();
            }
            int size = projected.has("size")
                    ? projected.optInt("size", list.length()) : list.length();
            total += size;
            levels.put(new JSONObject()
                    .put("level", level)
                    .put("size", size)
                    .put("list", list));
        }

        return ok()
                .put("schema", 1)
                .put("levels", levels)
                .put("size", total)
                .put("empty", total == 0);
    }

    private JSONObject ruleComment(IMind mind,
                                   CommandInvocation invocation,
                                   boolean set) throws Exception {
        long id = number(invocation, "id");
        IRule rule = mind.getRules().get(id);
        if (rule == null) {
            return error("rule_not_found", "Rule not found " + id);
        }
        if (set) {
            ((Mind)mind).requireWritableContext();
            Object text = invocation.getArgument("text");
            rule.setComment(text == null ? "" : String.valueOf(text));
        }
        return ok()
                .put("id", id)
                .put("comment", rule.getComment());
    }

    private JSONArray savedProofs(java.util.List<org.kanger.interfaces.DmzSourcesQuery.Proof> proofs) {
        JSONArray result=new JSONArray();
        for(org.kanger.interfaces.DmzSourcesQuery.Proof proof:proofs)
            result.put(new JSONObject().put("conclusion",proof.conclusion)
                    .put("context_uuid",proof.source.revision.getContextId().toString())
                    .put("revision",proof.source.revision.getRevision()).put("rule",proof.source.rule)
                    .put("premises",savedProofs(proof.premises)));
        return result;
    }

    private JSONObject baseStatus(IMind mind) throws Exception {
        List<JSONObject> list = new ArrayList<JSONObject>();
        for (IPredicate predicate : mind.getPredicates()) {
            if (predicate.isDeleted(mind)
                    || ((Mind) mind).isSystem(predicate)
                    || predicate.isEmpty(mind)) {
                continue;
            }

            List<JSONObject> statements = new ArrayList<JSONObject>();
            for (IRule rule : mind.getRules()) {
                if (!rule.isDeleted(mind)
                        && rule.isStored()
                        && ((Rule) rule).getPredicateId() == predicate.getId()) {
                    statements.add(new JSONObject(((Rule) rule).createMap(mind)));
                }
            }
            if (!statements.isEmpty()) {
                JSONObject one = new JSONObject(((Predicate) predicate).createMap(mind));
                one.put("statements", statements);
                list.add(one);
            }
        }
        return ok()
                .put("size", list.size())
                .put("list", list);
    }

    private JSONObject baseTree(IMind mind,long id) throws Exception { return baseTree(mind,id,true); }
    private JSONObject baseTree(IMind mind,long id,boolean assertionOnly) throws Exception {
        IRule statement = null;
        for (IRule rule : mind.getRules()) {
            if (rule.getId() == id
                    && !rule.isDeleted(mind)
                    && (!assertionOnly || rule.isStored())) {
                statement = rule;
                break;
            }
        }
        if (statement == null) {
            return error(assertionOnly ? "base_statement_not_found" : "rule_not_found",
                    (assertionOnly ? "Base statement not found " : "Rule not found ") + id);
        }
        JSONObject projected = new JSONObject(((Rule) statement).createMap(mind));
        projected.put("causes", recurseCauses(statement, mind));
        return ok()
                .put("size", 1)
                .put("list", Collections.singletonList(projected));
    }

    @SuppressWarnings("unchecked")
    private JSONObject valuesOrder(IMind mind,
                                   CommandInvocation invocation) throws Exception {
        Object rawKeys = invocation.getArgument("keys");
        if (!(rawKeys instanceof List)) {
            return error("values_order_invalid", "Values SortSpec is missing");
        }
        List<SortKey> keys = (List<SortKey>) rawKeys;
        if (keys.isEmpty()) {
            return error("values_order_invalid", "Values SortSpec is empty");
        }

        boolean hasRows = mind.getValues().iterator().hasNext();
        if (hasRows) {
            for (SortKey key : keys) {
                boolean found = false;
                for (Map<String, ITerm> row : mind.getValues()) {
                    if (row.containsKey(key.getField())) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    return error("values_field_not_found",
                            "Values field not found " + key.getField());
                }
            }
        }

        ValuesOrder[] coreOrder = new ValuesOrder[keys.size()];
        for (int i = 0; i < keys.size(); ++i) {
            SortKey key = keys.get(i);
            coreOrder[i] = key.getDirection() == SortKey.Direction.DESC
                    ? ValuesOrder.desc(key.getField())
                    : ValuesOrder.asc(key.getField());
        }
        List<Map<String, ITerm>> rows = mind.getValues(coreOrder);

        List<List<JSONObject>> list = new ArrayList<List<JSONObject>>();
        for (Map<String, ITerm> row : rows) {
            List<JSONObject> one = new ArrayList<JSONObject>();
            for (Map.Entry<String, ITerm> entry : row.entrySet()) {
                one.add(new JSONObject()
                        .put("name", entry.getKey())
                        .put("value", entry.getValue().getValue()));
            }
            list.add(one);
        }

        List<String> order = new ArrayList<String>();
        for (SortKey key : keys) {
            order.add(key.toString());
        }
        return ok()
                .put("size", list.size())
                .put("list", list)
                .put("order", order);
    }

    private JSONObject solution(IMind mind, long id, boolean tree) throws Exception {
        IRule selected = null;
        for (IRule rule : mind.getSolutions()) {
            if (rule.getId() == id) {
                selected = rule;
                break;
            }
        }
        if (selected == null) {
            return error("solution_not_found", "Solution not found " + id);
        }

        JSONObject projected = new JSONObject(((Rule) selected).createMap(mind));
        if (tree) {
            projected.put("causes", recurseCauses(selected, mind));
            projected.put("context_proof", opinionCauses(org.kanger.ContextProofProjection.solution((Mind) mind, selected).causes));
        }
        return ok()
                .put("size", 1)
                .put("list", Collections.singletonList(projected));
    }

    private JSONObject whenAccept(IMind mind, long index) throws Exception {
        mind.optimizeHypothesis();
        if (index < 0 || index >= mind.getHypothesis().size()) {
            return error("hypothesis_index_out_of_range",
                    "Hypothesis index out of range " + index);
        }

        IHypothesis selected = mind.getHypothesis().get(index);
        JSONObject projection = new JSONObject(((Hypothesis) selected).createMap(mind));
        String source = ((Hypothesis) selected).toAssertionString(mind);
        String statement = String.format("%s;",
                source.replaceAll(String.format("%c", Enums.EOLN), ""));

        Boolean response = ((Mind) mind).queryAccept(statement, null, true);
        JSONObject result = ok()
                .put("index", index)
                .put("hypothesis", projection)
                .put("response", response == null
                        ? "unknown" : (response ? "yes" : "no"));
        ILogEntry log = mind.getCurrentLogRecord(LogMode.ANALYZER);
        if (log != null) {
            result.put("description", log.getRecord());
        }
        return result;
    }

    static List<JSONObject> recurseCauses(IRule rule, IMind mind) throws Exception {
        return recurseCauses(rule, mind, new java.util.HashSet<Long>());
    }

    private static List<JSONObject> recurseCauses(IRule rule, IMind mind,
            java.util.Set<Long> path) throws Exception {
        List<JSONObject> list = new ArrayList<>();
        if (rule == null || !path.add(rule.getId())) return list;
        try {
            for (ICause cause : rule.getCauses()) {
                IRule basis = cause.getRule(mind);
                JSONObject projected = new JSONObject().put("rule", basis == null
                        ? JSONObject.NULL : new JSONObject(((Rule) basis).createMap(mind)));
                List<IRule> donors = cause.getDonors(mind);
                if (donors.size() == 1) {
                    JSONObject donor = projectCauseDonor(cause, donors.get(0), mind, path);
                    projected.put("donor", donor.get("donor")).put("causes", donor.get("causes"));
                    if (donor.optBoolean("cycle")) projected.put("cycle", true);
                } else {
                    List<JSONObject> group = new ArrayList<>();
                    for (IRule donor : donors) group.add(projectCauseDonor(cause, donor, mind, path));
                    projected.put("donors", group);
                }
                list.add(projected);
            }
            return list;
        } finally {
            path.remove(rule.getId());
        }
    }

    private static JSONObject projectCauseDonor(ICause cause, IRule donor, IMind mind,
            java.util.Set<Long> path) throws Exception {
        org.kanger.primitives.Solve legacy = ((Cause) cause).getDonor();
        JSONObject result = new JSONObject().put("donor", donor != null
                ? new JSONObject(((Rule) donor).createMap(mind)) : legacy != null
                ? new JSONObject(legacy.createMap(mind)) : JSONObject.NULL);
        if (donor != null && path.contains(donor.getId())) result.put("cycle", true);
        return result.put("causes", recurseCauses(donor, mind, path));
    }

    private long number(CommandInvocation invocation, String name) {
        return ((Number) invocation.getArgument(name)).longValue();
    }

    private IUser requireUser(JSONObject packet) throws Exception {
        JSONObject parameters = SessionSerializingReactor.parameters(packet);
        String token = parameters.optString("token", "");
        if (token.isEmpty()) {
            return null;
        }
        return UserFactory.getUser(token);
    }

    private JSONObject decorate(JSONObject result, IMind mind) {
        if (result != null && mind != null) {
            result.put("transaction", mind.getTransactionLevel());
            if (!result.has("empty") && !result.has("status")) {
                result.put("empty", mind.isEmptyLevel());
            }
        }
        return result;
    }

    private JSONObject ok() {
        return new JSONObject().put("result", "OK");
    }

    private JSONObject error(String code, String description) {
        return new JSONObject()
                .put("result", "error")
                .put("code", code)
                .put("description", description);
    }
}
