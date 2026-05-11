import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useEffect, useMemo, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { getInvestigation, QueryApiError } from "@/features/investigation/api";
import { investigationStore, useInvestigation } from "@/features/investigation/store";
import { AISummaryCard } from "@/features/investigation/components/AISummaryCard";
import { LogTable } from "@/features/investigation/components/LogTable";
import { ErrorCard } from "@/features/investigation/components/ErrorCard";
import { QuerySummaryStrip } from "@/features/investigation/components/QuerySummaryStrip";
import { SplPanelPreview } from "@/features/investigation/components/SplPanelPreview";
import { ViewSelector, } from "@/features/investigation/components/ViewSelector";
import { TimelineChart } from "@/features/investigation/components/TimelineChart";
import { ServiceHeatmap } from "@/features/investigation/components/ServiceHeatmap";
import { AskDrawer } from "@/features/investigation/components/AskDrawer";
import "./InvestigationResultsPage.css";
export function InvestigationResultsPage() {
    const { investigationId = "" } = useParams();
    const navigate = useNavigate();
    const entry = useInvestigation(investigationId);
    const [view, setView] = useState("list");
    const [drawerOpen, setDrawerOpen] = useState(false);
    const [drawerDraft, setDrawerDraft] = useState("");
    const [loading, setLoading] = useState(false);
    useEffect(() => {
        if (entry || !investigationId || investigationId.startsWith("error-"))
            return;
        let cancelled = false;
        setLoading(true);
        getInvestigation(investigationId)
            .then((snapshot) => {
            if (!cancelled)
                investigationStore.setSnapshot(snapshot);
        })
            .catch((err) => {
            if (cancelled)
                return;
            if (err instanceof QueryApiError && err.variant === "auth-expired") {
                navigate("/login", { replace: true });
            }
            else {
                navigate("/investigate", { replace: true });
            }
        })
            .finally(() => {
            if (!cancelled)
                setLoading(false);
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
        if (!entry)
            return "";
        return `Investigating · ${entry.result.aiSummary?.headline ?? "current logs"}`;
    }, [entry]);
    if (!entry) {
        return (_jsx("main", { className: "page results-page", children: _jsx("p", { className: "preview-stub", children: loading ? "Loading investigation..." : "Investigation not found." }) }));
    }
    const { result, conversation } = entry;
    const onEdit = () => navigate("/investigate");
    const onAskFollowUp = (draft) => {
        setDrawerDraft(draft);
        setDrawerOpen(true);
    };
    return (_jsxs("div", { className: `results-shell${drawerOpen ? " results-shell--drawer-open" : ""}`, children: [_jsxs("main", { className: "page results-page", id: "results-top", children: [_jsx(QuerySummaryStrip, { result: result, onEdit: onEdit }), result.spl && _jsx(SplPanelPreview, { spl: result.spl }), result.error ? (_jsx(ErrorCard, { variant: result.error.variant, context: result.error.context, onEdit: onEdit })) : (_jsxs(_Fragment, { children: [result.aiSummary && (_jsx(AISummaryCard, { summary: result.aiSummary, resultCount: result.resultCount, onAskFollowUp: onAskFollowUp })), _jsx(ViewSelector, { active: view, onChange: setView }), view === "list" && (_jsxs("section", { className: "raw-logs", children: [_jsx("h2", { children: "Raw logs" }), _jsx(LogTable, { rows: result.logs, totalCount: result.resultCount })] })), view === "timeline" && _jsx(TimelineChart, { events: result.timeline }), view === "heatmap" && _jsx(ServiceHeatmap, { view: result.heatmap }), view === "call-chain" && (_jsx("p", { className: "preview-stub", children: "Call chain is a v3 preview. Wire trace ids in the backend evidence layer to enable." }))] }))] }), _jsx(AskDrawer, { investigationId: investigationId, conversation: conversation, contextLine: contextLine, initialDraft: drawerDraft, open: drawerOpen, onClose: () => setDrawerOpen(false) })] }));
}
