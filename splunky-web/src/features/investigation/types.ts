/** UI-facing types for the v1 results page. The backend's richer
 * InvestigationResult is mapped down to this shape in the API client. */

export type AiBadge = "cause-identified" | "pattern-detected" | "inconclusive";
export type Confidence = "low" | "medium" | "high";

export interface AiSummary {
  badge: AiBadge;
  confidence: Confidence;
  headline: string;
  findings: { icon: string; body: string }[];
  suggestedViews: ("list" | "timeline" | "heatmap" | "call-chain")[];
}

export interface LogRow {
  id: string;
  ts: string;
  level: "INFO" | "WARN" | "ERROR" | string;
  service: string;
  message: string;
  fields: Record<string, unknown>;
}

export interface QueryRecord {
  id: string;
  spl: string;
  reason: string;
  resultCount: number;
  durationMs: number;
}

/** Timeline event built backend-side from raw Splunk rows. The frontend
 * never sees the raw rows for the timeline view. */
export interface TimelineEvent {
  id: string;
  ts: string;
  service: string;
  eventType: string;
  level: "INFO" | "WARN" | "ERROR" | string;
  durationMs: number | null;
  message: string;
}

/** Per-service rollup with sparkline buckets, fully built backend-side. */
export interface HeatmapView {
  rows: HeatmapRow[];
  buckets: HeatmapBucketLabel[];
  windowFrom: string | null;
  windowTo: string | null;
}

export interface HeatmapRow {
  service: string;
  errorCount: number;
  warnCount: number;
  infoCount: number;
  totalCount: number;
  dominantLevel: "INFO" | "WARN" | "ERROR";
  sparkline: HeatmapCell[];
}

export interface HeatmapCell {
  value: number;
  level: "INFO" | "WARN" | "ERROR";
}

export interface HeatmapBucketLabel {
  index: number;
  startTime: string;
  endTime: string;
}

export type ErrorCardVariant =
  | "auth-expired"
  | "query-timeout"
  | "query-unparseable"
  | "zero-results";

export interface QueryErrorState {
  variant: ErrorCardVariant;
  context?: string;
}

export interface QueryResult {
  queryId: string;
  spl: string;
  timeRangeLabel?: string;
  resultCount: number;
  durationMs: number;
  aiSummary: AiSummary | null;
  logs: LogRow[];
  queries: QueryRecord[];
  /** Built backend-side from raw rows. Empty array when the backend has
   *  no rows or the run is in an error state. */
  timeline: TimelineEvent[];
  /** Built backend-side from the timeline. `null` when no rows. */
  heatmap: HeatmapView | null;
  error: QueryErrorState | null;
}

/** A single message in the Ask drawer conversation. */
export interface ChatMessage {
  id: string;
  role: "user" | "assistant";
  content: string;
  /** Backend-decided badge: which side of the cache/requery boundary the
   * assistant fell on. Only present on assistant messages. */
  badge?: "from-cache" | "requeried";
  /** When `badge === "requeried"`, the duration the new Splunk query took. */
  durationMs?: number;
  /** When `badge === "requeried"`, the row count of the new dataset. */
  newCount?: number;
  /** When `badge === "requeried"`, true means the main view was replaced. */
  resultRefreshed?: boolean;
}
