import { config } from "@/app/config";
import { authHeaders } from "@/features/auth/sessionApi";
import type {
  AiSummary,
  ChatMessage,
  ErrorCardVariant,
  HeatmapView,
  LogRow,
  QueryRecord,
  QueryResult,
  TimelineEvent,
} from "@/features/investigation/types";

/** Backend Investigation DTO (subset we use). The full shape is in
 * `splunky-service/.../investigation/InvestigationDtos.java`. */
interface BackendInvestigation {
  id: string;
  activeRunId: string;
  activeResult: BackendResult | null;
  conversation: BackendChatMessage[] | null;
}

interface BackendResult {
  runId: string;
  context: BackendContext | null;
  summary: BackendSummary | null;
  rawLogs: BackendRawLog[] | null;
  queries: BackendSplQuery[] | null;
  timeline: BackendTimelineEvent[] | null;
  heatmap: BackendHeatmap | null;
}

interface BackendContext {
  timeRange: BackendTimeRange | null;
}

interface BackendTimeRange {
  label: string | null;
  from: string | null;
  to: string | null;
}

interface BackendTimelineEvent {
  id: string;
  timestamp: string;
  service: string;
  eventType: string;
  status: string;
  durationMs: number | null;
  message: string | null;
}

interface BackendHeatmap {
  rows: BackendHeatmapRow[] | null;
  buckets: BackendHeatmapBucket[] | null;
  windowFrom: string | null;
  windowTo: string | null;
}

interface BackendHeatmapRow {
  service: string;
  errorCount: number;
  warnCount: number;
  infoCount: number;
  totalCount: number;
  dominantLevel: string;
  sparkline: { value: number; level: string }[] | null;
}

interface BackendHeatmapBucket {
  index: number;
  startTime: string;
  endTime: string;
}

interface BackendSummary {
  status: string;
  failurePoint: string | null;
  rootCauseHypothesis: string | null;
  confidence: string | null;
  logsFound: number;
  recommendedActions: string[] | null;
}

interface BackendRawLog {
  id: string;
  timestamp: string;
  level: string;
  service: string;
  message: string;
  fields: Record<string, unknown>;
}

interface BackendSplQuery {
  id: string;
  templateName: string;
  reason: string;
  spl: string;
  resultCount: number;
  executionDurationMs: number;
  status: string;
}

interface BackendChatMessage {
  id: string;
  role: string;
  content: string;
  createdAt: string | null;
  actionType: string | null;
  relatedRunId: string | null;
}

export class QueryApiError extends Error {
  constructor(public variant: ErrorCardVariant, message: string, public context?: string) {
    super(message);
  }
}

export interface StartInvestigationInput {
  rawText: string;
  timeRangeLabel?: string;
  timeRangeFrom?: string;
  timeRangeTo?: string;
  timezoneLabel?: string;
  timezoneOffset?: string;
  apiName?: string;
}

export interface InvestigationSnapshot {
  investigationId: string;
  result: QueryResult;
  conversation: ChatMessage[];
}

