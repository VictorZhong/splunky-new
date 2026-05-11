import { Outlet } from "react-router-dom";
import { TopBar } from "@/shared/components/TopBar";
import "./AppShell.css";

export function AppShell() {
  return (
    <div className="app-shell">
      <TopBar />
      <div className="app-shell__content">
        <Outlet />
      </div>
    </div>
  );
}
