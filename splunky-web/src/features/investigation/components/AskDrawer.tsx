import { FormEvent, useEffect, useRef, useState } from "react";
import { followUp } from "@/features/investigation/api";
import { investigationStore } from "@/features/investigation/store";
import type { ChatMessage } from "@/features/investigation/types";
import "./AskDrawer.css";

interface Props {
  investigationId: string;
  conversation: ChatMessage[];
  contextLine: string;
  /** Initial draft text carried over from the inline followup field. */
  initialDraft?: string;
  open: boolean;
  onClose: () => void;
}

export function AskDrawer({
  investigationId,
  conversation,
  contextLine,
  initialDraft,
  open,
  onClose,
}: Props) {
  const [draft, setDraft] = useState(initialDraft ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);
  const conversationRef = useRef<HTMLDivElement | null>(null);

  // When the drawer opens, focus the input and seed it with any partial draft.
  useEffect(() => {
    if (open) {
      setDraft(initialDraft ?? "");
      // Defer to next paint so the focus ring lands after the slide-in.
      const id = window.requestAnimationFrame(() => inputRef.current?.focus());
      return () => window.cancelAnimationFrame(id);
    }
    return;
  }, [open, initialDraft]);

  // Auto-scroll to the bottom on new messages.
  useEffect(() => {
    if (!open) return;
    conversationRef.current?.scrollTo({
      top: conversationRef.current.scrollHeight,
      behavior: "smooth",
    });
  }, [conversation.length, open]);

  // Esc closes — handoff §8 keyboard shortcuts.
  useEffect(() => {
    if (!open) return;
    function onKey(e: KeyboardEvent) {
      if (e.key === "Escape") onClose();
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const text = draft.trim();
    if (!text || busy) return;

    const userMsg: ChatMessage = {
      id: `client-${Date.now()}`,
      role: "user",
      content: text,
    };
    investigationStore.appendMessages(investigationId, [userMsg]);
    setDraft("");
    setBusy(true);
    setError(null);

    try {
      const outcome = await followUp(investigationId, text);
      const assistantMsg: ChatMessage = {
        id: `srv-${Date.now()}`,
        role: "assistant",
        content: outcome.assistantMessage,
        badge: outcome.badge,
        durationMs: outcome.durationMs,
        newCount: outcome.newCount,
        resultRefreshed: outcome.resultRefreshed,
      };
      investigationStore.appendMessages(investigationId, [assistantMsg]);
      if (outcome.resultRefreshed && outcome.updatedResult) {
        investigationStore.replaceResult(investigationId, outcome.updatedResult);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Network error");
    } finally {
      setBusy(false);
    }
  }

  if (!open) return null;

  return (
    <aside
      className="ask-drawer"
      role="complementary"
      aria-label="Ask Splunky drawer"
    >
      <header className="ask-drawer__header">
        <div>
          <h2>Ask Splunky</h2>
          <p>{contextLine}</p>
        </div>
        <button
          type="button"
          className="ask-drawer__close"
          aria-label="Close drawer"
          onClick={onClose}
        >
          <i className="ti ti-x" aria-hidden="true" />
        </button>
      </header>

      <div className="ask-drawer__conversation" ref={conversationRef} aria-live="polite">
        {conversation.length === 0 && (
          <p className="ask-drawer__empty">
            Ask anything about this query — I have access to the logs you&apos;re looking at.
          </p>
        )}
        {conversation.map((msg) => (
          <MessageBubble key={msg.id} message={msg} />
        ))}
        {busy && (
          <div className="bubble bubble--assistant bubble--typing" aria-busy="true">
            <span /> <span /> <span />
          </div>
        )}
      </div>

      <form className="ask-drawer__input" onSubmit={onSubmit} aria-busy={busy}>
        <label htmlFor="ask-input" className="visually-hidden">
          Follow-up question
        </label>
        <input
          ref={inputRef}
          id="ask-input"
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          placeholder="Ask anything about this query..."
          disabled={busy}
        />
        <button type="submit" className="btn-primary" disabled={busy || !draft.trim()}>
          Ask
        </button>
        {error && (
          <p className="ask-drawer__error" role="alert">
            {error}
          </p>
        )}
        <p className="ask-drawer__hint">
          Splunky decides whether to answer from current logs or re-query Splunk.
        </p>
      </form>
    </aside>
  );
}

function MessageBubble({ message }: { message: ChatMessage }) {
  if (message.role === "user") {
    return <div className="bubble bubble--user">{message.content}</div>;
  }
  return (
    <div className="bubble bubble--assistant">
      {message.badge && (
        <span className={`msg-badge msg-badge--${message.badge}`}>
          {message.badge === "from-cache"
            ? `Answered from current ${message.newCount ?? "—"} logs`
            : `Re-queried Splunk · ${formatDuration(message.durationMs)} · ${message.newCount ?? "—"} new logs`}
        </span>
      )}
      <div className="bubble__body">{message.content}</div>
      {message.resultRefreshed && (
        <a
          className="bubble__view-link"
          href="#results-top"
          onClick={(e) => {
            e.preventDefault();
            window.scrollTo({ top: 0, behavior: "smooth" });
          }}
        >
          Main view updated
        </a>
      )}
    </div>
  );
}

function formatDuration(ms?: number): string {
  if (!ms) return "—";
  if (ms < 1000) return `${ms}ms`;
  return `${(ms / 1000).toFixed(1)}s`;
}
