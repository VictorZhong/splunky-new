import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useMemo } from "react";
import "./TimelineChart.css";
const TRACK_HEIGHT = 30;
const TRACK_PAD = 8;
const LEFT_GUTTER = 130;
const CHART_WIDTH = 940;
const MAX_LANES = 10;
/**
 * SVG swimlane timeline. Lane grouping by service is a presentation concern,
 * but tick severity, event types, and timestamps come from the backend's
 * {@link TimelineBuilder} via the API. We deliberately do NOT recompute
 * those here so a single source of truth governs both this view and the
 * service heatmap.
 */
export function TimelineChart({ events }) {
    const { lanes, axisStart, axisEnd } = useMemo(() => layout(events), [events]);
    if (lanes.length === 0) {
        return _jsx("p", { className: "timeline__empty", children: "No timeline data for this run." });
    }
    const height = lanes.length * TRACK_HEIGHT + 60;
    const axisY = lanes.length * TRACK_HEIGHT + 8;
    return (_jsxs("figure", { className: "timeline", children: [_jsxs("figcaption", { className: "timeline__caption", children: ["Events over time, grouped by service. ", events.length, " events total."] }), _jsxs("svg", { role: "img", "aria-label": "Event timeline", viewBox: `0 0 ${CHART_WIDTH} ${height}`, width: "100%", children: [lanes.map((lane, i) => (_jsxs("g", { transform: `translate(0, ${i * TRACK_HEIGHT})`, children: [_jsx("text", { x: LEFT_GUTTER - 12, y: TRACK_HEIGHT / 2 + 3, textAnchor: "end", className: "timeline__lane-label", children: lane.service }), _jsx("rect", { x: LEFT_GUTTER, y: (TRACK_HEIGHT - 14) / 2, width: CHART_WIDTH - LEFT_GUTTER - TRACK_PAD, height: 14, rx: 1, className: "timeline__track" }), lane.ticks.map((tick, j) => (_jsx("rect", { x: tick.x, y: (TRACK_HEIGHT - 10) / 2, width: 4, height: 10, rx: 1, className: `timeline__tick timeline__tick--${tick.level}` }, j)))] }, lane.service))), _jsx("line", { x1: LEFT_GUTTER, y1: axisY, x2: CHART_WIDTH - TRACK_PAD, y2: axisY, className: "timeline__axis" }), _jsx("text", { x: LEFT_GUTTER, y: axisY + 16, className: "timeline__axis-label", children: axisStart }), _jsx("text", { x: CHART_WIDTH - TRACK_PAD, y: axisY + 16, textAnchor: "end", className: "timeline__axis-label", children: axisEnd })] }), _jsxs("div", { className: "timeline__legend", "aria-label": "Severity legend", children: [_jsx("span", { className: "legend-swatch legend-swatch--INFO" }), " info", _jsx("span", { className: "legend-swatch legend-swatch--WARN" }), " warn", _jsx("span", { className: "legend-swatch legend-swatch--ERROR" }), " error"] })] }));
}
function layout(events) {
    if (events.length === 0)
        return { lanes: [], axisStart: "", axisEnd: "" };
    const timestamps = events
        .map((e) => Date.parse(e.ts))
        .filter((t) => Number.isFinite(t));
    if (timestamps.length === 0)
        return { lanes: [], axisStart: "", axisEnd: "" };
    const min = Math.min(...timestamps);
    const max = Math.max(...timestamps);
    const span = Math.max(1, max - min);
    const trackWidth = CHART_WIDTH - LEFT_GUTTER - TRACK_PAD;
    const byService = new Map();
    for (const e of events) {
        const ts = Date.parse(e.ts);
        if (!Number.isFinite(ts))
            continue;
        const x = LEFT_GUTTER + ((ts - min) / span) * trackWidth;
        const level = (e.level === "ERROR" || e.level === "WARN") ? e.level : "INFO";
        const ticks = byService.get(e.service) ?? [];
        ticks.push({ x, level });
        byService.set(e.service, ticks);
    }
    const lanes = [...byService.entries()]
        .map(([service, ticks]) => ({ service, ticks }))
        .sort((a, b) => b.ticks.length - a.ticks.length)
        .slice(0, MAX_LANES);
    return {
        lanes,
        axisStart: shortClock(new Date(min)),
        axisEnd: shortClock(new Date(max)),
    };
}
function shortClock(d) {
    return d.toISOString().slice(11, 19);
}
