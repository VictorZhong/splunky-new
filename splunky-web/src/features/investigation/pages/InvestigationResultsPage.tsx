import { useEffect, useMemo, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { getInvestigation, QueryApiError } from "@/features/investigation/api";
import { investigationStore, useInvestigation } from "@/features/investigation/store";
import { AISummaryCard } from "@/features/investigation/components/AISummaryCard";
import { LogTable } from "@/features/investigation/components/LogTable";
import { ErrorCard } from "@/features/investigation/components/ErrorCard";
import { QuerySummaryStrip } from "@/features/investigation/components/QuerySummaryStrip";
import { SplPanelPreview } from "@/features/investigation/components/SplPanelPreview";
import {
  ResultsView,
  ViewSelector,
} from "@/features/investigation/components/ViewSelector";
import { TimelineChart } from "@/features/investigation/components/TimelineChart";
import { ServiceHeatmap } from "@/features/investigation/components/ServiceHeatmap";
import { AskDrawer } from "@/features/investigation/components/AskDrawer";
import "./InvestigationResultsPage.css";

export function InvestigationResultsPage() {
  const { investigationId = "" } = useParams();
  const navigate = useNavigate();
  const entry = useInvestigation(investigationId);
  const [view, setView] = useState<ResultsView>("list");
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [drawerDraft, setDrawerDraft] = useState("");
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (entry || !investigationId || investigationId.startsWith("error-")) return;
    let cancelled = false;
    setLoading(true);
    getInvestigation(investigationId)
      .then((snapshot) => {
        if (!cancelled) investigationStore.setSnapshot(snapshot);
      })
      .catch((err) => {
        if (cancelled) return;
        if (err instanceof QueryApiError && err.variant === "auth-expired") {
          navigate("/login", { replace: true });
        } else {
          navigate("/investigate", { replace: true });
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [entry, investigationId, navigate]);

  useEffect(() => {
    if (entry?.result.logs.length === 0 && entry.result.timeline.length > 0 && view === "list") {
      setView("timeline");
    }
  }, [entry, view]);

  const contextLine = useMemo(() => {
    if (!entry) return "";
    return `Investigating · ${entry.result.aiSummary?.headline ?? "current logs"}`;
  }, [entry]);

  if (!entry) {
    return (
      <main className="page results-page">
        <p className="preview-stub">{loading ? "Loading investigation..." : "Investigation not found."}</p>
      </main>
    );
  }
  const { result, conversation } = entry;
  const onEdit = () => navigate("/investigate");
  const onAskFollowUp = (draft: string) => {
    setDrawerDraft(draft);
    setDrawerOpen(true);
  };

  return (
    <div className={`results-shell${drawerOpen ? " results-shell--drawer-open" : ""}`}>
      <main className="page results-page" id="results-top">
        <QuerySummaryStrip result={result} onEdit={onEdit} />
        {result.spl && <SplPanelPreview spl={result.spl} />}
        {result.error ? (
          <ErrorCard variant={result.error.variant} context={result.error.context} onEdit={onEdit} />
        ) : (
          <>
            {result.aiSummary && (
              <AISummaryCard
                summary={result.aiSummary}
                resultCount={result.resultCount}
                onAskFollowUp={onAskFollowUp}
              />
            )}
            <ViewSelector active={view} onChange={setView} />
            {view === "list" && (
              <section className="raw-logs">
                <h2>Raw logs</h2>
                <LogTable rows={result.logs} totalCount={result.resultCount} />
              </section>
            )}
            {view === "timeline" && <TimelineChart events={result.timeline} />}
            {view === "heatmap" && <ServiceHeatmap view={result.heatmap} />}
            {view === "call-chain" && (
              <p className="preview-stub">
                Call chain is a v3 preview. Wire trace ids in the backend evidence layer to enable.
              </p>
            )}
          </>
        )}
      </main>
      <AskDrawer
        investigationId={investigationId}
        conversation={conversation}
        contextLine={contextLine}
        initialDraft={drawerDraft}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
      />
    </div>
  );
}
