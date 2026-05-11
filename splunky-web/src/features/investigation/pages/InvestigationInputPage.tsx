import { FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { QueryApiError, startInvestigation } from "@/features/investigation/api";
import { investigationStore } from "@/features/investigation/store";
import "./InvestigationInputPage.css";

const TEMPLATES = [
  { label: "Investigate a stack trace", seed: "Paste your stack trace here…" },
  { label: "Trace a correlation ID", seed: "correlation_id=" },
  { label: "Open a Splunk URL", seed: "https://splunk…" },
  { label: "Ask in plain English", seed: "Why is checkout 5xx-ing in the last hour?" },
];

export function InvestigationInputPage() {
  const navigate = useNavigate();
  const [rawText, setRawText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!rawText.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const snapshot = await startInvestigation({ rawText: rawText.trim() });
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
          <div className="query-input__pills">
            <button type="button" className="btn-ghost">
              <i className="ti ti-clock" aria-hidden="true" /> Last 1 hour
            </button>
            <button type="button" className="btn-ghost">
              <i className="ti ti-database" aria-hidden="true" /> All indexes
            </button>
          </div>
          <button type="submit" className="btn-primary" disabled={busy || !rawText.trim()}>
            {busy ? "Analyzing…" : "Analyze"}
          </button>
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
