import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from "react";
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
    const [error, setError] = useState(null);
    async function onSubmit(e) {
        e.preventDefault();
        if (!rawText.trim())
            return;
        setBusy(true);
        setError(null);
        try {
            const snapshot = await startInvestigation({ rawText: rawText.trim() });
            investigationStore.setSnapshot(snapshot);
            navigate(`/investigate/${snapshot.investigationId}`);
        }
        catch (err) {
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
        }
        finally {
            setBusy(false);
        }
    }
    return (_jsxs("main", { className: "page input-page", children: [_jsxs("section", { className: "input-hero", children: [_jsx("h1", { children: "What should we look into?" }), _jsx("p", { children: "Paste an error, a correlation ID, a Splunk link, or just describe it." })] }), _jsxs("form", { className: "query-input", onSubmit: onSubmit, "aria-busy": busy, children: [_jsx("label", { htmlFor: "query-input", className: "visually-hidden", children: "Investigation input" }), _jsx("textarea", { id: "query-input", value: rawText, onChange: (e) => setRawText(e.target.value), placeholder: "e.g. NullPointerException in CheckoutService at 14:32 UTC, request_id=7f3a... \u2014 or paste a Splunk URL", rows: 4 }), _jsxs("div", { className: "query-input__footer", children: [_jsxs("div", { className: "query-input__pills", children: [_jsxs("button", { type: "button", className: "btn-ghost", children: [_jsx("i", { className: "ti ti-clock", "aria-hidden": "true" }), " Last 1 hour"] }), _jsxs("button", { type: "button", className: "btn-ghost", children: [_jsx("i", { className: "ti ti-database", "aria-hidden": "true" }), " All indexes"] })] }), _jsx("button", { type: "submit", className: "btn-primary", disabled: busy || !rawText.trim(), children: busy ? "Analyzing…" : "Analyze" })] })] }), _jsxs("section", { className: "templates", children: [_jsx("h2", { children: "Or start with a template" }), _jsx("div", { className: "templates__row", children: TEMPLATES.map((t) => (_jsx("button", { type: "button", className: "chip", onClick: () => setRawText(t.seed), children: t.label }, t.label))) })] }), _jsx("p", { className: "info-hint", children: "Tighter time windows return clearer answers. Splunky retrieves up to 500 log lines per query \u2014 narrow the range if you expect more." }), error && (_jsx("p", { role: "alert", className: "page-error", children: error }))] }));
}
