import { useNavigate } from "react-router-dom";
import { useSession } from "@/features/auth/sessionStore";
import { logout } from "@/features/auth/sessionApi";
import { envBySlug } from "@/features/auth/splunkEnvironments";
import "./TopBar.css";

interface TopBarProps {
  showSubtitle?: boolean;
}

export function TopBar({ showSubtitle = false }: TopBarProps) {
  const session = useSession();
  const navigate = useNavigate();
  if (!session) return null;

  const username = session.username || "unknown";
  const env = inferEnvFromBackend(session.env || "");
  const initials = username
    .split(/[^a-z0-9]+/i)
    .filter(Boolean)
    .slice(0, 2)
    .map((s) => s[0]?.toUpperCase())
    .join("");

  async function onSignOut() {
    await logout();
    navigate("/login", { replace: true });
  }

  return (
    <header className="topbar">
      <div className="topbar__brand">
        <div className="brand-mark" aria-hidden="true">
          <i className="ti ti-bolt" />
        </div>
        <div className="topbar__title">
          <span>Splunky</span>
          {showSubtitle && <small>AI log assistant</small>}
        </div>
      </div>
      <div className="topbar__right">
        <span className="env-pill" aria-label={`Environment ${env.label}`}>
          <span className="env-pill__dot" aria-hidden="true" />
          <span className="font-mono">{env.slug}</span>
        </span>
        <button
          type="button"
          className="avatar"
          aria-label={`Account: ${username}. Click to sign out.`}
          onClick={onSignOut}
        >
          {initials || "?"}
        </button>
      </div>
    </header>
  );
}

function inferEnvFromBackend(rawEnv: string) {
  // Backend stores `DEV` / `PROD_ON_PREM` / `PROD_AWS`. Map back to slug+label.
  const fallback = { slug: rawEnv.toLowerCase(), label: rawEnv, apiKey: rawEnv, url: "" };
  if (rawEnv === "DEV") return envBySlug("dev") ?? fallback;
  if (rawEnv === "PROD_ON_PREM") return envBySlug("prod-1") ?? fallback;
  if (rawEnv === "PROD_AWS") return envBySlug("prod-2") ?? fallback;
  if (!rawEnv) return { slug: "unknown", label: "Unknown", apiKey: "", url: "" };
  return fallback;
}
