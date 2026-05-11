import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from "react";
import "./components.css";
export function LogTable({ rows, totalCount }) {
    const [expanded, setExpanded] = useState(new Set());
    function toggle(id) {
        setExpanded((prev) => {
            const next = new Set(prev);
            if (next.has(id))
                next.delete(id);
            else
                next.add(id);
            return next;
        });
    }
    const visibleCount = Math.min(rows.length, 50);
    const visible = rows.slice(0, visibleCount);
    return (_jsxs("div", { className: "log-table", role: "table", "aria-label": "Raw logs", children: [_jsxs("div", { className: "log-table__row log-table__row--header", role: "row", children: [_jsx("span", { children: "Time" }), _jsx("span", { children: "Level" }), _jsx("span", { children: "Service" }), _jsx("span", { children: "Message" }), _jsx("span", { "aria-hidden": "true" })] }), visible.map((row) => {
                const isOpen = expanded.has(row.id);
                return (_jsxs("div", { children: [_jsxs("div", { className: "log-table__row", role: "row", children: [_jsx("span", { className: "log-table__time", children: shortTime(row.ts) }), _jsx("span", { className: `severity-pill severity-pill--${row.level}`, children: row.level }), _jsx("span", { className: "log-table__service", title: row.service, children: row.service }), _jsx("span", { className: "log-table__message", title: row.message, children: row.message }), _jsx("button", { type: "button", className: "log-table__expand", "aria-label": isOpen ? "Collapse log row" : "Expand log row", "aria-expanded": isOpen, onClick: () => toggle(row.id), children: _jsx("i", { className: `ti ${isOpen ? "ti-chevron-up" : "ti-chevron-down"}`, "aria-hidden": "true" }) })] }), isOpen && (_jsxs("pre", { className: "log-table__expanded", children: [row.message, Object.keys(row.fields).length > 0 && "\n\n", Object.entries(row.fields).map(([k, v]) => `${k}: ${formatValue(v)}\n`).join("")] }))] }, row.id));
            }), _jsxs("div", { className: "log-table__pager", children: ["Showing ", visibleCount === 0 ? 0 : 1, "\u2013", visibleCount, " of ", totalCount, " \u00B7 capped at 500 per query"] })] }));
}
function shortTime(iso) {
    try {
        const d = new Date(iso);
        return d.toISOString().slice(11, 23);
    }
    catch {
        return iso;
    }
}
function formatValue(v) {
    if (v == null)
        return "";
    if (typeof v === "object")
        return JSON.stringify(v);
    return String(v);
}
