import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useRef, useState } from "react";
import { followUp } from "@/features/investigation/api";
import { investigationStore } from "@/features/investigation/store";
import "./AskDrawer.css";
export function AskDrawer({ investigationId, conversation, contextLine, initialDraft, open, onClose, }) {
    const [draft, setDraft] = useState(initialDraft ?? "");
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    const inputRef = useRef(null);
    const conversationRef = useRef(null);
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
        if (!open)
            return;
        conversationRef.current?.scrollTo({
            top: conversationRef.current.scrollHeight,
            behavior: "smooth",
        });
    }, [conversation.length, open]);
    // Esc closes — handoff §8 keyboard shortcuts.
    useEffect(() => {
        if (!open)
            return;
        function onKey(e) {
            if (e.key === "Escape")
                onClose();
        }
        window.addEventListener("keydown", onKey);
        return () => window.removeEventListener("keydown", onKey);
    }, [open, onClose]);
    async function onSubmit(e) {
        e.preventDefault();
        const text = draft.trim();
        if (!text || busy)
            return;
        const userMsg = {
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
            const assistantMsg = {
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
        }
        catch (err) {
            setError(err instanceof Error ? err.message : "Network error");
        }
        finally {
            setBusy(false);
        }
    }
    if (!open)
        return null;
    return (_jsxs("aside", { className: "ask-drawer", role: "complementary", "aria-label": "Ask Splunky drawer", children: [_jsxs("header", { className: "ask-drawer__header", children: [_jsxs("div", { children: [_jsx("h2", { children: "Ask Splunky" }), _jsx("p", { children: contextLine })] }), _jsx("button", { type: "button", className: "ask-drawer__close", "aria-label": "Close drawer", onClick: onClose, children: _jsx("i", { className: "ti ti-x", "aria-hidden": "true" }) })] }), _jsxs("div", { className: "ask-drawer__conversation", ref: conversationRef, "aria-live": "polite", children: [conversation.length === 0 && (_jsx("p", { className: "ask-drawer__empty", children: "Ask anything about this query \u2014 I have access to the logs you're looking at." })), conversation.map((msg) => (_jsx(MessageBubble, { message: msg }, msg.id))), busy && (_jsxs("div", { className: "bubble bubble--assistant bubble--typing", "aria-busy": "true", children: [_jsx("span", {}), " ", _jsx("span", {}), " ", _jsx("span", {})] }))] }), _jsxs("form", { className: "ask-drawer__input", onSubmit: onSubmit, "aria-busy": busy, children: [_jsx("label", { htmlFor: "ask-input", className: "visually-hidden", children: "Follow-up question" }), _jsx("input", { ref: inputRef, id: "ask-input", value: draft, onChange: (e) => setDraft(e.target.value), placeholder: "Ask anything about this query...", disabled: busy }), _jsx("button", { type: "submit", className: "btn-primary", disabled: busy || !draft.trim(), children: "Ask" }), error && (_jsx("p", { className: "ask-drawer__error", role: "alert", children: error })), _jsx("p", { className: "ask-drawer__hint", children: "Splunky decides whether to answer from current logs or re-query Splunk." })] })] }));
}
function MessageBubble({ message }) {
    if (message.role === "user") {
        return _jsx("div", { className: "bubble bubble--user", children: message.content });
    }
    return (_jsxs("div", { className: "bubble bubble--assistant", children: [message.badge && (_jsx("span", { className: `msg-badge msg-badge--${message.badge}`, children: message.badge === "from-cache"
                    ? `Answered from current ${message.newCount ?? "—"} logs`
                    : `Re-queried Splunk · ${formatDuration(message.durationMs)} · ${message.newCount ?? "—"} new logs` })), _jsx("div", { className: "bubble__body", children: message.content }), message.resultRefreshed && (_jsx("a", { className: "bubble__view-link", href: "#results-top", onClick: (e) => {
                    e.preventDefault();
                    window.scrollTo({ top: 0, behavior: "smooth" });
                }, children: "Main view updated" }))] }));
}
function formatDuration(ms) {
    if (!ms)
        return "—";
    if (ms < 1000)
        return `${ms}ms`;
    return `${(ms / 1000).toFixed(1)}s`;
}
