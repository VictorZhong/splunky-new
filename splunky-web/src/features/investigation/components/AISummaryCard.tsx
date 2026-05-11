import { FormEvent } from "react";
import type { AiSummary } from "@/features/investigation/types";
import "./components.css";

const BADGE_LABEL: Record<AiSummary["badge"], string> = {
  "cause-identified": "Likely cause identified",
  "pattern-detected": "Pattern detected",
  inconclusive: "Findings only",
};

interface Props {
  summary: AiSummary;
  resultCount: number;
  /** Open the Ask drawer with the typed draft carried over. Handoff §6.4. */
  onAskFollowUp: (draft: string) => void;
}

export function AISummaryCard({ summary, resultCount, onAskFollowUp }: Props) {
  function onSubmit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const input = e.currentTarget.elements.namedItem("followup") as HTMLInputElement;
    onAskFollowUp(input.value);
    input.value = "";
  }

  return (
    <article className="ai-card">
      <header className="ai-card__header">
        <span className={`status-badge status-badge--${summary.badge}`}>
          {BADGE_LABEL[summary.badge]}
        </span>
        <span className="confidence-chip">Confidence · {summary.confidence}</span>
      </header>
      <h3 className="ai-card__headline">{summary.headline}</h3>
      {summary.findings.length > 0 && (
        <ul className="ai-card__findings">
          {summary.findings.map((f, idx) => (
            <li key={idx}>
              <i className={`ti ${f.icon}`} aria-hidden="true" />
              <span>{f.body}</span>
            </li>
          ))}
        </ul>
      )}
      <p className="ai-card__meta">From {resultCount} log lines</p>
      <form className="ai-card__followup" onSubmit={onSubmit}>
        <i className="ti ti-message-circle" aria-hidden="true" />
        <label htmlFor="followup" className="visually-hidden">
          Ask a follow-up
        </label>
        <input
          id="followup"
          name="followup"
          placeholder="Ask a follow-up — e.g. show a timeline of the spike"
          onFocus={(e) => onAskFollowUp(e.currentTarget.value)}
        />
        <button type="submit">Ask</button>
      </form>
    </article>
  );
}
