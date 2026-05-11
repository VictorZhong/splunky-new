import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import "./components.css";
const BADGE_LABEL = {
    "cause-identified": "Likely cause identified",
    "pattern-detected": "Pattern detected",
    inconclusive: "Findings only",
};
export function AISummaryCard({ summary, resultCount, onAskFollowUp }) {
    function onSubmit(e) {
        e.preventDefault();
        const input = e.currentTarget.elements.namedItem("followup");
        onAskFollowUp(input.value);
        input.value = "";
    }
    return (_jsxs("article", { className: "ai-card", children: [_jsxs("header", { className: "ai-card__header", children: [_jsx("span", { className: `status-badge status-badge--${summary.badge}`, children: BADGE_LABEL[summary.badge] }), _jsxs("span", { className: "confidence-chip", children: ["Confidence \u00B7 ", summary.confidence] })] }), _jsx("h3", { className: "ai-card__headline", children: summary.headline }), summary.findings.length > 0 && (_jsx("ul", { className: "ai-card__findings", children: summary.findings.map((f, idx) => (_jsxs("li", { children: [_jsx("i", { className: `ti ${f.icon}`, "aria-hidden": "true" }), _jsx("span", { children: f.body })] }, idx))) })), _jsxs("p", { className: "ai-card__meta", children: ["From ", resultCount, " log lines"] }), _jsxs("form", { className: "ai-card__followup", onSubmit: onSubmit, children: [_jsx("i", { className: "ti ti-message-circle", "aria-hidden": "true" }), _jsx("label", { htmlFor: "followup", className: "visually-hidden", children: "Ask a follow-up" }), _jsx("input", { id: "followup", name: "followup", placeholder: "Ask a follow-up \u2014 e.g. show a timeline of the spike", onFocus: (e) => onAskFollowUp(e.currentTarget.value) }), _jsx("button", { type: "submit", children: "Ask" })] })] }));
}
