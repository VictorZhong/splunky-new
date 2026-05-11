interface RuntimeConfig {
  apiBaseUrl?: string;
}

declare global {
  interface Window {
    __SPLUNKY_CONFIG__?: RuntimeConfig;
  }
}

/** Frontend config.
 *
 * Precedence:
 * 1. `/config.js` runtime config, useful for PCF/static deployments where the
 *    backend route differs per space.
 * 2. `VITE_API_BASE_URL` build-time config.
 * 3. `/api`, used by local Vite proxy and same-origin deployments.
 */
export const config = {
  apiBaseUrl: normalizeBaseUrl(
    window.__SPLUNKY_CONFIG__?.apiBaseUrl ??
      (import.meta.env.VITE_API_BASE_URL as string | undefined) ??
      "/api",
  ),
};

function normalizeBaseUrl(value: string): string {
  const trimmed = value.trim();
  if (!trimmed || trimmed === "/") return "";
  return trimmed.endsWith("/") ? trimmed.slice(0, -1) : trimmed;
}
