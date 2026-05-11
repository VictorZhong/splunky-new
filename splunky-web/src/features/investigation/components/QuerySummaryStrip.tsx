import type { QueryResult } from "@/features/investigation/types";
import "./components.css";

interface Props {
  result: QueryResult;
  onEdit: () => void;
}

export function QuerySummaryStrip({ result, onEdit }: Props) {
  return (
    <div className="summary-strip">
      <div className="summary-strip__left">
        <i className="ti ti-search" aria-hidden="true" />
        <span>
          <strong>Investigation</strong> · {result.timeRangeLabel ?? "selected range"} ·{" "}
          <span className="font-mono">{result.resultCount}</span>{" "}
          {result.resultCount === 1 ? "result" : "results"}
          {result.resultCount === 500 && " (capped — narrow time range)"}
        </span>
      </div>
      <div className="summary-strip__actions">
        <button type="button" className="btn-link" onClick={onEdit}>
          <i className="ti ti-pencil" aria-hidden="true" /> Edit
        </button>
      </div>
    </div>
  );
}
