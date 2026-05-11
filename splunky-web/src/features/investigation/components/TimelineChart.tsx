import { useMemo } from "react";
import type { TimelineEvent } from "@/features/investigation/types";
import "./TimelineChart.css";

interface Props {
  events: TimelineEvent[];
}

interface Lane {
  service: string;
  ticks: { x: number; level: "INFO" | "WARN" | "ERROR" }[];
}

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
export function TimelineChart({ events }: Props) {
  const { lanes, axisStart, axisEnd } = useMemo(() => layout(events), [events]);

  if (lanes.length === 0) {
    return <p className="timeline__empty">No timeline data for this run.</p>;
  }

  const height = lanes.length * TRACK_HEIGHT + 60;
  const axisY = lanes.length * TRACK_HEIGHT + 8;

  return (
    <figure className="timeline">
      <figcaption className="timeline__caption">
        Events over time, grouped by service. {events.length} events total.
      </figcaption>
      <svg
        role="img"
        aria-label="Event timeline"
        viewBox={`0 0 ${CHART_WIDTH} ${height}`}
        width="100%"
      >
        {lanes.map((lane, i) => (
          <g key={lane.service} transform={`translate(0, ${i * TRACK_HEIGHT})`}>
            <text
              x={LEFT_GUTTER - 12}
              y={TRACK_HEIGHT / 2 + 3}
              textAnchor="end"
              className="timeline__lane-label"
            >
              {lane.service}
            </text>
            <rect
              x={LEFT_GUTTER}
              y={(TRACK_HEIGHT - 14) / 2}
              width={CHART_WIDTH - LEFT_GUTTER - TRACK_PAD}
              height={14}
              rx={1}
              className="timeline__track"
            />
            {lane.ticks.map((tick, j) => (
              <rect
                key={j}
                x={tick.x}
                y={(TRACK_HEIGHT - 10) / 2}
                width={4}
                height={10}
                rx={1}
                className={`timeline__tick timeline__tick--${tick.level}`}
              />
            ))}
          </g>
        ))}

        <line
          x1={LEFT_GUTTER}
          y1={axisY}
          x2={CHART_WIDTH - TRACK_PAD}
          y2={axisY}
          className="timeline__axis"
        />
        <text x={LEFT_GUTTER} y={axisY + 16} className="timeline__axis-label">
          {axisStart}
        </text>
        <text
          x={CHART_WIDTH - TRACK_PAD}
          y={axisY + 16}
          textAnchor="end"
          className="timeline__axis-label"
        >
          {axisEnd}
        </text>
      </svg>
      <div className="timeline__legend" aria-label="Severity legend">
        <span className="legend-swatch legend-swatch--INFO" /> info
        <span className="legend-swatch legend-swatch--WARN" /> warn
        <span className="legend-swatch legend-swatch--ERROR" /> error
      </div>
    </figure>
  );
}

function layout(events: TimelineEvent[]): {
  lanes: Lane[];
  axisStart: string;
  axisEnd: string;
} {
  if (events.length === 0) return { lanes: [], axisStart: "", axisEnd: "" };

  const timestamps = events
    .map((e) => Date.parse(e.ts))
    .filter((t) => Number.isFinite(t)) as number[];
  if (timestamps.length === 0) return { lanes: [], axisStart: "", axisEnd: "" };

  const min = Math.min(...timestamps);
  const max = Math.max(...timestamps);
  const span = Math.max(1, max - min);
  const trackWidth = CHART_WIDTH - LEFT_GUTTER - TRACK_PAD;

  const byService = new Map<string, Lane["ticks"]>();
  for (const e of events) {
    const ts = Date.parse(e.ts);
    if (!Number.isFinite(ts)) continue;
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

function shortClock(d: Date): string {
  return d.toISOString().slice(11, 19);
}
