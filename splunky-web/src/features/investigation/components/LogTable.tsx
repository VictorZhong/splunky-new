import { useState } from "react";
import type { LogRow } from "@/features/investigation/types";
import "./components.css";

interface Props {
  rows: LogRow[];
  totalCount: number;
}

export function LogTable({ rows, totalCount }: Props) {
  const [expanded, setExpanded] = useState<Set<string>>(new Set());

  function toggle(id: string) {
    setExpanded((prev) => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  const visibleCount = Math.min(rows.length, 50);
  const visible = rows.slice(0, visibleCount);

  return (
    <div className="log-table" role="table" aria-label="Raw logs">
      <div className="log-table__row log-table__row--header" role="row">
        <span>Time</span>
        <span>Level</span>
        <span>Service</span>
        <span>Message</span>
        <span aria-hidden="true" />
      </div>
      {visible.map((row) => {
        const isOpen = expanded.has(row.id);
        return (
          <div key={row.id}>
            <div className="log-table__row" role="row">
              <span className="log-table__time">{shortTime(row.ts)}</span>
              <span className={`severity-pill severity-pill--${row.level}`}>{row.level}</span>
              <span className="log-table__service" title={row.service}>
                {row.service}
              </span>
              <span className="log-table__message" title={row.message}>
                {row.message}
              </span>
              <button
                type="button"
                className="log-table__expand"
                aria-label={isOpen ? "Collapse log row" : "Expand log row"}
                aria-expanded={isOpen}
                onClick={() => toggle(row.id)}
              >
                <i
                  className={`ti ${isOpen ? "ti-chevron-up" : "ti-chevron-down"}`}
                  aria-hidden="true"
                />
              </button>
            </div>
            {isOpen && (
              <pre className="log-table__expanded">
                {row.message}
                {Object.keys(row.fields).length > 0 && "\n\n"}
                {Object.entries(row.fields).map(([k, v]) => `${k}: ${formatValue(v)}\n`).join("")}
              </pre>
            )}
          </div>
        );
      })}
      <div className="log-table__pager">
        Showing {visibleCount === 0 ? 0 : 1}–{visibleCount} of {totalCount} · capped at 500 per
        query
      </div>
    </div>
  );
}

function shortTime(iso: string): string {
  try {
    const d = new Date(iso);
    return d.toISOString().slice(11, 23);
  } catch {
    return iso;
  }
}

function formatValue(v: unknown): string {
  if (v == null) return "";
  if (typeof v === "object") return JSON.stringify(v);
  return String(v);
}
