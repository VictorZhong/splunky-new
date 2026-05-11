import { jsx as _jsx } from "react/jsx-runtime";
import { Navigate, createBrowserRouter } from "react-router-dom";
import { LoginPage } from "@/features/auth/LoginPage";
import { ProtectedRoute } from "@/features/auth/ProtectedRoute";
import { InvestigationInputPage } from "@/features/investigation/pages/InvestigationInputPage";
import { InvestigationResultsPage } from "@/features/investigation/pages/InvestigationResultsPage";
import { AppShell } from "@/shared/components/AppShell";
export const router = createBrowserRouter([
    {
        path: "/login",
        element: _jsx(LoginPage, {}),
    },
    {
        element: _jsx(ProtectedRoute, {}),
        children: [
            {
                element: _jsx(AppShell, {}),
                children: [
                    { path: "/", element: _jsx(Navigate, { to: "/investigate", replace: true }) },
                    { path: "/investigate", element: _jsx(InvestigationInputPage, {}) },
                    { path: "/investigate/:investigationId", element: _jsx(InvestigationResultsPage, {}) },
                ],
            },
        ],
    },
    { path: "*", element: _jsx(Navigate, { to: "/login", replace: true }) },
]);
