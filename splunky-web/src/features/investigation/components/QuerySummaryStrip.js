import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import "./components.css";
export function QuerySummaryStrip({ result, onEdit }) {
    return (_jsxs("div", { className: "summary-strip", children: [_jsxs("div", { className: "summary-strip__left", children: [_jsx("i", { className: "ti ti-search", "aria-hidden": "true" }), _jsxs("span", { children: [_jsx("strong", { children: "Investigation" }), " \u00B7 last 1 hour \u00B7", " ", _jsx("span", { className: "font-mono", children: result.resultCount }), " ", result.resultCount === 1 ? "result" : "results", result.resultCount === 500 && " (capped — narrow time range)"] })] }), _jsx("div", { className: "summary-strip__actions", children: _jsxs("button", { type: "button", className: "btn-link", onClick: onEdit, children: [_jsx("i", { className: "ti ti-pencil", "aria-hidden": "true" }), " Edit"] }) })] }));
}
