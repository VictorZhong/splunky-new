import type { HeatmapView } from "@/features/investigation/types";
import "./ServiceHeatmap.css";

interface Props {
  view: HeatmapView | null;
}

const SPARKLINE_BAR_STRIDE = 6;

/**
 * Per-service rollup table with sparkline. The view is built backend-side
 * by {@code com.wpb.spky.investigation.evidence.ServiceHeatmapBuilder} —
 * the frontend just lays it out.
 */
export function ServiceHeatmap({ view }: Props) {
  if (!view || view.rows.length === 0) {
    return <p className="heatmap__empty">No service rollup is available for this run.</p>;
  }

  const maxErrors = Math.max(1, ...view.rows.map((r) => r.errorCount));

  return (
    <div className="heatmap" role="table" aria-label="Service heatmap">
      <div className="heatmap__row heatmap__row--header" role="row">
        <span>Service</span>
        <span>Errors</span>
        <span>Counts</span>
        <span>Last {view.buckets.length || 8} buckets</span>
      </div>
      {view.rows.map((row) => {
        const errorWidth = Math.max(3, (row.errorCount / maxErrors) * 100);
        return (
          <div className="heatmap__row" role="row" key={row.service}>
            <span className="heatmap__service" title={row.service}>
              {row.service}
            </span>
            <div className="heatmap__bar" aria-hidden="true">
              <div
                className="heatmap__bar-fill"
                style={{ width: `${errorWidth}%` }}
              />
            </div>
            <span className="heatmap__counts font-mono">
              {row.errorCount}E · {row.warnCount}W · {row.infoCount}I
            </span>
            <Sparkline cells={row.sparkline} />
          </div>
        );
      })}
    </div>
  );
}

function Sparkline({ cells }: { cells: HeatmapView["rows"][number]["sparkline"] }) {
  if (cells.length === 0) return <span className="sparkline sparkline--empty" />;
  const max = Math.max(1, ...cells.map((c) => c.value));
  const width = cells.length * SPARKLINE_BAR_STRIDE;
  return (
    <svg
      className="sparkline"
      role="img"
      aria-label="Activity sparkline"
      viewBox={`0 0 ${width} 16`}
    >
      {cells.map((cell, i) => {
        const h = (cell.value / max) * 14;
        return (
          <rect
            key={i}
            x={i * SPARKLINE_BAR_STRIDE}
            y={16 - h}
            width={4}
            height={h || 1}
            className={`sparkline__bar sparkline__bar--${cell.level}`}
          />
        );
      })}
    </svg>
  );
}
