import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useNavigate } from "react-router-dom";
import { useSession } from "@/features/auth/sessionStore";
import { logout } from "@/features/auth/sessionApi";
import "./components.css";
const VARIANTS = {
    "auth-expired": {
        icon: "ti-shield-lock",
        iconClass: "warn",
        title: "Your Splunk session expired",
        body: "Sign in again to continue — your query is saved and will run automatically once you're back.",
    },
    "query-timeout": {
        icon: "ti-clock-exclamation",
        iconClass: "warn",
        title: "Splunk query timed out",
        body: "The query ran for more than 30 seconds and was cancelled. Common causes: time range too wide, too many indexes, or the cluster is under peak load.",
    },
    "query-unparseable": {
        icon: "ti-message-question",
        iconClass: "info",
        title: "Need a bit more to go on",
        body: "I couldn't tell which service or error to look for. Try pasting a stack trace, a request_id, or naming the service you're investigating.",
    },
    "zero-results": {
        icon: "ti-search-off",
        iconClass: "neutral",
        title: "Splunk returned 0 logs",
        body: "Nothing matched on this environment in the requested time range. The window may be too narrow, the correlation ID may be from another env, or the service was silent.",
    },
};
export function ErrorCard({ variant, context, onEdit }) {
    const meta = VARIANTS[variant];
    const session = useSession();
    const navigate = useNavigate();
    async function onSignInAgain() {
        await logout();
        navigate("/login", { replace: true });
    }
    return (_jsxs("section", { className: "error-card", role: variant === "auth-expired" || variant === "query-timeout" ? "alert" : "status", children: [_jsx("div", { className: `error-card__icon error-card__icon--${meta.iconClass}`, "aria-hidden": "true", children: _jsx("i", { className: `ti ${meta.icon}` }) }), _jsxs("div", { className: "error-card__body", children: [_jsx("h3", { children: meta.title }), _jsx("p", { children: meta.body }), context && _jsx("pre", { className: "error-card__context", children: context }), _jsx("div", { className: "error-card__actions", children: variant === "auth-expired" ? (_jsxs(_Fragment, { children: [_jsxs("button", { className: "btn-primary", onClick: onSignInAgain, children: ["Sign in to ", session?.env ?? ""] }), _jsx("button", { className: "btn-link", onClick: () => navigate("/login"), children: "Switch env" })] })) : variant === "zero-results" ? (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn-primary", onClick: onEdit, children: "Widen to last 6h" }), _jsx("button", { className: "btn-link", onClick: onEdit, children: "Edit query" })] })) : variant === "query-timeout" ? (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn-primary", onClick: onEdit, children: "Narrow to last 15 min" }), _jsx("button", { className: "btn-link", onClick: onEdit, children: "Retry" })] })) : (_jsx(_Fragment, { children: _jsx("button", { className: "btn-primary", onClick: onEdit, children: "Edit query" }) })) })] })] }));
}
