import { Navigate, createBrowserRouter, isRouteErrorResponse, useRouteError } from "react-router-dom";
import { LoginPage } from "@/features/auth/LoginPage";
import { ProtectedRoute } from "@/features/auth/ProtectedRoute";
import { InvestigationInputPage } from "@/features/investigation/pages/InvestigationInputPage";
import { InvestigationResultsPage } from "@/features/investigation/pages/InvestigationResultsPage";
import { AppShell } from "@/shared/components/AppShell";

export const router = createBrowserRouter([
  {
    path: "/login",
    element: <LoginPage />,
    errorElement: <RouteErrorFallback />,
  },
  {
    element: <ProtectedRoute />,
    errorElement: <RouteErrorFallback />,
    children: [
      {
        element: <AppShell />,
        errorElement: <RouteErrorFallback />,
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

function RouteErrorFallback() {
  const error = useRouteError();
  const message = isRouteErrorResponse(error)
    ? `${error.status} ${error.statusText}`
    : error instanceof Error
      ? error.message
      : "Something went wrong.";

  return (
    <main className="page">
      <section className="route-error" role="alert">
        <strong>Something went wrong.</strong>
        <br />
        {message}
      </section>
    </main>
  );
}
