import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useNavigate } from "react-router-dom";
import { useSession } from "@/features/auth/sessionStore";
import { logout } from "@/features/auth/sessionApi";
import { envBySlug } from "@/features/auth/splunkEnvironments";
import "./TopBar.css";
export function TopBar({ showSubtitle = false }) {
    const session = useSession();
    const navigate = useNavigate();
    if (!session)
        return null;
    const env = inferEnvFromBackend(session.env);
    const initials = session.username
        .split(/[^a-z0-9]+/i)
        .filter(Boolean)
        .slice(0, 2)
        .map((s) => s[0]?.toUpperCase())
        .join("");
    async function onSignOut() {
        await logout();
        navigate("/login", { replace: true });
    }
    return (_jsxs("header", { className: "topbar", children: [_jsxs("div", { className: "topbar__brand", children: [_jsx("div", { className: "brand-mark", "aria-hidden": "true", children: _jsx("i", { className: "ti ti-bolt" }) }), _jsxs("div", { className: "topbar__title", children: [_jsx("span", { children: "Splunky" }), showSubtitle && _jsx("small", { children: "AI log assistant" })] })] }), _jsxs("div", { className: "topbar__right", children: [_jsxs("span", { className: "env-pill", "aria-label": `Environment ${env.label}`, children: [_jsx("span", { className: "env-pill__dot", "aria-hidden": "true" }), _jsx("span", { className: "font-mono", children: env.slug })] }), _jsx("button", { type: "button", className: "avatar", "aria-label": `Account: ${session.username}. Click to sign out.`, onClick: onSignOut, children: initials || "?" })] })] }));
}
function inferEnvFromBackend(rawEnv) {
    // Backend stores `DEV` / `PROD_ON_PREM` / `PROD_AWS`. Map back to slug+label.
    if (rawEnv === "DEV")
        return envBySlug("dev");
    if (rawEnv === "PROD_ON_PREM")
        return envBySlug("prod-1");
    if (rawEnv === "PROD_AWS")
        return envBySlug("prod-2");
    return { slug: rawEnv.toLowerCase(), label: rawEnv, apiKey: rawEnv, url: "" };
}
