import { FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { LoginError, login } from "@/features/auth/sessionApi";
import { splunkEnvironments } from "@/features/auth/splunkEnvironments";
import "./LoginPage.css";

export function LoginPage() {
  const navigate = useNavigate();
  const [envSlug, setEnvSlug] = useState("dev");
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const env = splunkEnvironments.find((e) => e.slug === envSlug) ?? splunkEnvironments[0];

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await login({ envApiKey: env.apiKey, username, password });
      navigate("/investigate", { replace: true });
    } catch (err) {
      const message =
        err instanceof LoginError
          ? `We couldn't sign you in to ${env.label}. ${
              err.status === 401 ? "Check your credentials and try again." : err.message
            }`
          : "Network error. Try again.";
      setError(message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="login-page">
      <form className="login-card" onSubmit={onSubmit} aria-busy={busy}>
        <header className="login-header">
          <div className="brand-mark" aria-hidden="true">
            <i className="ti ti-bolt" />
          </div>
          <h1>Sign in to Splunky</h1>
          <p>Use your Splunk credentials. They&apos;re never stored.</p>
        </header>

        <fieldset className="env-picker">
          <legend>Environment</legend>
          <div className="env-grid">
            {splunkEnvironments.map((option) => {
              const selected = option.slug === envSlug;
              return (
                <label
                  key={option.slug}
                  className={`env-card${selected ? " env-card--selected" : ""}`}
                >
                  <input
                    type="radio"
                    name="env"
                    value={option.slug}
                    checked={selected}
                    onChange={() => setEnvSlug(option.slug)}
                  />
                  <span className="env-card__label">{option.label}</span>
                  <span className="env-card__url font-mono">{option.url}</span>
                </label>
              );
            })}
          </div>
        </fieldset>

        <div className="field">
          <label htmlFor="username">Splunk username</label>
          <input
            id="username"
            name="username"
            autoComplete="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            required
          />
        </div>
        <div className="field">
          <label htmlFor="password">Password</label>
          <input
            id="password"
            name="password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
            aria-invalid={error ? "true" : undefined}
          />
          {error && (
            <p className="field__error" role="alert">
              {error}
            </p>
          )}
        </div>

        <button type="submit" className="btn-primary" disabled={busy}>
          {busy ? `Signing in to ${env.label}…` : `Sign in to ${env.label}`}
        </button>

        <p className="reassurance">
          Credentials are passed straight to Splunk and never persisted by Splunky. Your session
          ends when you sign out or close the tab.
        </p>
      </form>
    </main>
  );
}
