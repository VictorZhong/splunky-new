import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import "./ServiceHeatmap.css";
const SPARKLINE_BAR_STRIDE = 6;
/**
 * Per-service rollup table with sparkline. The view is built backend-side
 * by {@code com.wpb.spky.investigation.evidence.ServiceHeatmapBuilder} —
 * the frontend just lays it out.
 */
export function ServiceHeatmap({ view }) {
    if (!view || view.rows.length === 0) {
        return _jsx("p", { className: "heatmap__empty", children: "No service rollup is available for this run." });
    }
    const maxErrors = Math.max(1, ...view.rows.map((r) => r.errorCount));
    return (_jsxs("div", { className: "heatmap", role: "table", "aria-label": "Service heatmap", children: [_jsxs("div", { className: "heatmap__row heatmap__row--header", role: "row", children: [_jsx("span", { children: "Service" }), _jsx("span", { children: "Errors" }), _jsx("span", { children: "Counts" }), _jsxs("span", { children: ["Last ", view.buckets.length || 8, " buckets"] })] }), view.rows.map((row) => {
                const errorWidth = Math.max(3, (row.errorCount / maxErrors) * 100);
                return (_jsxs("div", { className: "heatmap__row", role: "row", children: [_jsx("span", { className: "heatmap__service", title: row.service, children: row.service }), _jsx("div", { className: "heatmap__bar", "aria-hidden": "true", children: _jsx("div", { className: "heatmap__bar-fill", style: { width: `${errorWidth}%` } }) }), _jsxs("span", { className: "heatmap__counts font-mono", children: [row.errorCount, "E \u00B7 ", row.warnCount, "W \u00B7 ", row.infoCount, "I"] }), _jsx(Sparkline, { cells: row.sparkline })] }, row.service));
            })] }));
}
function Sparkline({ cells }) {
    if (cells.length === 0)
        return _jsx("span", { className: "sparkline sparkline--empty" });
    const max = Math.max(1, ...cells.map((c) => c.value));
    const width = cells.length * SPARKLINE_BAR_STRIDE;
    return (_jsx("svg", { className: "sparkline", role: "img", "aria-label": "Activity sparkline", viewBox: `0 0 ${width} 16`, children: cells.map((cell, i) => {
            const h = (cell.value / max) * 14;
            return (_jsx("rect", { x: i * SPARKLINE_BAR_STRIDE, y: 16 - h, width: 4, height: h || 1, className: `sparkline__bar sparkline__bar--${cell.level}` }, i));
        }) }));
}
