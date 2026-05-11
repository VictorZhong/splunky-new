import { Navigate, createBrowserRouter } from "react-router-dom";
import { LoginPage } from "@/features/auth/LoginPage";
import { ProtectedRoute } from "@/features/auth/ProtectedRoute";
import { InvestigationInputPage } from "@/features/investigation/pages/InvestigationInputPage";
import { InvestigationResultsPage } from "@/features/investigation/pages/InvestigationResultsPage";
import { AppShell } from "@/shared/components/AppShell";

export const router = createBrowserRouter([
  {
    path: "/login",
    element: <LoginPage />,
  },
  {
    element: <ProtectedRoute />,
    children: [
      {
        element: <AppShell />,
        children: [
          { path: "/", element: <Navigate to="/investigate" replace /> },
          { path: "/investigate", element: <InvestigationInputPage /> },
          { path: "/investigate/:investigationId", element: <InvestigationResultsPage /> },
        ],
      },
    ],
  },
  { path: "*", element: <Navigate to="/login" replace /> },
]);
