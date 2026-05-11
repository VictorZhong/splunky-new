import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Outlet } from "react-router-dom";
import { TopBar } from "@/shared/components/TopBar";
import "./AppShell.css";
export function AppShell() {
    return (_jsxs("div", { className: "app-shell", children: [_jsx(TopBar, {}), _jsx("div", { className: "app-shell__content", children: _jsx(Outlet, {}) })] }));
}
