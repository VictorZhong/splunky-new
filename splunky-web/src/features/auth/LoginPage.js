import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { LoginError, login } from "@/features/auth/sessionApi";
import { splunkEnvironments } from "@/features/auth/splunkEnvironments";
import "./LoginPage.css";
export function LoginPage() {
    const navigate = useNavigate();
    const [envSlug, setEnvSlug] = useState("dev");
    const [username, setUsername] = useState("");
    const [password, setPassword] = useState("");
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    const env = splunkEnvironments.find((e) => e.slug === envSlug);
    async function onSubmit(e) {
        e.preventDefault();
        setError(null);
        setBusy(true);
        try {
            await login({ envApiKey: env.apiKey, username, password });
            navigate("/investigate", { replace: true });
        }
        catch (err) {
            const message = err instanceof LoginError
                ? `We couldn't sign you in to ${env.label}. ${err.status === 401 ? "Check your credentials and try again." : err.message}`
                : "Network error. Try again.";
            setError(message);
        }
        finally {
            setBusy(false);
        }
    }
    return (_jsx("main", { className: "login-page", children: _jsxs("form", { className: "login-card", onSubmit: onSubmit, "aria-busy": busy, children: [_jsxs("header", { className: "login-header", children: [_jsx("div", { className: "brand-mark", "aria-hidden": "true", children: _jsx("i", { className: "ti ti-bolt" }) }), _jsx("h1", { children: "Sign in to Splunky" }), _jsx("p", { children: "Use your Splunk credentials. They're never stored." })] }), _jsxs("fieldset", { className: "env-picker", children: [_jsx("legend", { children: "Environment" }), _jsx("div", { className: "env-grid", children: splunkEnvironments.map((option) => {
                                const selected = option.slug === envSlug;
                                return (_jsxs("label", { className: `env-card${selected ? " env-card--selected" : ""}`, children: [_jsx("input", { type: "radio", name: "env", value: option.slug, checked: selected, onChange: () => setEnvSlug(option.slug) }), _jsx("span", { className: "env-card__label", children: option.label }), _jsx("span", { className: "env-card__url font-mono", children: option.url })] }, option.slug));
                            }) })] }), _jsxs("div", { className: "field", children: [_jsx("label", { htmlFor: "username", children: "Splunk username" }), _jsx("input", { id: "username", name: "username", autoComplete: "username", value: username, onChange: (e) => setUsername(e.target.value), required: true })] }), _jsxs("div", { className: "field", children: [_jsx("label", { htmlFor: "password", children: "Password" }), _jsx("input", { id: "password", name: "password", type: "password", autoComplete: "current-password", value: password, onChange: (e) => setPassword(e.target.value), required: true, "aria-invalid": error ? "true" : undefined }), error && (_jsx("p", { className: "field__error", role: "alert", children: error }))] }), _jsx("button", { type: "submit", className: "btn-primary", disabled: busy, children: busy ? `Signing in to ${env.label}…` : `Sign in to ${env.label}` }), _jsx("p", { className: "reassurance", children: "Credentials are passed straight to Splunk and never persisted by Splunky. Your session ends when you sign out or close the tab." })] }) }));
}
