import { jsx as _jsx } from "react/jsx-runtime";
import { Navigate, Outlet } from "react-router-dom";
import { useSession } from "@/features/auth/sessionStore";
export function ProtectedRoute() {
    const session = useSession();
    if (!session)
        return _jsx(Navigate, { to: "/login", replace: true });
    return _jsx(Outlet, {});
}
