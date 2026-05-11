import { FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { QueryApiError, startInvestigation } from "@/features/investigation/api";
import { investigationStore } from "@/features/investigation/store";
import "./InvestigationInputPage.css";

const TIME_PRESETS = [
  { id: "15m", label: "Last 15 min", minutes: 15 },
  { id: "30m", label: "Last 30 min", minutes: 30 },
  { id: "1h", label: "Last 1 hour", minutes: 60 },
  { id: "4h", label: "Last 4 hours", minutes: 240 },
  { id: "24h", label: "Last 24 hours", minutes: 1440 },
] as const;

type TimePresetId = (typeof TIME_PRESETS)[number]["id"] | "custom";

const TEMPLATES = [
  { label: "Investigate a stack trace", seed: "Paste your stack trace here…" },
  { label: "Trace a correlation ID", seed: "correlation_id=" },
  { label: "Open a Splunk URL", seed: "https://splunk…" },
  { label: "Ask in plain English", seed: "Why is checkout 5xx-ing in the last hour?" },
];

export function InvestigationInputPage() {
  const navigate = useNavigate();
  const [rawText, setRawText] = useState("");
  const [timePreset, setTimePreset] = useState<TimePresetId>("1h");
  const [customFrom, setCustomFrom] = useState(() => toDatetimeLocal(minutesAgo(60)));
  const [customTo, setCustomTo] = useState(() => toDatetimeLocal(new Date()));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!rawText.trim()) return;
    const timeRange = resolveTimeRange(timePreset, customFrom, customTo);
    if (!timeRange) {
      setError("Choose a valid start and end time.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const snapshot = await startInvestigation({
        rawText: rawText.trim(),
        timeRangeLabel: timeRange.label,
        timeRangeFrom: timeRange.from,
        timeRangeTo: timeRange.to,
        timezoneLabel: browserTimeZone(),
        timezoneOffset: browserOffset(),
      });
      investigationStore.setSnapshot(snapshot);
      navigate(`/investigate/${snapshot.investigationId}`);
    } catch (err) {
      if (err instanceof QueryApiError) {
        // Show as a results page so the proper ErrorCard variant renders.
        const investigationId = `error-${Date.now()}`;
        investigationStore.set(investigationId, {
          queryId: investigationId,
          spl: "",
          resultCount: 0,
          durationMs: 0,
          aiSummary: null,
          logs: [],
          queries: [],
          timeline: [],
          heatmap: null,
          error: { variant: err.variant, context: err.context },
        });
        navigate(`/investigate/${investigationId}`);
        return;
      }
      setError(err instanceof Error ? err.message : "Unexpected error");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="page input-page">
      <section className="input-hero">
        <h1>What should we look into?</h1>
        <p>Paste an error, a correlation ID, a Splunk link, or just describe it.</p>
      </section>

      <form className="query-input" onSubmit={onSubmit} aria-busy={busy}>
        <label htmlFor="query-input" className="visually-hidden">
          Investigation input
        </label>
        <textarea
          id="query-input"
          value={rawText}
          onChange={(e) => setRawText(e.target.value)}
          placeholder="e.g. NullPointerException in CheckoutService at 14:32 UTC, request_id=7f3a... — or paste a Splunk URL"
          rows={4}
        />
        <div className="query-input__footer">
          <div className="query-input__controls">
            <div className="time-range" aria-label="Time range">
              <div className="time-range__presets">
                {TIME_PRESETS.map((preset) => (
                  <button
                    key={preset.id}
                    type="button"
                    className={timePreset === preset.id ? "btn-segment is-active" : "btn-segment"}
                    aria-pressed={timePreset === preset.id}
                    onClick={() => setTimePreset(preset.id)}
                  >
                    {preset.label}
                  </button>
                ))}
                <button
                  type="button"
                  className={timePreset === "custom" ? "btn-segment is-active" : "btn-segment"}
                  aria-pressed={timePreset === "custom"}
                  onClick={() => setTimePreset("custom")}
                >
                  Custom
                </button>
              </div>
              {timePreset === "custom" && (
                <div className="time-range__custom">
                  <label>
                    <span>Start</span>
                    <input
                      type="datetime-local"
                      value={customFrom}
                      max={customTo}
                      onChange={(e) => setCustomFrom(e.target.value)}
                    />
                  </label>
                  <label>
                    <span>End</span>
                    <input
                      type="datetime-local"
                      value={customTo}
                      min={customFrom}
                      onChange={(e) => setCustomTo(e.target.value)}
                    />
                  </label>
                </div>
              )}
            </div>
            <button type="button" className="btn-ghost">
              <i className="ti ti-database" aria-hidden="true" /> All indexes
            </button>
          </div>
          <div className="query-input__actions">
            <button type="submit" className="btn-primary" disabled={busy || !rawText.trim()}>
              {busy ? "Analyzing…" : "Analyze"}
            </button>
          </div>
        </div>
      </form>

      <section className="templates">
        <h2>Or start with a template</h2>
        <div className="templates__row">
          {TEMPLATES.map((t) => (
            <button
              key={t.label}
              type="button"
              className="chip"
              onClick={() => setRawText(t.seed)}
            >
              {t.label}
            </button>
          ))}
        </div>
      </section>

      <p className="info-hint">
        Tighter time windows return clearer answers. Splunky retrieves up to 500 log lines per
        query — narrow the range if you expect more.
      </p>

      {error && (
        <p role="alert" className="page-error">
          {error}
        </p>
      )}
    </main>
  );
}

function resolveTimeRange(presetId: TimePresetId, customFrom: string, customTo: string) {
  if (presetId === "custom") {
    if (!customFrom || !customTo) return null;
    const from = new Date(customFrom);
    const to = new Date(customTo);
    if (Number.isNaN(from.getTime()) || Number.isNaN(to.getTime())) return null;
    if (from.getTime() >= to.getTime()) return null;
    return { label: "Custom", from: from.toISOString(), to: to.toISOString() };
  }

  const preset = TIME_PRESETS.find((item) => item.id === presetId) ?? TIME_PRESETS[2];
  const to = new Date();
  const from = new Date(to.getTime() - preset.minutes * 60 * 1000);
  return { label: preset.label, from: from.toISOString(), to: to.toISOString() };
}

function minutesAgo(minutes: number) {
  return new Date(Date.now() - minutes * 60 * 1000);
}

function toDatetimeLocal(date: Date) {
  const offsetMs = date.getTimezoneOffset() * 60 * 1000;
  return new Date(date.getTime() - offsetMs).toISOString().slice(0, 16);
}

function browserTimeZone() {
  return Intl.DateTimeFormat().resolvedOptions().timeZone || "Local";
}

function browserOffset() {
  const offset = -new Date().getTimezoneOffset();
  const sign = offset >= 0 ? "+" : "-";
  const abs = Math.abs(offset);
  const hours = String(Math.floor(abs / 60)).padStart(2, "0");
  const minutes = String(abs % 60).padStart(2, "0");
  return `${sign}${hours}:${minutes}`;
}
