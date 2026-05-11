import { useNavigate } from "react-router-dom";
import { useSession } from "@/features/auth/sessionStore";
import { logout } from "@/features/auth/sessionApi";
import type { ErrorCardVariant } from "@/features/investigation/types";
import "./components.css";

interface Props {
  variant: ErrorCardVariant;
  context?: string;
  onEdit: () => void;
}

const VARIANTS: Record<
  ErrorCardVariant,
  {
    icon: string;
    iconClass: "warn" | "info" | "neutral";
    title: string;
    body: string;
  }
> = {
  "auth-expired": {
    icon: "ti-shield-lock",
    iconClass: "warn",
    title: "Your Splunk session expired",
    body: "Sign in again to continue — your query is saved and will run automatically once you're back.",
  },
  "query-timeout": {
    icon: "ti-clock-exclamation",
    iconClass: "warn",
    title: "Splunk query timed out",
    body: "The query ran for more than 30 seconds and was cancelled. Common causes: time range too wide, too many indexes, or the cluster is under peak load.",
  },
  "query-unparseable": {
    icon: "ti-message-question",
    iconClass: "info",
    title: "Need a bit more to go on",
    body: "I couldn't tell which service or error to look for. Try pasting a stack trace, a request_id, or naming the service you're investigating.",
  },
  "zero-results": {
    icon: "ti-search-off",
    iconClass: "neutral",
    title: "Splunk returned 0 logs",
    body: "Nothing matched on this environment in the requested time range. The window may be too narrow, the correlation ID may be from another env, or the service was silent.",
  },
};

export function ErrorCard({ variant, context, onEdit }: Props) {
  const meta = VARIANTS[variant];
  const session = useSession();
  const navigate = useNavigate();

  async function onSignInAgain() {
    await logout();
    navigate("/login", { replace: true });
  }

  return (
    <section
      className="error-card"
      role={variant === "auth-expired" || variant === "query-timeout" ? "alert" : "status"}
    >
      <div className={`error-card__icon error-card__icon--${meta.iconClass}`} aria-hidden="true">
        <i className={`ti ${meta.icon}`} />
      </div>
      <div className="error-card__body">
        <h3>{meta.title}</h3>
        <p>{meta.body}</p>
        {context && <pre className="error-card__context">{context}</pre>}
        <div className="error-card__actions">
          {variant === "auth-expired" ? (
            <>
              <button className="btn-primary" onClick={onSignInAgain}>
                Sign in to {session?.env ?? ""}
              </button>
              <button className="btn-link" onClick={() => navigate("/login")}>
                Switch env
              </button>
            </>
          ) : variant === "zero-results" ? (
            <>
              <button className="btn-primary" onClick={onEdit}>
                Widen to last 6h
              </button>
              <button className="btn-link" onClick={onEdit}>
                Edit query
              </button>
            </>
          ) : variant === "query-timeout" ? (
            <>
              <button className="btn-primary" onClick={onEdit}>
                Narrow to last 15 min
              </button>
              <button className="btn-link" onClick={onEdit}>
                Retry
              </button>
            </>
          ) : (
            <>
              <button className="btn-primary" onClick={onEdit}>
                Edit query
              </button>
            </>
          )}
        </div>
      </div>
    </section>
  );
}