export async function startInvestigation(
  input: StartInvestigationInput,
): Promise<InvestigationSnapshot> {
  const body = {
    rawText: input.rawText,
    selectedInputTypes: [],
    timeRange: input.timeRangeFrom
      ? {
          label: input.timeRangeLabel ?? "Custom",
          from: input.timeRangeFrom,
          to: input.timeRangeTo ?? new Date().toISOString(),
          timezone: {
            label: input.timezoneLabel ?? "Local",
            offset: input.timezoneOffset ?? "+00:00",
          },
        }
      : null,
    apiName: input.apiName ?? null,
  };

  const res = await fetch(`${config.apiBaseUrl}/investigations`, {
    method: "POST",
    headers: authHeaders(),
    body: JSON.stringify(body),
  });

  if (res.status === 401) throw new QueryApiError("auth-expired", "Splunk session expired");
  if (res.status === 408) throw new QueryApiError("query-timeout", "Splunk query timed out");
  if (res.status === 422)
    throw new QueryApiError("query-unparseable", "Need a bit more to go on", input.rawText);
  if (!res.ok) throw new Error(`Backend error ${res.status}`);

  const data = (await res.json()) as BackendInvestigation;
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

export async function getInvestigation(investigationId: string): Promise<InvestigationSnapshot> {
  const res = await fetch(`${config.apiBaseUrl}/investigations/${investigationId}`, {
    method: "GET",
    headers: authHeaders(),
  });

  if (res.status === 401) throw new QueryApiError("auth-expired", "Splunk session expired");
  if (res.status === 404) throw new Error("Investigation not found");
  if (!res.ok) throw new Error(`Backend error ${res.status}`);

  const data = (await res.json()) as BackendInvestigation;
  return {
    investigationId: data.id,
    result: mapInvestigation(data),
    conversation: mapConversation(data.conversation),
  };
}

function mapInvestigation(inv: BackendInvestigation): QueryResult {
  const result = inv.activeResult;
  const logs: LogRow[] =
    result?.rawLogs?.map((r) => ({
      id: r.id,
      ts: r.timestamp,
      level: r.level,
      service: r.service,
      message: r.message,
      fields: r.fields,
    })) ?? [];

  const queries: QueryRecord[] =
    result?.queries?.map((q) => ({
      id: q.id,
      spl: q.spl,
      reason: q.reason,
      resultCount: q.resultCount,
      durationMs: q.executionDurationMs,
    })) ?? [];

  const aiSummary: AiSummary | null = result?.summary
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

  const timeline: TimelineEvent[] = (result?.timeline ?? []).map((e) => ({
    id: e.id,
    ts: e.timestamp,
    service: e.service,
    eventType: e.eventType,
    level: normalizeBackendLevel(e.status),
    durationMs: e.durationMs,
    message: e.message ?? "",
  }));

  const heatmap: HeatmapView | null =
    result?.heatmap == null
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
    timeRangeLabel: result?.context?.timeRange?.label ?? undefined,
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

function normalizeBackendLevel(raw: string): "INFO" | "WARN" | "ERROR" {
  const upper = (raw ?? "").toUpperCase();
  if (upper === "ERROR") return "ERROR";
  if (upper === "WARN" || upper === "WARNING") return "WARN";
  return "INFO";
}

function mapConversation(messages: BackendChatMessage[] | null | undefined): ChatMessage[] {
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

interface BackendFollowUpResponse {
  investigation: BackendInvestigation;
  actionType: string;
  badge: "from-cache" | "requeried" | null;
  assistantMessage: string;
  durationMs: number | null;
  newCount: number | null;
  resultRefreshed: boolean;
}

export interface FollowUpOutcome {
  badge: "from-cache" | "requeried";
  assistantMessage: string;
  durationMs?: number;
  newCount?: number;
  resultRefreshed: boolean;
  /** Present iff resultRefreshed === true. The main view should swap in. */
  updatedResult?: QueryResult & { investigationId: string };
}

export async function followUp(
  investigationId: string,
  message: string,
): Promise<FollowUpOutcome> {
  const res = await fetch(
    `${config.apiBaseUrl}/investigations/${investigationId}/follow-ups`,
    {
      method: "POST",
      headers: authHeaders(),
      body: JSON.stringify({ message }),
    },
  );
  if (res.status === 401) throw new QueryApiError("auth-expired", "Splunk session expired");
  if (!res.ok) throw new Error(`Backend error ${res.status}`);

  const body = (await res.json()) as BackendFollowUpResponse;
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

function mapBadge(status: string): AiSummary["badge"] {
  if (status === "FAILED" || status === "ERROR") return "cause-identified";
  if (status === "NO_EVIDENCE_FOUND") return "inconclusive";
  return "pattern-detected";
}

function mapConfidence(raw: string | null): AiSummary["confidence"] {
  const v = (raw ?? "").toLowerCase();
  if (v === "high") return "high";
  if (v === "medium") return "medium";
  return "low";
}
