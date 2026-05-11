import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import "./components.css";
export function SplPanelPreview({ spl }) {
    return (_jsxs("div", { className: "spl-preview", children: [_jsx("span", { children: "Splunky used:" }), _jsx("code", { className: "spl-preview__code", children: spl }), _jsx("button", { type: "button", className: "btn-link", disabled: true, "aria-label": "View full SPL (v2)", children: "View full" })] }));
}
