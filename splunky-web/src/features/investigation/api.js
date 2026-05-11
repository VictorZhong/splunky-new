import { config } from "@/app/config";
import { authHeaders } from "@/features/auth/sessionApi";
export class QueryApiError extends Error {
    variant;
    context;
    constructor(variant, message, context) {
        super(message);
        this.variant = variant;
        this.context = context;
    }
}
export async function startInvestigation(input) {
    const body = {
        rawText: input.rawText,
        selectedInputTypes: [],
        timeRange: input.timeRangeFrom
            ? {
                label: input.timeRangeLabel ?? "Custom",
                from: input.timeRangeFrom,
                to: input.timeRangeTo ?? new Date().toISOString(),
                timezone: { label: "UTC", offset: "+00:00" },
            }
            : null,
        apiName: input.apiName ?? null,
    };
    const res = await fetch(`${config.apiBaseUrl}/investigations`, {
        method: "POST",
        headers: authHeaders(),
        body: JSON.stringify(body),
    });
    if (res.status === 401)
        throw new QueryApiError("auth-expired", "Splunk session expired");
    if (res.status === 408)
        throw new QueryApiError("query-timeout", "Splunk query timed out");
    if (res.status === 422)
        throw new QueryApiError("query-unparseable", "Need a bit more to go on", input.rawText);
    if (!res.ok)
        throw new Error(`Backend error ${res.status}`);
    const data = (await res.json());
    const result = mapInvestigation(data);
    if (result.resultCount === 0) {
        throw new QueryApiError("zero-results", "Splunk returned 0 logs");
    }
    return {
        investigationId: data.id,
        result,
        conversation: mapConversation(data.conversation),
    };
}
export async function getInvestigation(investigationId) {
    const res = await fetch(`${config.apiBaseUrl}/investigations/${investigationId}`, {
        method: "GET",
        headers: authHeaders(),
    });
    if (res.status === 401)
        throw new QueryApiError("auth-expired", "Splunk session expired");
    if (res.status === 404)
        throw new Error("Investigation not found");
    if (!res.ok)
        throw new Error(`Backend error ${res.status}`);
    const data = (await res.json());
    return {
        investigationId: data.id,
        result: mapInvestigation(data),
        conversation: mapConversation(data.conversation),
    };
}
function mapInvestigation(inv) {
    const result = inv.activeResult;
    const logs = result?.rawLogs?.map((r) => ({
        id: r.id,
        ts: r.timestamp,
        level: r.level,
        service: r.service,
        message: r.message,
        fields: r.fields,
    })) ?? [];
    const queries = result?.queries?.map((q) => ({
        id: q.id,
        spl: q.spl,
        reason: q.reason,
        resultCount: q.resultCount,
        durationMs: q.executionDurationMs,
    })) ?? [];
    const aiSummary = result?.summary
        ? {
            badge: mapBadge(result.summary.status),
            confidence: mapConfidence(result.summary.confidence),
            headline: result.summary.rootCauseHypothesis ?? "Investigation complete.",
            findings: (result.summary.recommendedActions ?? []).map((body) => ({
                icon: "ti-check",
                body,
            })),
            suggestedViews: ["list"],
        }
        : null;
    const totalLogs = queries.reduce((sum, q) => sum + (q.resultCount ?? 0), 0);
    const totalDuration = queries.reduce((sum, q) => sum + (q.durationMs ?? 0), 0);
    const timeline = (result?.timeline ?? []).map((e) => ({
        id: e.id,
        ts: e.timestamp,
        service: e.service,
        eventType: e.eventType,
        level: normalizeBackendLevel(e.status),
        durationMs: e.durationMs,
        message: e.message ?? "",
    }));
    const heatmap = result?.heatmap == null
        ? null
        : {
            rows: (result.heatmap.rows ?? []).map((r) => ({
                service: r.service,
                errorCount: r.errorCount,
                warnCount: r.warnCount,
                infoCount: r.infoCount,
                totalCount: r.totalCount,
                dominantLevel: normalizeBackendLevel(r.dominantLevel),
                sparkline: (r.sparkline ?? []).map((c) => ({
                    value: c.value,
                    level: normalizeBackendLevel(c.level),
                })),
            })),
            buckets: result.heatmap.buckets ?? [],
            windowFrom: result.heatmap.windowFrom,
            windowTo: result.heatmap.windowTo,
        };
    return {
        queryId: result?.runId ?? inv.activeRunId,
        spl: queries[0]?.spl ?? "",
        resultCount: result?.summary?.logsFound ?? totalLogs ?? logs.length,
        durationMs: totalDuration,
        aiSummary,
        logs,
        queries,
        timeline,
        heatmap,
        error: null,
    };
}
function normalizeBackendLevel(raw) {
    const upper = (raw ?? "").toUpperCase();
    if (upper === "ERROR")
        return "ERROR";
    if (upper === "WARN" || upper === "WARNING")
        return "WARN";
    return "INFO";
}
function mapConversation(messages) {
    return (messages ?? []).map((msg) => {
        const action = msg.actionType ?? "";
        const requeried = action === "RERUN_QUERY" || action === "NEW_INVESTIGATION";
        const assistant = msg.role?.toUpperCase() === "ASSISTANT";
        return {
            id: msg.id,
            role: msg.role?.toUpperCase() === "USER" ? "user" : "assistant",
            content: msg.content ?? "",
            badge: assistant && action ? (requeried ? "requeried" : "from-cache") : undefined,
            resultRefreshed: assistant && requeried ? true : undefined,
        };
    });
}
export async function followUp(investigationId, message) {
    const res = await fetch(`${config.apiBaseUrl}/investigations/${investigationId}/follow-ups`, {
        method: "POST",
        headers: authHeaders(),
        body: JSON.stringify({ message }),
    });
    if (res.status === 401)
        throw new QueryApiError("auth-expired", "Splunk session expired");
    if (!res.ok)
        throw new Error(`Backend error ${res.status}`);
    const body = (await res.json());
    const refreshed = body.resultRefreshed;
    return {
        badge: body.badge ?? "from-cache",
        assistantMessage: body.assistantMessage ?? "",
        durationMs: body.durationMs ?? undefined,
        newCount: body.newCount ?? undefined,
        resultRefreshed: refreshed,
        updatedResult: refreshed
            ? { ...mapInvestigation(body.investigation), investigationId: body.investigation.id }
            : undefined,
    };
}
function mapBadge(status) {
    if (status === "FAILED" || status === "ERROR")
        return "cause-identified";
    if (status === "NO_EVIDENCE_FOUND")
        return "inconclusive";
    return "pattern-detected";
}
function mapConfidence(raw) {
    const v = (raw ?? "").toLowerCase();
    if (v === "high")
        return "high";
    if (v === "medium")
        return "medium";
    return "low";
}
